package dev.dreamteam.sportpro.ui.announcements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.data.model.Announcement
import dev.dreamteam.sportpro.data.model.AnnouncementAccess
import dev.dreamteam.sportpro.data.model.AnnouncementTeam
import dev.dreamteam.sportpro.data.model.Announcements
import dev.dreamteam.sportpro.data.repository.AnnouncementRepository
import dev.dreamteam.sportpro.data.repository.announcementErrorMessage
import dev.dreamteam.sportpro.ui.callups.dateLabel
import dev.dreamteam.sportpro.ui.components.TextButton

/** Bandeja de US-17. Abrir el detalle marca únicamente ese anuncio como leído. */
@Composable
fun AnnouncementsScreen(
    feed: AnnouncementFeed,
    isAdmin: Boolean,
    onBack: () -> Unit
) {
    val repository = remember { AnnouncementRepository() }
    var filter by remember { mutableStateOf<String?>(null) }
    if (filter != null && feed.teams.none { it.teamId == filter }) filter = null
    var message by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Announcement?>(null) }
    var toDelete by remember { mutableStateOf<Announcement?>(null) }

    var adminTeams by remember { mutableStateOf<List<AnnouncementTeam>>(emptyList()) }
    var adminTeam by remember { mutableStateOf<String?>(null) }
    var adminList by remember { mutableStateOf<List<Announcement>>(emptyList()) }
    DisposableEffect(isAdmin) {
        val registration = if (isAdmin) repository.listenAdminTeams { rows ->
            adminTeams = rows.map { (id, category) ->
                AnnouncementTeam(id, listOf("Equipo", category, id.take(6)).filter(String::isNotBlank).joinToString(" · "), AnnouncementAccess.ADMIN)
            }
        } else null
        onDispose { registration?.remove() }
    }
    DisposableEffect(adminTeam) {
        adminList = emptyList()
        val registration = adminTeam?.let { id -> repository.listenTeam(id, { adminList = it }, { message = it }) }
        onDispose { registration?.remove() }
    }

    opened?.let { item ->
        AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text(item.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(item.type.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(item.body, style = MaterialTheme.typography.bodyLarge)
                    item.createdAtMillis?.let {
                        Text(dateLabel(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { opened = null }) { Text("Cerrar") } },
            dismissButton = {
                if (Announcements.canDelete(item, feed.viewerId, isAdmin)) {
                    TextButton(onClick = { opened = null; toDelete = item }) { Text("Borrar") }
                }
            }
        )
    }
    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Borrar anuncio?") },
            text = { Text("«${item.title}» dejará de verse para todo el equipo.") },
            confirmButton = { TextButton(onClick = {
                repository.delete(item.id).addOnFailureListener { message = announcementErrorMessage(it) }
                toDelete = null
            }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } }
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver a Más") }
            Text("Anuncios", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        Text("Avisos de convocatorias, entrenamientos y cambios de horario", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (feed.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (feed.teams.size > 1) AnnouncementChipRow(
            listOf("Todos") + feed.teams.map { it.name },
            selected = if (filter == null) 0 else feed.teams.indexOfFirst { it.teamId == filter } + 1
        ) { i -> filter = if (i == 0) null else feed.teams[i - 1].teamId }

        if (!feed.loading && feed.teams.isEmpty() && !isAdmin) {
            EmptyAnnouncements("Aún no perteneces a ningún equipo. Cuando formes parte de uno verás sus anuncios.")
        } else {
            val groups = Announcements.grouped(feed.teams, feed.byTeam, filter)
            val visible = if (filter == null) groups.filter { (team, items) ->
                items.isNotEmpty() || feed.errors[team.teamId] != null
            } else groups
            if (!feed.loading && feed.teams.isNotEmpty() && visible.isEmpty()) {
                EmptyAnnouncements("Todavía no hay anuncios. Aparecerán al guardar una convocatoria, planificar un entrenamiento o cambiar un horario.")
            }
            visible.forEach { (team, items) ->
                TeamSection(team, items, feed, feed.errors[team.teamId], repository, { message = it }) { opened = it }
            }
        }

        if (isAdmin) {
            HorizontalDivider()
            Text("Administración", style = MaterialTheme.typography.titleMedium)
            Text("Elige un equipo para ver sus avisos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (adminTeams.isEmpty()) Text("No hay equipos con partidos registrados.", style = MaterialTheme.typography.bodySmall)
            else AnnouncementChipRow(adminTeams.map { it.name }, adminTeams.indexOfFirst { it.teamId == adminTeam }) {
                adminTeam = adminTeams[it].teamId
            }
            adminTeams.firstOrNull { it.teamId == adminTeam }?.let { team ->
                TeamSection(team, Announcements.sorted(adminList), feed, null, repository, { message = it }) { opened = it }
            }
        }
    }
}

@Composable
private fun EmptyAnnouncements(text: String) {
    Card(Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TeamSection(
    team: AnnouncementTeam,
    items: List<Announcement>,
    feed: AnnouncementFeed,
    error: String?,
    repository: AnnouncementRepository,
    onError: (String) -> Unit,
    onOpen: (Announcement) -> Unit
) {
    Text(team.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (items.isEmpty() && error == null) EmptyAnnouncements("Todavía no hay anuncios para este equipo.")
    items.forEach { item ->
        val unread = team.notifies && Announcements.isUnread(item, feed.viewerId, feed.lastSeen[team.teamId], feed.seenIds)
        Card(Modifier.fillMaxWidth().clickable {
            onOpen(item)
            if (unread) repository.markAnnouncementSeen(item.id).addOnFailureListener { onError(announcementErrorMessage(it)) }
        }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(item.type.label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    if (unread) Text("Nuevo", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium)
                }
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(item.body, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                item.createdAtMillis?.let {
                    Text(dateLabel(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item.pending) Text("Pendiente de sincronizar", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
internal fun AnnouncementChipRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(label) })
        }
    }
}
