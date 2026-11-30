package dev.dreamteam.sportpro.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.data.model.Team
import dev.dreamteam.sportpro.data.model.TrainingSession
import dev.dreamteam.sportpro.data.repository.TeamDirectoryRepository
import dev.dreamteam.sportpro.data.repository.TrainingSessionRepository
import dev.dreamteam.sportpro.ui.auth.AppRole
import dev.dreamteam.sportpro.ui.components.Button
import dev.dreamteam.sportpro.ui.components.TextButton
import java.text.SimpleDateFormat
import java.util.Locale

private data class HomeShortcut(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    roles: Set<AppRole>,
    coachApproved: Boolean?,
    isAdmin: Boolean,
    unreadAnnouncements: Int,
    onOpenMatches: () -> Unit,
    onOpenTeams: () -> Unit,
    onOpenCommunity: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenTraining: () -> Unit,
    onPlanSession: () -> Unit
) {
    val isCoach = AppRole.COACH in roles && coachApproved == true
    val hasTeamAccess = AppRole.PLAYER in roles || AppRole.PARENT in roles ||
        (AppRole.COACH in roles && coachApproved == true)
    val announcementText = when (unreadAnnouncements) {
        0 -> "Noticias de tu equipo"
        1 -> "1 anuncio sin leer"
        else -> "$unreadAnnouncements anuncios sin leer"
    }
    val announcements = HomeShortcut("Anuncios", announcementText, Icons.Default.Campaign, onOpenAnnouncements)
    val shortcuts = when {
        hasTeamAccess -> listOf(
            HomeShortcut("Equipos", "Consulta tus equipos", Icons.Default.Shield, onOpenTeams),
            HomeShortcut("Partidos", "Consulta tus partidos", Icons.Default.SportsSoccer, onOpenMatches),
            announcements,
            HomeShortcut("Entrenamientos", "Sesiones y ejercicios", Icons.Default.FitnessCenter, onOpenTraining)
        )
        AppRole.COACH in roles && !isAdmin -> listOf(
            HomeShortcut("Comunidad", "Explora publicaciones", Icons.Default.Groups, onOpenCommunity),
            announcements
        )
        isAdmin -> listOf(
            HomeShortcut("Partidos", "Consulta los encuentros", Icons.Default.SportsSoccer, onOpenMatches),
            HomeShortcut("Entrenamientos", "Sesiones y ejercicios", Icons.Default.FitnessCenter, onOpenTraining),
            announcements
        )
        else -> listOf(
            HomeShortcut("Comunidad", "Explora publicaciones", Icons.Default.Groups, onOpenCommunity),
            announcements
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        if (AppRole.COACH in roles && coachApproved == false) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Aprobación pendiente", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Podrás gestionar equipos cuando aprueben tu cuenta de entrenador.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (isCoach) {
            CoachDashboard(
                unreadAnnouncements = unreadAnnouncements,
                onOpenTeams = onOpenTeams,
                onOpenTraining = onOpenTraining,
                onPlanSession = onPlanSession,
                onOpenMatches = onOpenMatches,
                onOpenAnnouncements = onOpenAnnouncements,
                onOpenCommunity = onOpenCommunity
            )
        } else if (shortcuts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    "Accesos rápidos",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                shortcuts.chunked(2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { shortcut -> HomeShortcutCard(shortcut, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CoachDashboard(
    unreadAnnouncements: Int,
    onOpenTeams: () -> Unit,
    onOpenTraining: () -> Unit,
    onPlanSession: () -> Unit,
    onOpenMatches: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenCommunity: () -> Unit
) {
    var teams by remember { mutableStateOf<List<Team>?>(null) }
    var sessions by remember { mutableStateOf<List<TrainingSession>?>(null) }
    var teamsError by remember { mutableStateOf(false) }
    var sessionsError by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val teamListener = TeamDirectoryRepository().listenOwnedTeams(
            onChange = { teams = it; teamsError = false },
            onError = { teamsError = true }
        )
        val sessionListener = TrainingSessionRepository().listenCreatedByMe(
            onChange = { sessions = it; sessionsError = false },
            onError = { sessionsError = true }
        )
        onDispose {
            teamListener?.remove()
            sessionListener?.remove()
        }
    }

    val nextSession = sessions?.filter(TrainingSession::isEditable)
        ?.minByOrNull { it.date?.seconds ?: Long.MAX_VALUE }
    val dateText = remember(nextSession?.date?.seconds) {
        nextSession?.date?.toDate()?.let {
            SimpleDateFormat("EEE d MMM · HH:mm", Locale.forLanguageTag("es-PE")).format(it)
        }
    }

    val teamLabel = when {
        teamsError -> "No se pudieron cargar tus equipos"
        teams == null -> "Cargando equipos…"
        teams?.isEmpty() == true -> "Aún no tienes equipos"
        teams?.size == 1 -> teams?.firstOrNull()?.name.orEmpty()
        else -> "${teams?.size} equipos a tu cargo"
    }
    val quickActions = listOf(
        HomeShortcut("Partidos", "", Icons.Default.SportsSoccer, onOpenMatches),
        HomeShortcut("Entrenamientos", "", Icons.Default.FitnessCenter, onOpenTraining),
        HomeShortcut(
            if (unreadAnnouncements > 0) "Anuncios ($unreadAnnouncements)" else "Anuncios",
            "", Icons.Default.Campaign, onOpenAnnouncements
        ),
        HomeShortcut("Comunidad", "", Icons.Default.Groups, onOpenCommunity)
    )

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Próximo entrenamiento", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Event, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    when {
                        sessionsError -> Text("No se pudieron cargar tus sesiones.", style = MaterialTheme.typography.bodyMedium)
                        sessions == null -> Text("Cargando sesiones…", style = MaterialTheme.typography.bodyMedium)
                        nextSession == null -> Text("No tienes sesiones programadas.", style = MaterialTheme.typography.bodyLarge)
                        else -> {
                            Text(nextSession.teamName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("$dateText · ${nextSession.category}", style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (nextSession == null) {
                        Button(
                            onClick = if (teams?.isEmpty() == true) onOpenTeams else onPlanSession,
                            modifier = Modifier.testTag("home_plan_session")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(if (teams?.isEmpty() == true) "Ver equipos" else "Planificar sesión", modifier = Modifier.padding(start = 6.dp))
                        }
                    } else {
                        TextButton(onClick = onOpenTraining) { Text("Ver entrenamientos") }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if ((teams?.size ?: 0) > 1) "Mis equipos" else "Mi equipo",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenTeams).padding(vertical = 14.dp, horizontal = 4.dp)
                    .testTag("coach_Equipos"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(teamLabel, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Accesos rápidos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            quickActions.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { action -> QuickAction(action, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun QuickAction(action: HomeShortcut, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = action.onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp).testTag("quick_${action.title}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp))
        Text(action.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HomeShortcutCard(shortcut: HomeShortcut, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = shortcut.onClick,
        modifier = modifier.heightIn(min = 150.dp).testTag("home_${shortcut.title}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                shortcut.icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.background(colors.primaryContainer, CircleShape).padding(10.dp)
            )
            Text(shortcut.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(shortcut.description, style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant)
        }
    }
}
