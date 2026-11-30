package dev.dreamteam.sportpro.data.model

/**
 * US-23/24: resumen narrativo del partido. Los HECHOS (marcador, goles, tarjetas, cambios y cifras) los
 * calcula la app con los eventos válidos; la IA solo redacta la narración a partir de esos mismos datos.
 * Se guarda en matchSummaries/{matchId} con el borrador original de la IA (aiDraft) y el texto revisado.
 * Funciones puras, sin Firebase, para poder probarlas.
 */
object SummaryStatus {
    const val DRAFT = "DRAFT"
    const val APPROVED = "APPROVED"
}

data class MatchSummary(
    val matchId: String,
    val teamId: String,
    /** Texto tal como lo devolvió la IA; no se edita (solo se reemplaza al volver a generar en borrador). */
    val aiDraft: String,
    /** Texto revisado por la entrenadora; al aprobar es la versión final. */
    val text: String,
    val status: String,
    val model: String,
    val generatedAtMillis: Long? = null,
    val updatedBy: String? = null,
    val updatedAtMillis: Long? = null,
    val approvedBy: String? = null,
    val approvedAtMillis: Long? = null,
    /** Escrito en este celular y aún no confirmado por el servidor. */
    val pending: Boolean = false
) {
    val approved: Boolean get() = status == SummaryStatus.APPROVED
}

/** Un hecho con su minuto (null = sin minuto) y su descripción ya legible. */
data class FactLine(val minute: Int?, val text: String) {
    val label: String get() = "${minute?.let { "$it'" } ?: "—"} · $text"
}

/** Hechos del partido calculados por la app (no por la IA) con los eventos válidos. */
data class MatchFacts(
    val ownName: String,
    val opponent: String,
    val score: MatchScore,
    val goals: List<FactLine>,
    val cards: List<FactLine>,
    val substitutions: List<FactLine>,
    val stats: MatchStatsSummary,
    val validEvents: Int
)

/** Resultado de pedir el borrador a la IA. */
sealed interface DraftResult {
    data class Success(val text: String, val model: String) : DraftResult
    /** US-23 #4: sin eventos válidos no se genera (ni se llama a la IA). */
    data object NoValidEvents : DraftResult
    data class Failure(val message: String) : DraftResult
}

object MatchSummaries {
    const val MAX_TEXT = 4000
    const val NO_EVENTS_MESSAGE = "Este partido no tiene eventos válidos: no se puede generar el resumen."
    const val UNKNOWN_PLAYER = "Jugador"
    private const val MAX_VALUE = 60

    /** US-23 #1: solo eventos no anulados, en su versión actual y en orden cronológico. */
    fun validEvents(events: List<MatchEventRecord>): List<MatchEventRecord> =
        MatchEvents.chronology(events.filter { !it.voided })

    /**
     * Nombres de jugadores tal como están copiados en los eventos (jugador y datos extra de clase
     * "player"). Es la única fuente de nombres: nunca la plantilla ni el perfil (US-23 #2 y #6).
     */
    fun eventNames(events: List<MatchEventRecord>): Map<String, String> = buildMap {
        events.forEach { e ->
            if (e.playerId != null && !e.playerName.isNullOrBlank()) put(e.playerId, e.playerName)
            e.extraNames.forEach { (key, name) -> e.extraFields[key]?.takeIf { name.isNotBlank() }?.let { put(it, name) } }
        }
    }

    private fun teamName(code: String?, ownName: String, opponent: String): String? = when (code) {
        EventTeams.OWN -> ownName.ifBlank { "Nuestro equipo" }
        EventTeams.OPPONENT -> opponent.ifBlank { "Rival" }
        else -> null
    }

    /**
     * Hechos con los eventos válidos; null si no hay ninguno. [names] son los nombres que puede ver
     * quien mira (la dueña: los copiados en los eventos; el admin: ninguno, "Jugador").
     */
    fun facts(events: List<MatchEventRecord>, ownName: String, opponent: String, names: Map<String, String>): MatchFacts? {
        val valid = validEvents(events)
        if (valid.isEmpty()) return null
        fun player(id: String?): String? = id?.takeIf { it.isNotBlank() }?.let { names[it] ?: UNKNOWN_PLAYER }
        fun line(e: MatchEventRecord, vararg parts: String?) =
            FactLine(e.minute, listOfNotNull(*parts).filter { it.isNotBlank() }.joinToString(" · "))
        // Misma regla que el marcador del LIVE: MatchEvents.goalEvents / MatchEvents.score.
        val goals = MatchEvents.goalEvents(valid).map { e ->
            line(e, e.typeName, teamName(e.team, ownName, opponent) ?: "Sin equipo (no cuenta)", player(e.playerId))
        }
        val cards = valid.filter { it.typeId == MatchStats.CARD_TYPE }.map { e ->
            line(e, "Tarjeta ${e.extraFields["color"].orEmpty()}".trim(), teamName(e.team, ownName, opponent), player(e.playerId))
        }
        val subs = valid.filter { it.typeId == MatchStats.SUB_TYPE }.map { e ->
            line(e, "Cambio", teamName(e.team, ownName, opponent),
                player(e.extraFields["sale"])?.let { "sale $it" }, player(e.extraFields["entra"])?.let { "entra $it" })
        }
        return MatchFacts(ownName, opponent, MatchEvents.score(valid), goals, cards, subs, MatchStats.forMatch(valid), valid.size)
    }

    /**
     * Valor de un dato extra que se puede enviar a la IA. Se descartan los que parecen datos de contacto
     * (correo o 7 o más dígitos) por si alguien los escribió en un campo de texto (US-23 #6).
     */
    fun safeValue(value: String): String? {
        val v = value.trim()
        if (v.isBlank() || '@' in v || v.count(Char::isDigit) >= 7) return null
        return v.take(MAX_VALUE)
    }

    /**
     * Línea de un evento para la IA: minuto, tipo, equipo, jugador (nombre copiado en el evento) y datos
     * extra seguros. Nunca se envían uid, observaciones libres, categoría, edad, contacto ni datos físicos.
     */
    fun eventLine(e: MatchEventRecord, ownName: String, opponent: String): String {
        val names = eventNames(listOf(e))
        val parts = mutableListOf("minuto ${e.minute ?: "sin minuto"}", "tipo: ${e.typeName.take(MAX_VALUE)}")
        teamName(e.team, ownName, opponent)?.let { parts += "equipo: $it" }
        e.playerId?.let { id -> names[id]?.let { parts += "jugador: $it" } }
        e.extraFields.toSortedMap().forEach { (key, value) ->
            val shown = if (key in e.extraNames) names[value] else safeValue(value)
            shown?.let { parts += "$key: $it" }
        }
        return "- " + parts.joinToString(" | ")
    }

    /**
     * Prompt para la IA (US-23 #1, #2 y #6). null si no hay eventos válidos (US-23 #4). Solo usa los
     * eventos válidos, los nombres de los dos equipos y el marcador calculado por la app.
     */
    fun prompt(events: List<MatchEventRecord>, ownName: String, opponent: String): String? {
        val valid = validEvents(events)
        if (valid.isEmpty()) return null
        val own = ownName.ifBlank { "Nuestro equipo" }
        val rival = opponent.ifBlank { "Rival" }
        val score = MatchEvents.score(valid)
        return buildString {
            appendLine("Eres un redactor deportivo. Escribe en español una crónica breve (2 o 3 párrafos, máximo 1200 caracteres) del partido entre $own y $rival.")
            appendLine("Reglas obligatorias:")
            appendLine("- Usa SOLO los datos de la lista de eventos. No inventes jugadas, nombres, minutos, resultados, lesiones, clima, público ni declaraciones.")
            appendLine("- No menciones a ningún jugador que no aparezca en la lista. Si un dato no está, no lo supongas.")
            appendLine("- Los eventos marcados como \"sin minuto\" puedes mencionarlos, pero sin ubicarlos en el tiempo: no digas cuándo ocurrieron ni deduzcas su orden respecto a los demás.")
            appendLine("- No digas quién fue local o visitante, ni el estadio, la fecha, el torneo u otros datos que no estén en los eventos.")
            appendLine("- No incluyas edades, categorías, datos de contacto ni datos físicos.")
            appendLine("- El marcador final es $own ${score.own} - ${score.opponent} $rival; no lo contradigas.")
            appendLine("- Escribe solo la narración: sin títulos, sin listas y sin repetir la tabla de datos.")
            appendLine()
            appendLine("Marcador final: $own ${score.own} - ${score.opponent} $rival")
            appendLine("Eventos válidos en orden:")
            valid.forEach { appendLine(eventLine(it, own, rival)) }
        }.trim()
    }

    /** Texto de la IA listo para guardar: sin espacios sobrantes y dentro del límite de las reglas. */
    fun cleanDraft(text: String): String = text.trim().take(MAX_TEXT)

    /** El texto editado se puede guardar o aprobar: no vacío y dentro del límite. */
    fun validText(text: String): Boolean = text.isNotBlank() && text.length <= MAX_TEXT

    /** Tipo de fallo de la IA; cada uno tiene su mensaje. */
    enum class AiError(val message: String) {
        OFFLINE("Sin conexión con la IA. Revisa tu conexión e inténtalo de nuevo."),
        TIMEOUT("La IA tardó demasiado. Inténtalo de nuevo."),
        BUSY("La IA está saturada en este momento. Inténtalo en unos minutos."),
        QUOTA("Se agotó la cuota gratuita de la IA. Inténtalo más tarde."),
        CONFIG("La IA no está bien configurada en Firebase (permisos, App Check o API). Avisa a la administración."),
        MODEL("El modelo de IA no está disponible. Avisa a la administración para actualizarlo."),
        BLOCKED("La IA no pudo redactar este resumen. Inténtalo de nuevo."),
        UNKNOWN("No se pudo generar el resumen. Inténtalo de nuevo.")
    }

    /**
     * Clasifica el fallo por el nombre de las clases y los mensajes de la cadena de causas, para no
     * depender de los tipos concretos del SDK (y poder probarlo sin Firebase). El detalle técnico va al log.
     */
    fun aiError(error: Throwable): AiError {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val names = chain.mapNotNull { it::class.simpleName }
        val text = chain.joinToString(" ") { it.message.orEmpty() }
        fun has(vararg parts: String) = parts.any { text.contains(it, ignoreCase = true) }
        fun named(vararg parts: String) = names.any { n -> parts.any { n.contains(it) } }
        return when {
            named("Quota") || has("RESOURCE_EXHAUSTED", "quota", "HTTP 429", "code\": 429", "\"code\":429") -> AiError.QUOTA
            named("ServiceDisabled", "InvalidAPIKey", "APINotConfigured") ||
                has("App Check", "AppCheck", "UNAUTHENTICATED", "PERMISSION_DENIED", "API key", "API_KEY", "SERVICE_DISABLED",
                    "has not been used", "is disabled", "HTTP 401", "HTTP 403") -> AiError.CONFIG
            named("UnsupportedModel") || has("NOT_FOUND", "HTTP 404", "is not found", "not supported for generateContent",
                "no longer available", "model not found") -> AiError.MODEL
            named("PromptBlocked", "ResponseStopped", "ContentBlocked") -> AiError.BLOCKED
            has("high demand", "overloaded", "UNAVAILABLE", "HTTP 503", "try again later") -> AiError.BUSY
            // Un tiempo de espera agotado no es "sin conexión" (RequestTimeoutException del SDK, sockets o corrutinas).
            named("Timeout") || has("failed to complete in the allotted time", "timed out", "timeout") -> AiError.TIMEOUT
            named("UnknownHost", "ConnectException", "SocketException", "SSLException", "IOException", "NoRouteToHost") ||
                has("Unable to resolve host", "Failed to connect") -> AiError.OFFLINE
            else -> AiError.UNKNOWN
        }
    }

    fun aiErrorMessage(error: Throwable): String = aiError(error).message
}
