package dev.dreamteam.sportpro.ui.matches

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.data.model.DraftResult
import dev.dreamteam.sportpro.data.model.MatchEventContext
import dev.dreamteam.sportpro.data.model.MatchEventRecord
import dev.dreamteam.sportpro.data.model.MatchFacts
import dev.dreamteam.sportpro.data.model.MatchStatus
import dev.dreamteam.sportpro.data.model.MatchSummaries
import dev.dreamteam.sportpro.data.model.MatchSummary
import dev.dreamteam.sportpro.data.repository.FirebaseSummaryGenerator
import dev.dreamteam.sportpro.data.repository.MatchSummaryRepository
import dev.dreamteam.sportpro.data.repository.MatchSummaryService
import dev.dreamteam.sportpro.ui.callups.dateLabel
import dev.dreamteam.sportpro.ui.callups.rememberMinuteClock
import kotlinx.coroutines.launch

/**
 * US-23/24: pestaña Resumen (dueña aprobada y admin en solo lectura). Arriba los hechos que calcula la app
 * con los eventos válidos; abajo la narración de la IA, editable mientras está en borrador. Al aprobar queda
 * la versión final y se muestra junto al borrador original de la IA para comparar.
 */
@Composable
internal fun MatchSummaryTab(ctx: MatchEventContext, events: List<MatchEventRecord>, canEdit: Boolean, eventsError: String?) {
    val repository = remember { MatchSummaryRepository() }
    val service = remember { MatchSummaryService(FirebaseSummaryGenerator()) }
    val scope = rememberCoroutineScope()
    var summary by remember(ctx.matchId) { mutableStateOf<MatchSummary?>(null) }
    var loaded by remember(ctx.matchId) { mutableStateOf(false) }
    var error by remember(ctx.matchId) { mutableStateOf<String?>(null) }
    var generating by remember { mutableStateOf(false) }
    var editing by remember(ctx.matchId) { mutableStateOf("") }
    var dirty by remember(ctx.matchId) { mutableStateOf(false) }
    var confirmApprove by remember { mutableStateOf(false) }
    var confirmRegenerate by remember { mutableStateOf(false) }
    DisposableEffect(ctx.matchId) {
        val subscription = repository.listen(ctx.matchId, { current ->
            summary = current; loaded = true
            if (!dirty) editing = current?.text.orEmpty()
        }, { error = it; loaded = true })
        onDispose { subscription.remove() }
    }
    val now = rememberMinuteClock()
    val finished = MatchStatus.of(ctx.kickoffMillis, ctx.endedAtMillis, now) == MatchStatus.FINISHED
    // Nombres: la dueña ve los copiados en los eventos; el admin no ve nombres (US-22).
    val names = if (canEdit) MatchSummaries.eventNames(events) else emptyMap()
    val facts = MatchSummaries.facts(events, ctx.ownName, ctx.opponent, names)
    val current = summary

    fun generate() {
        generating = true; error = null
        scope.launch {
            try {
                when (val result = service.draft(events, ctx.ownName, ctx.opponent)) {
                    is DraftResult.Success -> {
                        repository.saveDraft(current, ctx.matchId, ctx.teamId, result.text, result.model) { error = it }
                        dirty = false; editing = result.text
                    }
                    DraftResult.NoValidEvents -> error = MatchSummaries.NO_EVENTS_MESSAGE
                    is DraftResult.Failure -> error = result.message
                }
            } finally {
                // El botón vuelve a estar activo pase lo que pase (también si se agota el tiempo).
                generating = false
            }
        }
    }

    if (confirmApprove) AlertDialog(onDismissRequest = { confirmApprove = false },
        title = { Text("¿Aprobar el resumen?") },
        text = { Text("Se guardará esta versión como final y ya no se podrá editar ni volver a generar.") },
        confirmButton = { TextButton(onClick = {
            confirmApprove = false; dirty = false
            repository.approve(ctx.matchId, editing.trim()) { error = it }
        }) { Text("Aprobar") } },
        dismissButton = { TextButton(onClick = { confirmApprove = false }) { Text("Cancelar") } })
    if (confirmRegenerate) AlertDialog(onDismissRequest = { confirmRegenerate = false },
        title = { Text("¿Volver a generar?") },
        text = { Text("El nuevo borrador de la IA reemplazará el texto actual, también tus cambios.") },
        confirmButton = { TextButton(onClick = { confirmRegenerate = false; generate() }) { Text("Generar") } },
        dismissButton = { TextButton(onClick = { confirmRegenerate = false }) { Text("Cancelar") } })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        eventsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (facts == null) Text(MatchSummaries.NO_EVENTS_MESSAGE, color = MaterialTheme.colorScheme.error)
        else FactsCard(facts)

        Text("Narración", style = MaterialTheme.typography.titleMedium)
        Text("Redactada por IA con los mismos eventos y revisada por la entrenadora. Los hechos de arriba los calcula la app.",
            style = MaterialTheme.typography.bodySmall)
        when {
            !loaded -> LinearProgressIndicator(Modifier.fillMaxWidth())
            current?.approved == true -> ApprovedSummary(current)
            canEdit -> {
                if (current == null) {
                    Button(onClick = { generate() }, enabled = facts != null && finished && !generating, modifier = Modifier.fillMaxWidth()) {
                        Text(if (generating) GENERATING else "Generar resumen con IA")
                    }
                } else {
                    OutlinedTextField(value = editing, onValueChange = { editing = it.take(MatchSummaries.MAX_TEXT); dirty = true },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Texto del resumen (borrador)") }, minLines = 6,
                        supportingText = { Text("${editing.length}/${MatchSummaries.MAX_TEXT}") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { dirty = false; repository.saveText(ctx.matchId, editing.trim()) { error = it } },
                            enabled = dirty && MatchSummaries.validText(editing)) { Text("Guardar borrador") }
                        Button(onClick = { confirmApprove = true }, enabled = MatchSummaries.validText(editing) && !generating) { Text("Aprobar") }
                    }
                    TextButton(onClick = { if (editing.trim() != current.aiDraft) confirmRegenerate = true else generate() },
                        enabled = facts != null && finished && !generating) { Text(if (generating) GENERATING else "Volver a generar") }
                    current.model.takeIf { it.isNotBlank() }?.let { Text("Modelo: $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (!finished) Text("Podrás generar el resumen cuando el partido esté finalizado.", style = MaterialTheme.typography.bodySmall)
            }
            current == null -> Text("Todavía no hay resumen para este partido.")
            else -> {
                Text("Borrador (aún no aprobado)", fontWeight = FontWeight.Bold)
                Text(current.text)
            }
        }
        if (current?.pending == true) Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (!canEdit) Text("Vista de administración (solo lectura).", style = MaterialTheme.typography.bodySmall)
    }
}

private const val GENERATING = "Generando… puede tardar hasta un minuto"

/** US-23 #3: hechos calculados por la app, separados de la narración. */
@Composable
private fun FactsCard(facts: MatchFacts) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Hechos del partido (calculados con ${facts.validEvents} eventos válidos)", style = MaterialTheme.typography.labelLarge)
            Text("${facts.ownName}  ${facts.score.own} - ${facts.score.opponent}  ${facts.opponent}", style = MaterialTheme.typography.headlineSmall)
            FactSection("Goles", facts.goals.map { it.label })
            FactSection("Tarjetas", facts.cards.map { it.label })
            FactSection("Cambios", facts.substitutions.map { it.label })
            val own = facts.stats.own
            val rival = facts.stats.opponent
            Text("Faltas ${own.fouls}-${rival.fouls} · Córners ${own.corners}-${rival.corners} · Fueras de juego ${own.offsides}-${rival.offsides}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun FactSection(title: String, lines: List<String>) {
    Text(title, fontWeight = FontWeight.Bold)
    if (lines.isEmpty()) Text("Ninguno", style = MaterialTheme.typography.bodySmall)
    lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
}

/** US-24 #3 y #5: versión final aprobada y borrador original de la IA para comparar. */
@Composable
private fun ApprovedSummary(summary: MatchSummary) {
    Text("Versión final aprobada", fontWeight = FontWeight.Bold)
    summary.approvedAtMillis?.let { Text("Aprobado el ${dateLabel(it)} (hora local).", style = MaterialTheme.typography.bodySmall) }
    Text(summary.text)
    HorizontalDivider()
    Text("Borrador original de la IA", fontWeight = FontWeight.Bold)
    Text(if (summary.aiDraft == summary.text) "Sin cambios respecto a la versión final." else summary.aiDraft,
        style = MaterialTheme.typography.bodyMedium)
    summary.model.takeIf { it.isNotBlank() }?.let { Text("Modelo: $it", style = MaterialTheme.typography.bodySmall) }
}
