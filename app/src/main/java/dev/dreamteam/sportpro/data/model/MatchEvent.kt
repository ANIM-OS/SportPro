package dev.dreamteam.sportpro.data.model

import java.util.UUID

/**
 * US-13/14: evento de un partido REAL, guardado en matchFixtures/{matchId}/events/{id}. Equipo como
 * OWN/OPPONENT, jugador por uid (con copia del nombre) y datos extra por clave del catálogo.
 */
data class MatchEventRecord(
    val id: String = UUID.randomUUID().toString(),
    val matchId: String,
    val teamId: String = "",
    val typeId: String,
    val typeName: String,
    val minute: Int?,
    /** [EventTeams.OWN] o [EventTeams.OPPONENT]; null = sin especificar. */
    val team: String?,
    /** uid de un convocado (solo con team == OWN). */
    val playerId: String?,
    val notes: String,
    /** Datos extra del tipo; los de clase "player" guardan el uid del convocado. */
    val extraFields: Map<String, String> = emptyMap(),
    val authorId: String,
    /** Hora del celular al registrar (clientCreatedAt). */
    val createdAtMillis: Long = System.currentTimeMillis(),
    val voided: Boolean = false,
    val lastModifiedBy: String? = null,
    val lastModifiedAtMillis: Long? = null,
    val version: Int = 1,
    /** Copia del nombre del jugador al registrar o corregir (se muestra según el rol). */
    val playerName: String? = null,
    /** Copia de los nombres de los datos extra de clase "player" (Sale/Entra). */
    val extraNames: Map<String, String> = emptyMap(),
    val voidedBy: String? = null,
    val voidedAtMillis: Long? = null,
    /** Escrito en este celular y aún no confirmado por el servidor. */
    val pending: Boolean = false,
    /** US-15: copia de la casilla "Cuenta como gol" del tipo propio al registrar o corregir. */
    val countsAsGoal: Boolean = false
)

/**
 * US-14: una corrección o anulación. [previous] y [current] son los campos editables (mismas claves
 * que en Firestore: typeName, minute, team, playerId, playerName, notes, extras, extraNames, voided).
 */
data class EventAuditEntry(
    val eventId: String,
    val matchId: String,
    val version: Int,
    val action: String,
    val actorId: String,
    val changedAtMillis: Long,
    val previous: Map<String, Any?>,
    val current: Map<String, Any?>
)

/** Revisión tal como se guarda en events/{id}/revisions/{version}. */
data class EventRevision(val version: Int, val action: String, val previous: Map<String, Any?>, val by: String, val atMillis: Long)

/** Datos del partido real que necesitan registrar, corregir y mostrar eventos. */
data class MatchEventContext(
    val matchId: String,
    val teamId: String,
    val category: String,
    val kickoffMillis: Long,
    val ownName: String,
    val opponent: String,
    /** US-15: cuándo la entrenadora finalizó el partido (null = no lo finalizó). */
    val endedAtMillis: Long? = null
)

object EventTeams {
    const val OWN = "OWN"
    const val OPPONENT = "OPPONENT"
}

data class MatchScore(val own: Int, val opponent: Int, val goalsWithoutTeam: Int)

/** Jugador ofrecido al registrar: titulares primero, luego suplentes y el resto de convocados. */
data class PlayerOption(val id: String, val name: String, val role: String) {
    val label: String get() = when (role) { ROLE_STARTER -> "$name · Titular"; ROLE_BENCH -> "$name · Suplente"; else -> name }
    companion object {
        const val ROLE_STARTER = "STARTER"
        const val ROLE_BENCH = "BENCH"
        const val ROLE_CALLED = "CALLED"
    }
}

enum class MatchTab(val label: String) { INFO("Info"), CALLUP("Convocatoria"), LINEUP("Alineación"), LIVE("LIVE") }

enum class MatchViewerRole { OWNER, PLAYER, GUARDIAN, ADMIN }

/** Qué ve y qué puede hacer cada rol en el detalle del partido. */
data class MatchAccess(val tabs: List<MatchTab>, val canManage: Boolean, val canEditEvents: Boolean)

object MatchEvents {
    const val GOAL_TYPE = "gol"
    const val DEMO_PREFIX = "demo-"

    /**
     * Pestañas por rol (US-09/10/11 + LIVE). La dueña aprobada gestiona; jugador, tutor y admin solo
     * consultan. Con la convocatoria retirada o el partido cancelado no hay alineación ni LIVE.
     */
    fun access(role: MatchViewerRole, callupSelected: Boolean, cancelled: Boolean): MatchAccess {
        if (cancelled) return MatchAccess(listOf(MatchTab.INFO), canManage = false, canEditEvents = false)
        return when (role) {
            MatchViewerRole.OWNER -> MatchAccess(MatchTab.entries.toList(), canManage = true, canEditEvents = true)
            MatchViewerRole.ADMIN -> MatchAccess(MatchTab.entries.toList(), canManage = false, canEditEvents = false)
            MatchViewerRole.PLAYER, MatchViewerRole.GUARDIAN ->
                if (callupSelected) MatchAccess(MatchTab.entries.toList(), canManage = false, canEditEvents = false)
                else MatchAccess(listOf(MatchTab.INFO, MatchTab.CALLUP), canManage = false, canEditEvents = false)
        }
    }

    const val PENALTY_TYPE = "penal"
    const val PENALTY_GOAL = "Gol"

    /**
     * US-15: un evento válido suma un gol si es "gol", un "penal" con resultado "Gol" o un tipo propio
     * con "Cuenta como gol" (copiado en el evento). Sin autogol.
     */
    fun isGoal(event: MatchEventRecord): Boolean = !event.voided && (event.typeId == GOAL_TYPE ||
        (event.typeId == PENALTY_TYPE && event.extraFields["resultado"] == PENALTY_GOAL) ||
        (event.countsAsGoal && event.typeId.startsWith(EventCatalogRules.CUSTOM_PREFIX)))

    /** Eventos que suman al marcador (misma regla para LIVE, estadísticas y los hechos del resumen, US-23). */
    fun goalEvents(events: List<MatchEventRecord>): List<MatchEventRecord> = events.filter(::isGoal)

    /** Marcador: goles válidos (no anulados) en su versión actual, por OWN/OPPONENT. Sin equipo no cuentan. */
    fun score(events: List<MatchEventRecord>): MatchScore {
        val goals = goalEvents(events)
        return MatchScore(goals.count { it.team == EventTeams.OWN }, goals.count { it.team == EventTeams.OPPONENT },
            goals.count { it.team != EventTeams.OWN && it.team != EventTeams.OPPONENT })
    }

    /** Cronología por minuto (sin minuto al final) y, a igual minuto, por hora de registro. */
    fun chronology(events: List<MatchEventRecord>): List<MatchEventRecord> =
        events.sortedWith(compareBy<MatchEventRecord> { it.minute ?: Int.MAX_VALUE }.thenBy { it.createdAtMillis })

    /**
     * Convocados para elegir jugador: titulares (portero primero: P10 → P0), suplentes y el resto,
     * cada grupo por nombre dentro de su orden. Solo entran los convocados vigentes.
     */
    fun playerOptions(selectedIds: Collection<String>, lineup: List<MatchLineupEntry>, names: Map<String, String>): List<PlayerOption> {
        val called = selectedIds.toSet()
        val byId = lineup.filter { it.playerId in called }.associateBy { it.playerId }
        fun name(id: String) = names[id] ?: "Jugador"
        val starters = byId.values.filter { it.kind == "STARTER" }
            .sortedByDescending { it.position.removePrefix("P").toIntOrNull() ?: -1 }
            .map { PlayerOption(it.playerId, name(it.playerId), PlayerOption.ROLE_STARTER) }
        val bench = byId.values.filter { it.kind == "BENCH" }.map { PlayerOption(it.playerId, name(it.playerId), PlayerOption.ROLE_BENCH) }
            .sortedBy { it.name.lowercase() }
        val rest = called.filter { it !in byId }.map { PlayerOption(it, name(it), PlayerOption.ROLE_CALLED) }.sortedBy { it.name.lowercase() }
        return starters + bench + rest
    }

    /** Dato extra que se elige entre convocados: clase "player", o sale/entra de "cambio" guardados como texto. */
    fun isPlayerField(typeId: String, field: ExtraField): Boolean =
        field.kind == ExtraKinds.PLAYER || (typeId == "cambio" && field.key in setOf("sale", "entra"))

    fun teamLabel(code: String?, ownName: String, opponent: String): String = when (code) {
        EventTeams.OWN -> ownName.ifBlank { "Nuestro equipo" }
        EventTeams.OPPONENT -> opponent.ifBlank { "Rival" }
        else -> "Sin especificar"
    }

    fun isDemoMatch(matchId: String): Boolean = matchId.startsWith(DEMO_PREFIX)

    const val SAME_PLAYER_MESSAGE = "Sale y Entra deben ser jugadores distintos."
    const val REGISTER_HOURS = 24L
    const val CORRECT_DAYS = 7L
    private const val HOUR = 3_600_000L

    /** Tipo obligatorio, minuto 0-130 y, en un cambio, Sale distinto de Entra; mensaje de error o null. */
    fun validate(typeId: String, minute: String, extras: Map<String, String> = emptyMap()): String? {
        val parsed = minute.toIntOrNull()
        return when {
            typeId.isBlank() -> "Selecciona un tipo de evento."
            minute.isNotBlank() && (parsed == null || parsed !in 0..130) -> "Minuto inválido (0 a 130)."
            sameSaleEntra(extras) -> SAME_PLAYER_MESSAGE
            else -> null
        }
    }

    /**
     * Datos que el tipo exige en el catálogo (US-12) y faltan en el formulario, con su nombre visible.
     * Mismo criterio que las reglas: requiredCore (minuto, equipo, jugador, observaciones) y requiredExtra.
     * El jugador solo cuenta con "Nuestro equipo" (las reglas exigen team == OWN para playerId).
     */
    fun missingRequired(type: EventType, minute: String, team: String, playerId: String, notes: String,
        extras: Map<String, String>): List<String> {
        val requiredCore = if (requiresSide(type.id, type.countsAsGoal))
            (type.requiredCore + CoreFields.TEAM).distinct() else type.requiredCore
        val core = requiredCore.filter { field ->
            when (field) {
                CoreFields.MINUTE -> minute.isBlank()
                CoreFields.TEAM -> team !in listOf(EventTeams.OWN, EventTeams.OPPONENT)
                CoreFields.PLAYER -> playerId.isBlank() || team != EventTeams.OWN
                CoreFields.NOTES -> notes.isBlank()
                else -> false
            }
        }.map(CoreFields::label)
        val extra = type.extraFields.filter { it.required && extras[it.key].isNullOrBlank() }.map { it.label }
        return core + extra
    }

    /**
     * Validación completa antes de guardar: la básica ([validate]) y, si se conoce el tipo, sus datos
     * obligatorios. Así el error se ve al instante y no al sincronizar (sin conexión el evento
     * aparecería y luego desaparecería al rechazarlo el servidor).
     */
    fun validateEvent(type: EventType?, typeId: String, minute: String, team: String, playerId: String, notes: String,
        extras: Map<String, String>): String? {
        validate(typeId, minute, extras)?.let { return it }
        if (team.isNotBlank() && team !in listOf(EventTeams.OWN, EventTeams.OPPONENT))
            return "Selecciona un equipo válido."
        val effectiveType = type ?: EventType(typeId, typeId)
        val missing = missingRequired(effectiveType, minute, team, playerId, notes, extras)
        return if (missing.isEmpty()) null
        else "Faltan datos obligatorios de «${effectiveType.name}»: ${missing.joinToString(", ")}."
    }

    /** Los nueve tipos base y los tipos propios que cuentan como gol necesitan un lado. */
    fun requiresSide(typeId: String, countsAsGoal: Boolean = false): Boolean =
        typeId in EventCatalogRules.BASE_IDS ||
            (typeId.startsWith(EventCatalogRules.CUSTOM_PREFIX) && countsAsGoal)

    /** También es obligatorio si el catálogo exige Equipo o Jugador. */
    fun isTeamRequired(type: EventType?): Boolean =
        type != null && (requiresSide(type.id, type.countsAsGoal) ||
            CoreFields.TEAM in type.requiredCore || CoreFields.PLAYER in type.requiredCore)

    /** Equipo al elegir un tipo: si exige Jugador se pone el propio para activar el selector de jugador. */
    fun teamForType(type: EventType?, currentTeam: String): String =
        if (type != null && CoreFields.PLAYER in type.requiredCore) EventTeams.OWN else currentTeam

    const val TEAM_COACH_LABEL = "Entrenadora del equipo"

    /**
     * Cómo se muestra quién registró, corrigió o anuló: si fue la dueña del partido y quien mira es otra
     * persona, "Entrenadora del equipo" (no se lee users/{uid} ni se expone su nombre o correo). null =
     * mostrar el nombre como hasta ahora (la propia dueña ve el suyo).
     */
    fun actorLabel(actorId: String?, ownerId: String, viewerId: String?): String? =
        if (!actorId.isNullOrBlank() && ownerId.isNotBlank() && actorId == ownerId && viewerId != ownerId) TEAM_COACH_LABEL else null

    /** Un cambio no puede tener al mismo jugador en Sale y Entra (también lo exigen las reglas). */
    fun sameSaleEntra(extras: Map<String, String>): Boolean {
        val out = extras["sale"].orEmpty()
        return out.isNotBlank() && out == extras["entra"]
    }

    /**
     * Se registra desde el inicio del partido hasta 24 h después (las reglas usan la hora del servidor)
     * y mientras la entrenadora no lo haya finalizado (US-15).
     */
    fun canRegister(nowMillis: Long, kickoffMillis: Long, endedAtMillis: Long? = null): Boolean =
        endedAtMillis == null && nowMillis >= kickoffMillis && nowMillis < kickoffMillis + REGISTER_HOURS * HOUR

    /** Se corrige y anula hasta 7 días después del inicio. */
    fun canCorrect(nowMillis: Long, kickoffMillis: Long): Boolean =
        nowMillis < kickoffMillis + CORRECT_DAYS * 24 * HOUR

    /** Campos editables tal como se guardan (y como `previous` en el historial). Los vacíos no se incluyen. */
    fun editableSnapshot(event: MatchEventRecord): Map<String, Any?> = buildMap {
        put("typeId", event.typeId)
        put("typeName", event.typeName)
        event.minute?.let { put("minute", it.toLong()) }
        event.team?.let { put("team", it) }
        event.playerId?.let { put("playerId", it) }
        event.playerName?.let { put("playerName", it) }
        event.notes.takeIf { it.isNotBlank() }?.let { put("notes", it) }
        put("extras", event.extraFields)
        put("extraNames", event.extraNames)
        put("voided", event.voided)
    }

    /**
     * Historial de US-14 (más reciente primero): cada corrección o anulación con su valor anterior
     * (`previous` de la revisión) y el nuevo (el `previous` de la revisión siguiente o el estado actual).
     */
    fun historyEntries(matchId: String, eventId: String, revisions: List<EventRevision>, current: Map<String, Any?>): List<EventAuditEntry> {
        val byVersion = revisions.associateBy { it.version }
        return revisions.filter { it.action != "CREATE" }.sortedByDescending { it.version }.map { rev ->
            EventAuditEntry(eventId, matchId, rev.version, rev.action, rev.by, rev.atMillis, rev.previous,
                byVersion[rev.version + 1]?.previous ?: current)
        }
    }

    /**
     * Nombres de jugadores que puede ver cada rol (mismo criterio que la alineación, US-11/US-22):
     * dueña → plantilla actual + copias; jugador → copias del evento; tutor → solo su jugador
     * (el resto "Compañero"); admin → ninguno ("Jugador"). Devuelve los nombres y la etiqueta por defecto.
     */
    fun visibleNames(role: MatchViewerRole, events: List<MatchEventRecord>, rosterNames: Map<String, String>,
        childId: String = "", childName: String = ""): Pair<Map<String, String>, String> {
        val snapshots = buildMap {
            events.forEach { e ->
                if (e.playerId != null && e.playerName != null) put(e.playerId, e.playerName)
                e.extraNames.forEach { (key, name) -> e.extraFields[key]?.let { id -> put(id, name) } }
            }
        }
        return when (role) {
            MatchViewerRole.OWNER -> (snapshots + rosterNames) to "Jugador"
            MatchViewerRole.PLAYER -> snapshots to "Jugador"
            MatchViewerRole.GUARDIAN -> mapOf(childId to (snapshots[childId] ?: childName)).filterKeys { it.isNotBlank() } to "Compañero"
            MatchViewerRole.ADMIN -> emptyMap<String, String>() to "Jugador"
        }
    }
}
