package dev.dreamteam.sportpro.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.ui.auth.AppRole

private data class HomeShortcut(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    userName: String?,
    roles: Set<AppRole>,
    coachApproved: Boolean?,
    isAdmin: Boolean,
    unreadAnnouncements: Int,
    onOpenRoles: () -> Unit,
    onOpenMatches: () -> Unit,
    onOpenTeams: () -> Unit,
    onOpenCommunity: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenTraining: () -> Unit
) {
    val firstName = userName?.trim()?.substringBefore(' ')?.takeIf(String::isNotBlank)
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
            announcements,
            HomeShortcut("Mis roles", "Consulta tu perfil", Icons.Default.Person, onOpenRoles)
        )
        isAdmin -> listOf(
            HomeShortcut("Partidos", "Consulta los encuentros", Icons.Default.SportsSoccer, onOpenMatches),
            HomeShortcut("Entrenamientos", "Sesiones y ejercicios", Icons.Default.FitnessCenter, onOpenTraining),
            announcements
        )
        else -> listOf(
            HomeShortcut("Mis roles", "Elige cómo participar", Icons.Default.Person, onOpenRoles),
            HomeShortcut("Comunidad", "Explora publicaciones", Icons.Default.Groups, onOpenCommunity),
            announcements
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        HomeHero(firstName)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Accesos rápidos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            shortcuts.chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { shortcut -> HomeShortcutCard(shortcut, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HomeHero(firstName: String?) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(listOf(colors.primary.copy(alpha = 0.28f), colors.surfaceVariant)),
                RoundedCornerShape(24.dp)
            )
            .heightIn(min = 178.dp)
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text("TU ESPACIO DEPORTIVO", style = MaterialTheme.typography.labelLarge,
            color = colors.primary, fontWeight = FontWeight.Bold)
        Text("Todo tu deporte,\nen un solo lugar.", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, color = colors.onSurface)
        Text(if (firstName == null) "Bienvenido a SportPro" else "Hola, $firstName",
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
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
