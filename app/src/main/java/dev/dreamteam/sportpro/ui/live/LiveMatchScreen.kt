package dev.dreamteam.sportpro.ui.live

import dev.dreamteam.sportpro.data.model.MatchStatus
import dev.dreamteam.sportpro.ui.callups.rememberMinuteClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import dev.dreamteam.sportpro.ui.components.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import dev.dreamteam.sportpro.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import com.google.firebase.auth.FirebaseAuth
import dev.dreamteam.sportpro.data.model.GuardianLink
import dev.dreamteam.sportpro.data.model.Team
import dev.dreamteam.sportpro.data.repository.LiveEventRepository
import dev.dreamteam.sportpro.data.repository.MonthlyFeeRepository
import dev.dreamteam.sportpro.data.repository.PlayerProfileRepository
import dev.dreamteam.sportpro.data.repository.TeamDirectoryRepository
import dev.dreamteam.sportpro.ui.callups.CallupMatch
import dev.dreamteam.sportpro.ui.callups.CallupRepository
import dev.dreamteam.sportpro.ui.callups.MatchEditor
import dev.dreamteam.sportpro.ui.callups.PlayerCallup
import dev.dreamteam.sportpro.ui.callups.dateLabel
import dev.dreamteam.sportpro.ui.matches.MatchDetailScreen
import dev.dreamteam.sportpro.ui.matches.MatchEntry
import dev.dreamteam.sportpro.ui.matches.MatchViewer

private enum class MatchSection(val label: String) {
    COACH("Entrenador"), PLAYER("Jugador"), GUARDIAN("Tutor"), ADMIN("Administración")
}

/**
 * Pestaña Partidos: los partidos REALES (matchFixtures, US-09) de cada rol. Al tocar uno se abre su
 * detalle con Info · Convocatoria · Alineación · LIVE (MatchDetailScreen).
 */
@Composable
fun LiveMatchScreen(isCoach: Boolean, isPlayer: Boolean, isGuardian: Boolean,
    teamIdFilter: String? = null, preferMember: Boolean = false, onBack: () -> Unit = {}) {
    var opened by remember { mutableStateOf<MatchEntry?>(null) }
    var isAdmin by remember { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<MatchSection?>(null) }
    LaunchedEffect(Unit) { MonthlyFeeRepository().checkAdmin { isAdmin = it } }
    // Los eventos ahora viven en Firestore: los que se guardaban solo en el celular se descartan una vez (D4).
    val context = LocalContext.current
    val removedLocal = remember { LiveEventRepository(context).discardLocalEvents() }
    opened?.let { entry ->
        MatchDetailScreen(entry, onBack = { opened = null })
        return
    }
    val open: (MatchEntry) -> Unit = { opened = it }
    val sections = buildList {
        if (isCoach) add(MatchSection.COACH)
        if (isPlayer) add(MatchSection.PLAYER)
        if (isGuardian) add(MatchSection.GUARDIAN)
        if (isAdmin) add(MatchSection.ADMIN)
    }
    val section = chosen?.takeIf { it in sections }
        ?: if (preferMember) sections.firstOrNull { it != MatchSection.COACH } ?: sections.firstOrNull()
        else sections.firstOrNull()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (teamIdFilter != null) TextButton(onClick = onBack) { Text("← Equipos") }
        Text(if (teamIdFilter == null) "Partidos" else "Partidos del equipo", style = MaterialTheme.typography.headlineSmall)
        if (sections.size > 1) {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sections.forEach { option ->
                    FilterChip(selected = section == option, onClick = { chosen = option }, label = { Text(option.label) })
                }
            }
        }
        if (removedLocal > 0) Text("Se descartaron $removedLocal eventos que estaban guardados solo en este celular. Desde ahora los eventos se comparten con todos.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        when (section) {
            MatchSection.COACH -> CoachMatches(open, teamIdFilter)
            MatchSection.PLAYER -> PlayerMatches(open, teamIdFilter)
            MatchSection.GUARDIAN -> GuardianMatches(open, teamIdFilter)
            MatchSection.ADMIN -> AdminMatches(open, teamIdFilter)
            null -> Text("Selecciona un rol para consultar partidos.")
        }
    }
}

@Composable
private fun CoachMatches(open: (MatchEntry) -> Unit, teamIdFilter: String?) {
    val directory = remember { TeamDirectoryRepository() }
    val repository = remember { CallupRepository() }
    var teams by remember { mutableStateOf<List<Team>>(emptyList()) }
    var matchesByTeam by remember { mutableStateOf<Map<String, List<CallupMatch>>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var creatingFor by remember { mutableStateOf<Team?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    DisposableEffect(directory) {
        val listener = directory.listenOwnedTeams({ teams = it.filter { team -> team.type == "EQUIPO" }; loading = false; error = null },
            { error = it; loading = false })
        onDispose { listener?.remove() }
    }
    val teamIds = teams.map { it.id }
    DisposableEffect(teamIds) {
        matchesByTeam = emptyMap()
        val listeners = teams.map { team ->
            repository.matches(team.id, { matches -> matchesByTeam = matchesByTeam + (team.id to matches); error = null },
                { error = it })
        }
        onDispose { listeners.forEach { it.remove() } }
    }
    creatingFor?.let { team ->
        MatchEditor(team, null, repository, onDismiss = { creatingFor = null },
            onSaved = { creatingFor = null; message = "Partido registrado en ${team.name}." })
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    val visibleTeams = teams.filter { teamIdFilter == null || it.id == teamIdFilter }
    if (!loading && visibleTeams.isEmpty() && error == null) {
        Text(if (teamIdFilter == null) "Aún no tienes equipos registrados."
            else "Este equipo no aparece entre los que gestionas.")
    }
    val now = rememberMinuteClock()
    visibleTeams.forEachIndexed { index, team ->
        if (index > 0) HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(team.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Button(onClick = { creatingFor = team }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Nuevo partido")
                }
            }
            val matches = matchesByTeam[team.id]
            if (matches == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (matches?.isEmpty() == true) Text("Aún no hay partidos de este equipo.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val inProgress = matches.orEmpty().filter { it.status(now) == MatchStatus.LIVE }
                .sortedBy { it.kickoff.toDate().time }
            val upcoming = matches.orEmpty().filter { it.kickoff.toDate().time > now }
                .sortedBy { it.kickoff.toDate().time }
            val previous = matches.orEmpty().filter { it.status(now) == MatchStatus.FINISHED }
                .sortedByDescending { it.kickoff.toDate().time }
            if (inProgress.isNotEmpty()) Text("En juego", style = MaterialTheme.typography.titleMedium)
            inProgress.forEach { match ->
                key(match.id) { MatchCard(match, null, featured = true) {
                    open(MatchEntry(match.copy(teamName = team.name), MatchViewer.Owner(team)))
                } }
            }
            if (upcoming.isNotEmpty()) Text(if (upcoming.size == 1) "Próximo partido" else "Próximos partidos",
                style = MaterialTheme.typography.titleMedium)
            upcoming.forEachIndexed { matchIndex, match ->
                key(match.id) { MatchCard(match, null, featured = matchIndex == 0) {
                    open(MatchEntry(match.copy(teamName = team.name), MatchViewer.Owner(team)))
                } }
            }
            if (previous.isNotEmpty()) Text("Anteriores", style = MaterialTheme.typography.titleMedium)
            previous.forEach { match ->
                key(match.id) { MatchCard(match, null) {
                    open(MatchEntry(match.copy(teamName = team.name), MatchViewer.Owner(team)))
                } }
            }
        }
    }
}

@Composable
private fun PlayerMatches(open: (MatchEntry) -> Unit, teamIdFilter: String?) {
    val repository = remember { CallupRepository() }
    var rows by remember { mutableStateOf<List<PlayerCallup>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(repository) {
        val listener = repository.mySelections({ rows = it; loading = false; error = null },
            { rows = emptyList(); loading = false; error = it })
        onDispose { listener.remove() }
    }
    Text("Mis partidos como jugador", style = MaterialTheme.typography.titleMedium)
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val callups = rows.filter { teamIdFilter == null || it.teamId == teamIdFilter }
        .distinctBy { it.matchId }
    if (!loading && callups.isEmpty() && error == null) Text("Aún no tienes convocatorias de partido.")
    callups.forEach { row -> key(row.id) { PlayerMatch(row, repository, open) } }
}

@Composable
private fun PlayerMatch(row: PlayerCallup, repository: CallupRepository, open: (MatchEntry) -> Unit) {
    var match by remember(row.matchId) { mutableStateOf<CallupMatch?>(null) }
    var error by remember(row.matchId) { mutableStateOf<String?>(null) }
    var loading by remember(row.matchId) { mutableStateOf(true) }
    var cancelled by remember(row.matchId) { mutableStateOf(false) }
    DisposableEffect(row.matchId) {
        val listener = repository.match(row.matchId, { match = it; error = null; loading = false; cancelled = false },
            { match = null; error = it; loading = false },
            { match = null; error = null; loading = false; cancelled = true })
        onDispose { listener.remove() }
    }
    val teamName = row.encounter?.teamName.orEmpty()
    val current = (match ?: row.encounter)?.copy(teamName = teamName)
    if (current != null) MatchCard(current, teamName.takeIf { it.isNotBlank() }, cancelled,
        callupLabel = if (row.selected) null else "Convocatoria retirada") {
        open(MatchEntry(current, MatchViewer.Player(row)))
    }
    else if (!loading) PreviousCallupCard(row.selected)
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (!loading && match == null && !cancelled) Text(error ?: "No se pudo confirmar el partido; se muestran los últimos datos guardados.",
        style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun GuardianMatches(open: (MatchEntry) -> Unit, teamIdFilter: String?) {
    if (FirebaseAuth.getInstance().currentUser?.isEmailVerified != true) {
        Text("Verifica tu correo y vincula al jugador desde Equipos para consultar sus partidos.")
        return
    }
    val profiles = remember { PlayerProfileRepository() }
    val repository = remember { CallupRepository() }
    var links by remember { mutableStateOf<List<GuardianLink>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(profiles) {
        val listener = profiles.listenLinkedPlayers({ links = it; loading = false; error = null },
            { links = emptyList(); loading = false; error = it })
        onDispose { listener?.remove() }
    }
    Text("Partidos de mis jugadores vinculados", style = MaterialTheme.typography.titleMedium)
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (!loading && links.isEmpty() && error == null) Text("Aún no tienes jugadores vinculados.")
    links.forEach { link -> key(link.id) { GuardianPlayerMatches(link, repository, open, teamIdFilter) } }
}

@Composable
private fun GuardianPlayerMatches(link: GuardianLink, repository: CallupRepository, open: (MatchEntry) -> Unit,
    teamIdFilter: String?) {
    var rows by remember(link.playerId) { mutableStateOf<List<PlayerCallup>>(emptyList()) }
    var error by remember(link.playerId) { mutableStateOf<String?>(null) }
    DisposableEffect(link.playerId) {
        val listener = repository.playerSelections(link.playerId, { rows = it; error = null }, { rows = emptyList(); error = it })
        onDispose { listener.remove() }
    }
    Text(link.playerName, style = MaterialTheme.typography.titleSmall)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    rows.filter { teamIdFilter == null || it.teamId == teamIdFilter }
        .distinctBy { it.matchId }.forEach { row ->
        key(row.id) {
            row.encounter?.let { encounter -> GuardianMatch(row, encounter, link, repository, open) }
                ?: PreviousCallupCard(row.selected)
        }
    }
}

@Composable
private fun PreviousCallupCard(selected: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (selected) "Convocatoria anterior" else "Convocatoria retirada",
                style = MaterialTheme.typography.titleMedium)
            Text("El entrenador debe actualizar los datos de esta convocatoria.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GuardianMatch(row: PlayerCallup, encounter: CallupMatch, link: GuardianLink, repository: CallupRepository, open: (MatchEntry) -> Unit) {
    // El tutor no lee el partido; el listener solo indica si ya no existe (cancelado).
    var cancelled by remember(row.matchId) { mutableStateOf(false) }
    DisposableEffect(row.matchId) {
        val listener = repository.match(row.matchId, { cancelled = false }, { }, { cancelled = true })
        onDispose { listener.remove() }
    }
    MatchCard(encounter, encounter.teamName.takeIf { it.isNotBlank() }, cancelled,
        callupLabel = if (row.selected) null else "Convocatoria retirada") {
        open(MatchEntry(encounter, MatchViewer.Guardian(row, link.playerName)))
    }
}

/** Admin (solo lectura): todos los partidos. Los nombres de equipo y jugadores no se leen (US-22). */
@Composable
private fun AdminMatches(open: (MatchEntry) -> Unit, teamIdFilter: String?) {
    val repository = remember { CallupRepository() }
    var matches by remember { mutableStateOf<List<CallupMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(repository) {
        val listener = repository.allMatches({ matches = it; loading = false; error = null }, { error = it; loading = false })
        onDispose { listener.remove() }
    }
    HorizontalDivider()
    Text("Todos los partidos (administración, solo lectura)", style = MaterialTheme.typography.titleMedium)
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (!loading && matches.isEmpty() && error == null) Text("No hay partidos registrados.")
    matches.filter { teamIdFilter == null || it.teamId == teamIdFilter }.forEach { match ->
        key(match.id) { MatchCard(match, null) { open(MatchEntry(match, MatchViewer.Admin)) } }
    }
}

@Composable
private fun MatchCard(match: CallupMatch, teamName: String?, cancelled: Boolean = false,
    callupLabel: String? = null, featured: Boolean = false, onOpen: () -> Unit) {
    val now = rememberMinuteClock()
    val status = if (cancelled) MatchStatus.CANCELLED else match.status(now)
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = if (featured) colors.primary.copy(alpha = 0.1f) else colors.surface),
        border = BorderStroke(1.dp, if (featured) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (featured) 8.dp else 5.dp)) {
                Text(if (teamName.isNullOrBlank()) "vs ${match.opponent}" else "$teamName vs ${match.opponent}",
                    style = if (featured) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text(dateLabel(match.kickoff.toDate().time),
                    style = if (featured) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(match.category, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Surface(shape = RoundedCornerShape(50),
                        color = if (status == MatchStatus.LIVE || status == MatchStatus.NOT_STARTED)
                            colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant) {
                        Text(status.label, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (status == MatchStatus.LIVE || status == MatchStatus.NOT_STARTED)
                                colors.primary else colors.onSurfaceVariant)
                    }
                }
                callupLabel?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.error) }
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                tint = colors.onSurfaceVariant)
        }
    }
}
