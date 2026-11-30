package dev.dreamteam.sportpro

import dev.dreamteam.sportpro.data.model.DraftResult
import dev.dreamteam.sportpro.data.model.EventTeams
import dev.dreamteam.sportpro.data.model.MatchEventRecord
import dev.dreamteam.sportpro.data.model.MatchSummaries
import dev.dreamteam.sportpro.data.repository.MatchSummaryService
import dev.dreamteam.sportpro.data.repository.SummaryGenerator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** US-23: armado del prompt, hechos calculados por la app y servicio con un generador falso. */
class MatchSummaryTest {
    private var n = 0
    private fun ev(typeId: String, typeName: String = typeId, minute: Int? = 10, team: String? = EventTeams.OWN,
        player: String? = null, playerName: String? = null, extras: Map<String, String> = emptyMap(),
        extraNames: Map<String, String> = emptyMap(), notes: String = "", voided: Boolean = false) =
        MatchEventRecord(id = "e${n++}", matchId = "m", typeId = typeId, typeName = typeName, minute = minute, team = team,
            playerId = player, notes = notes, extraFields = extras, authorId = "coach", voided = voided,
            playerName = playerName, extraNames = extraNames)

    private val events = listOf(
        ev("gol", "Gol", minute = 12, player = "uid-paula", playerName = "Paula"),
        ev("gol", "Gol", minute = 30, team = EventTeams.OPPONENT),
        ev("gol", "Gol", minute = 40, player = "uid-fantasma", playerName = "Fantasma", voided = true),
        ev("tarjeta", "Tarjeta", minute = 55, player = "uid-lucia", playerName = "Lucía", extras = mapOf("color" to "Amarilla")),
        ev("cambio", "Cambio", minute = 60, extras = mapOf("sale" to "uid-paula", "entra" to "uid-ana"),
            extraNames = mapOf("sale" to "Paula", "entra" to "Ana")),
        ev("falta", "Falta", minute = 70, notes = "Llamar a su mamá al 999111222", extras = mapOf("detalle" to "999 888 777", "zona" to "Área"))
    )

    private class FakeGenerator(private val reply: () -> String) : SummaryGenerator {
        var calls = 0
        var lastPrompt = ""
        override val modelName = "fake-model"
        override suspend fun generate(prompt: String): String { calls++; lastPrompt = prompt; return reply() }
    }

    @Test
    fun prompt_usesOnlyValidEvents() {
        val prompt = MatchSummaries.prompt(events, "Halcones", "Águilas")!!
        assertFalse("Un evento anulado no llega a la IA", "Fantasma" in prompt)
        assertTrue("minuto 12 | tipo: Gol | equipo: Halcones | jugador: Paula" in prompt)
        assertTrue("Marcador final: Halcones 1 - 1 Águilas" in prompt)
        assertEquals(5, prompt.lines().count { it.startsWith("- minuto") })
    }

    @Test
    fun prompt_hasNoSensitiveOrUnknownData() {
        val prompt = MatchSummaries.prompt(events, "Halcones", "Águilas")!!
        assertFalse("Las observaciones libres no se envían", "mamá" in prompt || "999111222" in prompt)
        assertFalse("Un dato extra con 7 o más dígitos no se envía", "999 888 777" in prompt)
        assertFalse("Los uid no se envían", "uid-" in prompt)
        assertTrue("Los datos extra seguros sí", "zona: Área" in prompt)
        assertTrue("Los nombres salen de las copias del evento", "sale: Paula" in prompt && "entra: Ana" in prompt)
        assertTrue("Prohíbe inventar", "No inventes" in prompt)
    }

    @Test
    fun prompt_forbidsOrderingEventsWithoutMinuteAndHomeAway() {
        val prompt = MatchSummaries.prompt(events + ev("penal", "Penal", minute = null, extras = mapOf("resultado" to "Gol")),
            "Halcones", "Águilas")!!
        assertTrue("El evento sin minuto llega marcado", "minuto sin minuto | tipo: Penal" in prompt)
        assertTrue("No ubicarlo en el tiempo ni deducir su orden",
            "sin ubicarlos en el tiempo" in prompt && "ni deduzcas su orden" in prompt)
        assertTrue("No decir local o visitante", "No digas quién fue local o visitante" in prompt)
        assertTrue("Ni otros datos fuera de los eventos", "u otros datos que no estén en los eventos" in prompt)
    }

    @Test
    fun prompt_isNullWithoutValidEvents() {
        assertNull(MatchSummaries.prompt(emptyList(), "Halcones", "Águilas"))
        assertNull(MatchSummaries.prompt(listOf(ev("gol", voided = true)), "Halcones", "Águilas"))
        assertNull(MatchSummaries.facts(listOf(ev("gol", voided = true)), "Halcones", "Águilas", emptyMap()))
    }

    @Test
    fun safeValue_dropsContactLikeValues() {
        assertNull(MatchSummaries.safeValue("ana@correo.com"))
        assertNull(MatchSummaries.safeValue("+51 999-888-777"))
        assertEquals("Amarilla", MatchSummaries.safeValue(" Amarilla "))
        assertNull(MatchSummaries.safeValue("  "))
    }

    @Test
    fun facts_areComputedFromValidEventsOnly() {
        val facts = MatchSummaries.facts(events, "Halcones", "Águilas", MatchSummaries.eventNames(events))!!
        assertEquals(1, facts.score.own)
        assertEquals(1, facts.score.opponent)
        assertEquals(listOf("12' · Gol · Halcones · Paula", "30' · Gol · Águilas"), facts.goals.map { it.label })
        assertEquals(listOf("55' · Tarjeta Amarilla · Halcones · Lucía"), facts.cards.map { it.label })
        assertEquals(listOf("60' · Cambio · Halcones · sale Paula · entra Ana"), facts.substitutions.map { it.label })
        assertEquals(5, facts.validEvents)
    }

    @Test
    fun facts_withoutNames_showGenericPlayer() {
        val facts = MatchSummaries.facts(events, "Halcones", "Águilas", emptyMap())!!
        assertEquals("12' · Gol · Halcones · Jugador", facts.goals.first().label)
    }

    @Test
    fun service_withoutValidEvents_doesNotCallTheAi() = runBlocking {
        val fake = FakeGenerator { "No debería llamarse" }
        val result = MatchSummaryService(fake).draft(listOf(ev("gol", voided = true)), "Halcones", "Águilas")
        assertEquals(DraftResult.NoValidEvents, result)
        assertEquals(0, fake.calls)
    }

    @Test
    fun service_returnsCleanDraftAndModel() = runBlocking {
        val fake = FakeGenerator { "  Los Halcones empataron.  " }
        val result = MatchSummaryService(fake).draft(events, "Halcones", "Águilas")
        assertEquals(DraftResult.Success("Los Halcones empataron.", "fake-model"), result)
        assertEquals(1, fake.calls)
        assertFalse("Fantasma" in fake.lastPrompt)
    }

    @Test
    fun service_longDraftIsCutToTheRulesLimit() = runBlocking {
        val result = MatchSummaryService(FakeGenerator { "a".repeat(5000) }).draft(events, "Halcones", "Águilas")
        assertEquals(MatchSummaries.MAX_TEXT, (result as DraftResult.Success).text.length)
    }

    private class QuotaExceededException : RuntimeException("quota")
    /** Mismo nombre y mensaje que el del SDK (com.google.firebase.ai.type.RequestTimeoutException). */
    private class RequestTimeoutException : RuntimeException("The request failed to complete in the allotted time.")

    @Test
    fun service_mapsAiErrorsToClearMessages() = runBlocking {
        val quota = MatchSummaryService(FakeGenerator { throw QuotaExceededException() }).draft(events, "Halcones", "Águilas")
        assertEquals(DraftResult.Failure("Se agotó la cuota gratuita de la IA. Inténtalo más tarde."), quota)
        val empty = MatchSummaryService(FakeGenerator { "   " }).draft(events, "Halcones", "Águilas")
        assertTrue(empty is DraftResult.Failure)
        val offline = MatchSummaries.aiErrorMessage(RuntimeException("x", java.net.UnknownHostException("host")))
        assertEquals("Sin conexión con la IA. Revisa tu conexión e inténtalo de nuevo.", offline)
    }

    @Test
    fun aiErrors_haveDistinctMessages() {
        val e = MatchSummaries.AiError::class.java
        assertEquals(MatchSummaries.AiError.CONFIG, MatchSummaries.aiError(RuntimeException("HTTP 401 {\"message\": \"Firebase App Check token is invalid.\", \"status\": \"UNAUTHENTICATED\"}")))
        assertEquals(MatchSummaries.AiError.CONFIG, MatchSummaries.aiError(RuntimeException("API key not valid. Please pass a valid API key.")))
        assertEquals(MatchSummaries.AiError.QUOTA, MatchSummaries.aiError(RuntimeException("RESOURCE_EXHAUSTED: Quota exceeded")))
        assertEquals(MatchSummaries.AiError.MODEL, MatchSummaries.aiError(RuntimeException("models/gemini-x is not found for API version v1beta (NOT_FOUND)")))
        assertEquals(MatchSummaries.AiError.TIMEOUT, MatchSummaries.aiError(RuntimeException("x", java.net.SocketTimeoutException("read"))))
        assertEquals(MatchSummaries.AiError.TIMEOUT, MatchSummaries.aiError(RequestTimeoutException()))
        assertEquals("La IA tardó demasiado. Inténtalo de nuevo.", MatchSummaries.aiErrorMessage(RequestTimeoutException()))
        assertEquals(MatchSummaries.AiError.OFFLINE, MatchSummaries.aiError(RuntimeException("x", java.net.UnknownHostException("Unable to resolve host"))))
        assertEquals(MatchSummaries.AiError.UNKNOWN, MatchSummaries.aiError(IllegalStateException("algo raro")))
        assertEquals(MatchSummaries.AiError.BUSY, MatchSummaries.aiError(RuntimeException("This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.")))
        assertEquals(8, e.enumConstants!!.map { it.message }.distinct().size)
    }

    @Test
    fun facts_useTheSameGoalRuleAsTheLiveScore() {
        val withPenalties = events + listOf(
            ev("penal", "Penal", minute = null, extras = mapOf("resultado" to "Gol")),
            ev("penal", "Penal", minute = 80, extras = mapOf("resultado" to "Fallado")),
            ev("eq_olimpico", "Gol olímpico", minute = 85, team = EventTeams.OPPONENT).copy(countsAsGoal = true),
            ev("gol", "Gol", minute = 88, team = null))
        val facts = MatchSummaries.facts(withPenalties, "Halcones", "Águilas", emptyMap())!!
        val live = dev.dreamteam.sportpro.data.model.MatchEvents.score(withPenalties)
        assertEquals(live, facts.score)
        assertEquals(dev.dreamteam.sportpro.data.model.MatchEvents.goalEvents(withPenalties).size, facts.goals.size)
        assertTrue("— · Penal · Halcones" in facts.goals.map { it.label })
        assertFalse(facts.goals.any { it.label.startsWith("80'") })
    }

    @Test
    fun validText_respectsLimits() {
        assertFalse(MatchSummaries.validText("   "))
        assertTrue(MatchSummaries.validText("Texto"))
        assertFalse(MatchSummaries.validText("a".repeat(MatchSummaries.MAX_TEXT + 1)))
    }
}
