# Criterios de aceptación US-21: Reporte y moderación de contenido

El PDF de criterios no está en el repo. Los criterios de abajo son los que ya estaban cumplidos (1-7) más los que
faltaban según el PDF (8-11), tal como se indicaron para completar la HU.

Pruebas:
- Unitarias: `app/src/test/.../ModerationRulesTest.kt` (15).
- SDK cliente contra el emulador: `tests/community/client-moderation-check.mjs` (172 comprobaciones, secciones 1-11).

| # | Criterio | Estado | Cómo se cumple | Pruebas |
|---|----------|--------|----------------|---------|
| 1 | Se reportan publicaciones y comentarios con motivo | Cumplido | `communityPosts/{p}/reports/{uid}` y `.../comments/{c}/reports/{uid}` con `targetType`, `postId`, `commentId` (solo comentarios), `reporterId`, `reporterName == profileDisplayName()`, `reason` (1-500), `status = PENDING` y `createdAt` del servidor. Un reporte por usuario y contenido (ID = uid). No se reporta lo propio, lo oculto ni lo que no se ve. | `ModerationRulesTest`, script §1-2 |
| 2 | El moderador o el admin ve la lista de reportes | Cumplido | Pantalla **Moderación** (Comunidad → "MODERACIÓN · REPORTES Y OCULTOS", solo con `moderators/{uid}` o `admins/{uid}`). | script §3 |
| 3 | Ocultar, restaurar y "Marcar como revisado" | Cumplido | En publicaciones, comentarios y avisos. Revisado: PENDING → REVIEWED con `reviewedBy`/`reviewedAt`; desde la pantalla se marcan todos los reportes del contenido a la vez. Sección **Ocultos** para restaurar. | script §4-5, §8-9 |
| 4 | Lo oculto deja de verse para terceros y no se borra | Cumplido | Publicaciones y comentarios con `moderated`; avisos con `status` ACTIVE ↔ HIDDEN. El autor lo ve con "Ocultado por moderación"; nadie borra contenido (`delete: if false`). | script §5, §9 |
| 5 | Cada acción guarda quién y cuándo en el contenido | Cumplido | `moderatedBy == uid` y `moderatedAt == request.time`; `reviewedBy`/`reviewedAt`; avisos cancelados: `cancelledBy`/`cancelledAt` (US-20). | script §4-6, §9 |
| 6 | Solo moderador o admin (app y reglas) | Cumplido | Reportes y registro solo los leen moderador y admin, también por `collectionGroup`. | script §3, §10 |
| 7 | Cancelar avisos de US-20 | Cumplido | Ya existía ("Cancelado por moderación"). | script §6, `client-tryouts-check` |
| 8 | Reportar avisos de prueba con motivo; uno por usuario; no el propio. El moderador/admin lo oculta (no se borra) | Cumplido | `tryoutNotices/{n}/reports/{uid}` con `targetType = TRYOUT`, `noticeId`, nombre del perfil, motivo, PENDING y hora del servidor. Solo avisos vigentes (ACTIVE) y ajenos, mismo rol que comentar. Botón **REPORTAR** en el aviso. Ocultar: `status` ACTIVE → HIDDEN con `moderatedBy`/`moderatedAt`; el autor lo ve en "Mis avisos" como "Oculto por moderación". | `ModerationRulesTest`, script §8-9 |
| 9 | Pendientes agrupados por contenido y ordenados por cantidad de reportes | Cumplido | `ModerationRules.groupPending`: un grupo por contenido (publicación, comentario o aviso), el más reportado primero y, a igual cantidad, el del reporte más reciente. La tarjeta muestra el total, los motivos con su cantidad y quién reportó. | `ModerationRulesTest.groupPending_*` |
| 10 | Registro inmutable de cada acción (ocultar, restaurar, revisar, bloquear, desbloquear) con quién, cuándo, motivo y acción | Cumplido | `moderationActions/{id}`: `action`, `targetType`, `targetPath`, `targetUserId` (autor), `reason` (1-500, obligatorio), `reportCount` (al revisar u ocultar desde un reporte), `actorId == uid` y `createdAt == request.time`. Solo lo crean moderador o admin (bloquear/desbloquear: solo admin); nadie lo edita ni lo borra. La app escribe la acción y su registro en el mismo batch y pide el motivo en un diálogo. | `ModerationRulesTest`, script §10-11 |
| 11 | El admin bloquea y desbloquea usuarios; un bloqueado no crea publicaciones, comentarios, likes, reportes ni avisos (reglas) | Cumplido | `blockedUsers/{uid}` (`userId`, `userName`, `reason`, `blockedBy`, `blockedAt == request.time`): solo el admin lo crea (no a sí mismo) y lo borra (desbloquear); nadie lo edita. `notBlocked()` en las reglas de crear publicación, comentario, like, reporte (publicación, comentario y aviso) y aviso. En la app: pestaña **Bloqueados**, "Bloquear al autor" en el reporte (solo admin) y el aviso "Tu cuenta está bloqueada para publicar y comentar" en Comunidad y en los comentarios. | script §11 |

## Límite de lecturas en reglas (máximo 10 por petición)
- Crear publicación ACADEMIA: 7 (antes 6) · comentar o dar like: 8 (antes 7) · reportar publicación: 8 · reportar comentario: 9 (antes 8).
- Crear aviso: 3 (users, coachApprovals, blockedUsers) · reportar aviso: 4 (aviso, users, coachApprovals, blockedUsers).
- Ocultar, restaurar, revisar, registro y bloqueo: 2 (admins y moderators).
- Los casos de peor caso se ejecutan en `client-moderation-check`, `client-community-check` y `client-comments-check`.

## Limitaciones
- **Registro y acción en el mismo batch, pero sin enlace en las reglas:** la app siempre escribe juntos el cambio y su entrada en `moderationActions`, pero las reglas no exigen la entrada al ocultar o revisar. Exigirla (con `existsAfter`) obligaría a cambiar los contratos y las pruebas de US-18 y US-19, que ocultan sin registro. Un moderador con un cliente propio podría ocultar sin dejar registro; el cambio sí guarda `moderatedBy`/`moderatedAt`.
- **Desbloquear borra `blockedUsers/{uid}`:** el historial de bloqueos queda en `moderationActions` (BLOCK/UNBLOCK).
- **Un bloqueado puede quitar su "Me gusta"** y sigue leyendo; solo pierde la capacidad de crear contenido o reportar.
- **Reporte repetido:** quien reporta no puede leer su reporte, así que la app no sabe si ya lo hizo; el segundo intento falla con "puede que ya lo hayas reportado".
- **Índices en producción:** las consultas `collectionGroup("reports")` por `status` y `collectionGroup("comments")` por `moderated` necesitan el índice de campo único con alcance *grupo de colecciones* (consola → Índices → Exenciones). Los reportes de avisos usan la misma colección `reports`, así que no hace falta otro índice.
- **Reportes antiguos (US-19)** sin `status` no salen en Pendientes.

## Otros
- **Sin conexión:** reportar, ocultar, restaurar, revisar y bloquear se guardan al instante y se ve "Pendiente de sincronizar".
- Solo colores de `MaterialTheme`.
