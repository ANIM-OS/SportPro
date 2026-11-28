# US-22 — Privacidad y visibilidad de datos

Fichas de jugador separadas en dos documentos:

- `playerProfiles/{playerId}`: datos deportivos (nombre, posición, pie hábil, foto en base64).
- `playerPrivate/{playerId}`: datos físicos (altura, peso), contacto (teléfono, correo) y contacto de emergencia.

La entrenadora accede por `playerCoachLinks/{playerId}_{coachId}`, que guarda el equipo; en cada lectura
las reglas comprueban de nuevo que el equipo es suyo y que el jugador sigue siendo miembro.
Reglas: `firestore.rules`, bloque "US-22: PRIVACIDAD Y VISIBILIDAD DE DATOS", y `storage.rules`.

## Criterios

| # | Criterio | Estado | Cómo se cumple | Pruebas |
|---|----------|--------|----------------|---------|
| 1 | Teléfono, correo y contacto de emergencia: solo los leen el jugador, su tutor vinculado (ACTIVE), la dueña de un equipo donde es miembro y un admin | Cumplido | `playerPrivate` con `canReadPlayer`: `isVerifiedGuardianOf` exige `status == 'ACTIVE'`; `coachOfPlayer` comprueba `teams.createdBy` y `teamMemberships` | `tests/fichas/client-profile-check.mjs` |
| 2 | Altura y peso: igual que el 1; nunca otros jugadores ni la comunidad | Cumplido | También en `playerPrivate`. Los campos antiguos que quedan en `playerProfiles` tienen la misma lectura y solo se pueden borrar (migración al guardar el perfil) | `client-profile-check.mjs` |
| 3 | Datos deportivos visibles para la entrenadora de su equipo y el tutor | Cumplido | `playerProfiles` con `canReadPlayer`. La foto nueva va en base64 dentro del documento | `client-profile-check.mjs` |
| 4 | El jugador edita todo lo suyo | Cumplido | Escribe `playerProfiles` (sin añadir ni cambiar campos sensibles ahí) y `playerPrivate` | `client-profile-check.mjs` |
| 5 | La entrenadora solo edita datos deportivos de jugadores de sus equipos | Cumplido | `coachOfPlayer` + `affectedKeys().hasOnly([...deportivos])`; no escribe `playerPrivate`. En la app ve lo sensible en solo lectura (`PlayerProfileScreen`) | `client-profile-check.mjs` |
| 6 | Nadie más escribe; nadie borra fichas | Cumplido | Tutor, admin, otros jugadores y entrenadoras ajenas no escriben; `delete: if false`; `playerCoachLinks` no se lee ni se borra | `client-profile-check.mjs` |
| 7 | Si el jugador sale del equipo, la entrenadora pierde el acceso | Cumplido | `coachOfPlayer` vuelve a comprobar la membresía en cada petición | `client-profile-check.mjs` |
| 8 | Storage: solo la dueña escribe la foto del equipo; nadie sube fotos de jugador | Cumplido | `teams/{teamId}/profile`: crear, actualizar y borrar solo `teams.createdBy`. `playerProfiles/{id}/photo.jpg`: `allow write: if false` | `client-profile-check.mjs` (con el emulador de Storage) |
| 8b | Storage: la foto antigua del jugador la leen solo el jugador, su tutor ACTIVE, la dueña de un equipo donde es miembro y el admin | Cumplido | `storage.rules` replica `canReadPlayer` con `firestore.get/exists`: `admins`, `guardianLinks` (`ACTIVE` y correo verificado), `playerCoachLinks` + `teams.createdBy` + `teamMemberships` | `client-profile-check.mjs` (con el emulador de Storage) |
| 9 | Estadísticas por rol | Cumplido en la app | Ver [criterios-us15-16.md](criterios-us15-16.md#privacidad-us-22) y `StatsPrivacyTest` | `StatsPrivacyTest` |
| 10 | Alineación y LIVE: el tutor ve a los demás como "Compañero"; el admin sin nombres | Cumplido | `LineupMessages.kt`; las reglas no dejan al tutor ni al admin leer la plantilla | `tests/callups/client-lineup-check.mjs`, `tests/events/client-matches-check.mjs` |

## Riesgo aceptado: estadísticas

La privacidad de las estadísticas se aplica en la app (`StatsPrivacy`), no en las reglas. No se amplía
quién lee los eventos (`eventReader` igual y sin `collectionGroup('events')`), así que un jugador
convocado puede leer todos los eventos de ese partido con un cliente propio, igual que en LIVE.
Imponerlo en reglas exigiría resúmenes por jugador escritos por la dueña; queda fuera de alcance.

## Fotos antiguas en Cloud Storage

La app ya no sube fotos a Storage (plan Spark): las guarda en base64 y borra `photoPath`. Solo lee
`playerProfiles/{id}/photo.jpg` en perfiles antiguos que aún tienen `photoPath`. No se migran esas fotos;
nadie las escribe y su lectura sigue el mismo criterio que la ficha (criterio 8b). La entrenadora dueña
necesita haber abierto antes la ficha desde su plantilla para que exista su `playerCoachLinks`, igual que en Firestore.

## Cómo probar

Con el emulador de auth, firestore y (opcional) storage en 127.0.0.1 (proyecto `demo-sportpro`):
`node tests/fichas/client-profile-check.mjs`. Sin el emulador de Storage, esos casos se saltan.
`firebase.local.json` no arranca Storage; para esos casos añade `"storage": { "rules": "storage.rules" }`
y `"storage": { "port": 9199 }` en `emulators`, o usa una copia de la configuración.
