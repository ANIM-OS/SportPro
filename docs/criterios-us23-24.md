# US-23 y US-24 — Resumen del partido con IA

Pestaña **Resumen** en el detalle del partido (solo la ve la entrenadora dueña y el admin, este en solo lectura).
Arriba, un bloque de **hechos** que calcula la app; abajo, la **narración** que redacta la IA y revisa la entrenadora.

- Hechos: `MatchSummaries.facts` (marcador con `MatchEvents.score`, goles, tarjetas, cambios y cifras de
  `MatchStats.forMatch`) con los eventos válidos. No se guardan: se recalculan con los eventos.
- Narración: `MatchSummaries.prompt` → `SummaryGenerator` (interfaz) → `FirebaseSummaryGenerator`
  (Firebase AI Logic, `GenerativeBackend.googleAI()`, modelos de `MODEL_CANDIDATES`: `gemini-3.8-flash` y, si se retira, el siguiente). En las pruebas se usa un generador falso.
- Guardado: `matchSummaries/{matchId}` (`MatchSummaryRepository`). Reglas en `firestore.rules`, bloque
  "US-23/24: RESUMEN DEL PARTIDO CON IA".

## US-23 Generación de resumen narrativo con IA

| # | Criterio | Estado | Cómo se cumple | Pruebas |
|---|----------|--------|----------------|---------|
| 1 | Solo eventos válidos (sin anulados) | Cumplido | `MatchSummaries.validEvents` filtra `voided`; el prompt y los hechos parten de ahí | `MatchSummaryTest.prompt_usesOnlyValidEvents`, `facts_areComputedFromValidEventsOnly` |
| 2 | Sin jugadas, nombres ni datos que no estén en los eventos | Cumplido | Los nombres salen solo de las copias del evento (`playerName`, `extraNames`), nunca de la plantilla. El prompt prohíbe inventar y fija el marcador | `prompt_hasNoSensitiveOrUnknownData` |
| 3 | Hechos separados de la redacción | Cumplido | Bloque "Hechos del partido" calculado por la app y, aparte, "Narración" | Revisión en la app |
| 4 | Sin eventos válidos no se genera y se avisa | Cumplido | `prompt` devuelve null → `DraftResult.NoValidEvents` sin llamar a la IA; aviso en pantalla y botón desactivado | `service_withoutValidEvents_doesNotCallTheAi`, `prompt_isNullWithoutValidEvents` |
| 5 | Firebase AI Logic con Gemini Developer API, plan Spark, sin clave en el código | Cumplido | `firebase-ai` (BoM 34.19.0) con `GenerativeBackend.googleAI()`. La clave la guarda Firebase | Compilación |
| 6 | A la IA solo van datos de los eventos | Cumplido | Minuto, tipo, equipo, nombre copiado y datos extra. No se envían uid, observaciones libres, categoría (indica la edad), contacto ni datos físicos. Se descartan los datos extra con `@` o con 7 o más dígitos | `prompt_hasNoSensitiveOrUnknownData`, `safeValue_dropsContactLikeValues` |

## US-24 Revisión, corrección y aprobación

| # | Criterio | Estado | Cómo se cumple | Pruebas |
|---|----------|--------|----------------|---------|
| 1 | Ver el resumen generado de un partido | Cumplido | Pestaña Resumen (dueña y admin) | `client-summaries-check.mjs` (lectura por rol) |
| 2 | Editar el texto antes de aprobar | Cumplido | Campo editable y "Guardar borrador" en DRAFT; las reglas solo dejan cambiar `text` | `client-summaries-check.mjs` |
| 3 | Al aprobar queda guardada la versión final y ya no se edita | Cumplido | "Aprobar" con confirmación: `status` APPROVED, `approvedBy` = quien aprueba y `approvedAt == request.time`. Un APPROVED no se modifica | `client-summaries-check.mjs` (sección "Aprobado") |
| 4 | El resumen aprobado queda asociado a su partido | Cumplido | ID del documento = `matchId`, más los campos `matchId` y `teamId` comprobados contra `matchFixtures` | `client-summaries-check.mjs` |
| 5 | Se guarda el borrador original de la IA junto a la versión aprobada | Cumplido | `aiDraft` no se edita; tras aprobar se muestran la versión final y el borrador original | `client-summaries-check.mjs` |

## Reglas (`matchSummaries/{matchId}`)

- Campos: `teamId`, `matchId`, `aiDraft`, `text` (1 a 4000 caracteres), `status` DRAFT|APPROVED, `model`,
  `generatedAt`, `updatedBy`, `updatedAt`, `approvedBy`, `approvedAt`. Las horas son `request.time`.
- Crear: solo la dueña aprobada (`callupOwnsTeam`), del equipo del partido, con el partido ya iniciado, en DRAFT y con `text == aiDraft`.
- En DRAFT: editar `text`; volver a generar (cambia `aiDraft`, `text == aiDraft`, `generatedAt` nuevo); o aprobar.
  `aiDraft` nunca cambia en una edición ni al aprobar.
- APPROVED: no se modifica.
- Leer: la dueña del equipo y el admin (y la dueña del partido ve si aún no hay resumen).
- Borrar: solo la dueña, para la cascada de `MatchCleanup` (eliminar equipo, US-03; cancelar un partido futuro, US-09, donde aún no hay resumen).
- Peor caso: 5 documentos leídos por petición (users, coachApprovals, teams, matchFixtures y admins), por debajo del límite de 10.

## Decisiones y limitaciones

- La app solo deja generar con el partido **Finalizado**; las reglas exigen que haya empezado.
- Volver a generar reemplaza `aiDraft` mientras está en DRAFT (se pide confirmación si el texto se editó). El original
  que se compara al aprobar es el último borrador de la IA.
- Si un evento se corrige después de aprobar (hasta 7 días), los hechos se recalculan, pero la narración aprobada no cambia.
- El admin lee la narración, que puede incluir nombres de jugadores (copiados de los eventos). Fue una decisión
  explícita ("leen la dueña y el admin"), distinta de la vista de estadísticas de US-22, donde el admin no ve nombres.
- La regla de borrado no distingue la cascada de un borrado suelto: la dueña podría borrar un resumen aprobado desde un
  cliente propio. La app solo lo borra al eliminar el equipo.
- Las observaciones libres de los eventos no se envían a la IA, para no filtrar datos personales.
- Cuota gratuita de la Gemini Developer API: si se agota, la app muestra "Se agotó la cuota gratuita de la IA". App Check todavía no es obligatorio.

## Cómo probar

- `./gradlew testDebugUnitTest` (`MatchSummaryTest`).
- Con el emulador de auth y firestore en 127.0.0.1 (`demo-sportpro`): `node tests/summaries/client-summaries-check.mjs`.
