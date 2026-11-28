package dev.dreamteam.sportpro.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.ui.auth.AppRole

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
    val canManageTeams = AppRole.COACH in roles && coachApproved == true
    val isPlayer = AppRole.PLAYER in roles
    val isParent = AppRole.PARENT in roles
    val hasTeamAccess = canManageTeams || isPlayer || isParent
    val coachOnly = AppRole.COACH in roles && !canManageTeams && !isPlayer && !isParent && !isAdmin

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (firstName == null) "Hola" else "Hola, $firstName", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold)
            Text("¿Qué quieres hacer hoy?", style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Text("Tu próximo paso", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        when {
            canManageTeams -> HomeActionCard(
                title = "Gestionar convocatorias",
                description = "Selecciona jugadores y prepara la alineación de un partido.",
                icon = Icons.Default.Groups,
                emphasized = true,
                onClick = onOpenTeams
            )
            isPlayer || isParent -> HomeActionCard(
                title = "Revisar convocatorias",
                description = "Consulta los partidos y confirma la disponibilidad.",
                icon = Icons.Default.Groups,
                emphasized = true,
                onClick = onOpenTeams
            )
            coachOnly -> HomeActionCard(
                title = "Explorar la comunidad",
                description = if (coachApproved == false)
                    "Consulta las publicaciones mientras se aprueba tu rol de entrenador."
                else "Consulta las publicaciones de la comunidad.",
                icon = Icons.Default.Groups,
                emphasized = true,
                onClick = onOpenCommunity
            )
            isAdmin -> HomeActionCard(
                title = "Consultar partidos",
                description = "Revisa los encuentros registrados.",
                icon = Icons.Default.SportsSoccer,
                emphasized = true,
                onClick = onOpenMatches
            )
            else -> HomeActionCard(
                title = "Elegir mis roles",
                description = "Selecciona cómo participarás en SportPro.",
                icon = Icons.Default.Person,
                emphasized = true,
                onClick = onOpenRoles
            )
        }

        if (unreadAnnouncements > 0) {
            HomeActionCard(
                title = if (unreadAnnouncements == 1) "Tienes 1 anuncio sin leer" else "Tienes $unreadAnnouncements anuncios sin leer",
                description = "Revisa las novedades de tus equipos.",
                icon = Icons.Default.Campaign,
                onClick = onOpenAnnouncements
            )
        }

        if (roles.isNotEmpty() || isAdmin) {
            Text("Accesos rápidos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (hasTeamAccess) {
                HomeActionCard(
                    title = "Partidos",
                    description = "Consulta tus próximos encuentros y resultados.",
                    icon = Icons.Default.SportsSoccer,
                    onClick = onOpenMatches
                )
            }
            if (hasTeamAccess || isAdmin) {
                HomeActionCard(
                    title = "Entrenamientos",
                    description = "Sesiones, asistencia y ejercicios.",
                    icon = Icons.Default.FitnessCenter,
                    onClick = onOpenTraining
                )
            }
            if (unreadAnnouncements == 0) {
                HomeActionCard(
                    title = "Anuncios",
                    description = "Avisos de tus equipos.",
                    icon = Icons.Default.Campaign,
                    onClick = onOpenAnnouncements
                )
            }
        }
    }
}

@Composable
private fun HomeActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
