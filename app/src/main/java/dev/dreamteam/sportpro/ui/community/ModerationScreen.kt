package dev.dreamteam.sportpro.ui.community

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import dev.dreamteam.sportpro.ui.components.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import dev.dreamteam.sportpro.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import dev.dreamteam.sportpro.data.model.BlockedUser
import dev.dreamteam.sportpro.data.model.ModeratedContent
import dev.dreamteam.sportpro.data.model.ModerationRules
import dev.dreamteam.sportpro.data.model.ModerationTarget
import dev.dreamteam.sportpro.data.model.ReportGroup
import dev.dreamteam.sportpro.data.repository.CommunityRepository
import dev.dreamteam.sportpro.data.repository.ModerationRepository
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private fun limaDate(timestamp: Timestamp?): String =
    timestamp?.let {
        SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("es", "PE"))
            .apply { timeZone = TimeZone.getTimeZone("America/Lima") }.format(it.toDate())
    } ?: "Fecha pendiente"

/** Acción que espera el motivo en el diálogo. */
private sealed interface PendingAction {
    val title: String
    val confirm: String
    val initial: String
    data class Toggle(val target: ModerationTarget, val hide: Boolean, override val initial: String, val reportCount: Int?) : PendingAction {
        override val title get() = if (hide) "Ocultar contenido" else "Restaurar contenido"
        override val confirm get() = if (hide) "OCULTAR" else "RESTAURAR"
    }
    data class Review(val group: ReportGroup, val authorId: String) : PendingAction {
        override val title get() = "Marcar como revisado (${group.count} ${if (group.count == 1) "reporte" else "reportes"})"
        override val confirm get() = "MARCAR REVISADO"
        override val initial get() = "Revisado: no infringe las normas"
    }
    data class Block(val userId: String, val userName: String, override val initial: String) : PendingAction {
        override val title get() = "Bloquear a $userName"
        override val confirm get() = "BLOQUEAR"
    }
    data class Unblock(val user: BlockedUser) : PendingAction {
        override val title get() = "Desbloquear a ${user.userName}"
        override val confirm get() = "DESBLOQUEAR"
        override val initial get() = ""
    }
}

/**
 * US-21: pantalla de Moderación (solo moderador o admin; las reglas lo exigen igual). Reportes pendientes
 * agrupados por contenido (publicaciones, comentarios y avisos), el más reportado primero, con Ocultar/Restaurar
 * y "Marcar como revisado"; sección "Ocultos" para restaurar y, para el admin, "Bloqueados". Cada acción pide el
 * motivo y queda en moderationActions. Sin conexión se ve "Pendiente de sincronizar". Solo colores del tema.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModerationScreen(onBack: () -> Unit) {
    val repo = remember { ModerationRepository() }
    val viewerId = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    var allowed by remember { mutableStateOf<Boolean?>(null) }
    var isAdmin by remember { mutableStateOf(false) }
    var tab by remember { mutableIntStateOf(0) }
    var liveGroups by remember { mutableStateOf(emptyList<ReportGroup>()) }
    // Reportes recién marcados como revisados: salen de Pendientes al instante; si el servidor lo rechaza, vuelven.
    var reviewedPaths by remember { mutableStateOf(emptySet<String>()) }
    // Al confirmar una acción o tras un error de consulta, se vuelven a escuchar las listas desde el servidor.
    var refresh by remember { mutableIntStateOf(0) }
    var hidden by remember { mutableStateOf(emptyList<ModeratedContent>()) }
    var blockedUsers by remember { mutableStateOf(emptyList<BlockedUser>()) }
    var contents by remember { mutableStateOf(emptyMap<String, ModeratedContent?>()) }
    var unsynced by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }

    DisposableEffect(Unit) {
        CommunityRepository().checkModerator(onResult = { allowed = it }, onError = { allowed = false })
        repo.checkAdmin { isAdmin = it }
        onDispose { }
    }
    DisposableEffect(allowed, refresh) {
        if (allowed != true) onDispose { } else {
            val r = repo.observePendingReports(onUpdate = { liveGroups = it }, onError = { error = it })
            val h = repo.observeHidden(onUpdate = { hidden = it }, onError = { error = it })
            val b = repo.observeBlocked(onUpdate = { blockedUsers = it }, onError = { error = it })
            onDispose { r.remove(); h.remove(); b.remove() }
        }
    }
    val groups = liveGroups.mapNotNull { g ->
        g.reports.filterNot { it.path in reviewedPaths }.takeIf { it.isNotEmpty() }?.let { g.copy(reports = it) }
    }
    // Texto, autor y estado (visible u oculto) del contenido de cada grupo, en vivo.
    val targets = groups.map { it.target }.distinctBy { it.key }
    DisposableEffect(targets) {
        val listeners = targets.map { t -> repo.observeContent(t) { content -> contents = contents + (t.key to content) } }
        onDispose { listeners.forEach { it.remove() } }
    }
    val blockedIds = blockedUsers.map { it.userId }.toSet()

    // Cada acción: se guarda al instante; el contador indica lo que falta confirmar con el servidor.
    fun act(done: String, run: (onSaved: () -> Unit, onSynced: () -> Unit, onError: (String) -> Unit) -> Unit) {
        error = null
        unsynced++
        run({ notice = done }, { unsynced = (unsynced - 1).coerceAtLeast(0) },
            { unsynced = (unsynced - 1).coerceAtLeast(0); error = it })
    }

    pendingAction?.let { action ->
        ModerationReasonDialog(title = action.title, confirmLabel = action.confirm, initial = action.initial,
            onDismiss = { pendingAction = null },
            onConfirm = { reason ->
                pendingAction = null
                when (action) {
                    is PendingAction.Toggle -> act(if (action.hide) "Contenido ocultado" else "Contenido restaurado") { s, y, e ->
                        repo.setHidden(action.target, action.hide, reason, s, y, e, action.reportCount)
                    }
                    is PendingAction.Review -> {
                        val paths = action.group.reports.map { it.path }.toSet()
                        reviewedPaths = reviewedPaths + paths
                        act("Reportes marcados como revisados") { s, y, e ->
                            repo.markReviewed(action.group, action.authorId, reason, s,
                                { y(); refresh++ },
                                { msg -> reviewedPaths = reviewedPaths - paths; e(msg) })
                        }
                    }
                    is PendingAction.Block -> act("Cuenta bloqueada") { s, y, e -> repo.block(action.userId, action.userName, reason, s, y, e) }
                    is PendingAction.Unblock -> act("Cuenta desbloqueada") { s, y, e -> repo.unblock(action.user.userId, reason, s, y, e) }
                }
            })
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        TextButton(onClick = onBack) { Text("← VOLVER A COMUNIDAD") }
        Text("MODERACIÓN", style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        when (allowed) {
            null -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            false -> Text("No tienes permisos de moderación.", color = MaterialTheme.colorScheme.error)
            true -> {
                PrimaryScrollableTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background, edgePadding = 0.dp) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("PENDIENTES (${groups.size})") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("OCULTOS (${hidden.size})") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("BLOQUEADOS (${blockedUsers.size})") })
                }
                if (unsynced > 0) Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp) }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    when (tab) {
                        0 -> {
                            if (groups.isEmpty()) item { Empty("No hay reportes pendientes.") }
                            items(groups, key = { it.key }) { group ->
                                val content = contents[group.key]
                                val authorId = content?.authorId.orEmpty()
                                ReportGroupCard(group, content,
                                    canBlock = ModerationRules.canBlock(authorId, viewerId, isAdmin, blockedIds),
                                    authorBlocked = authorId in blockedIds,
                                    onToggle = { hide ->
                                        pendingAction = PendingAction.Toggle(content?.target ?: group.target, hide,
                                            if (hide) group.mainReason else "", group.count)
                                    },
                                    onReviewed = { pendingAction = PendingAction.Review(group, authorId) },
                                    onBlock = { pendingAction = PendingAction.Block(authorId, content?.authorName.orEmpty(), group.mainReason) })
                            }
                        }
                        1 -> {
                            if (hidden.isEmpty()) item { Empty("No hay contenido oculto.") }
                            items(hidden, key = { it.key }) { content ->
                                HiddenCard(content, onRestore = { pendingAction = PendingAction.Toggle(content.target, false, "", null) })
                            }
                        }
                        else -> {
                            if (blockedUsers.isEmpty()) item { Empty("No hay cuentas bloqueadas.") }
                            items(blockedUsers, key = { it.userId }) { user ->
                                BlockedCard(user, canUnblock = isAdmin, onUnblock = { pendingAction = PendingAction.Unblock(user) })
                            }
                            if (!isAdmin) item {
                                Text("Solo el administrador bloquea y desbloquea cuentas.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ModerationCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun ReportGroupCard(group: ReportGroup, content: ModeratedContent?, canBlock: Boolean, authorBlocked: Boolean,
                            onToggle: (hide: Boolean) -> Unit, onReviewed: () -> Unit, onBlock: () -> Unit) = ModerationCard {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ModerationRules.typeLabel(group.target.type).uppercase(), color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text("${group.count} ${if (group.count == 1) "REPORTE" else "REPORTES"}", color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
    Text(content?.text ?: "Contenido no disponible", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
    content?.let {
        Text("Autor: ${it.authorName}${if (authorBlocked) " · cuenta bloqueada" else ""}",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        if (it.hidden) Text("Ocultado por moderación", color = MaterialTheme.colorScheme.error, fontSize = 11.sp,
            fontWeight = FontWeight.Bold)
    }
    Text("Motivos: " + group.reasons.joinToString(" · ") { (reason, n) -> if (n > 1) "$reason ×$n" else reason },
        color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    group.reports.take(5).forEach { report ->
        Text("${report.reporterName} · ${report.reason} · ${limaDate(report.createdAt)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    }
    if (group.count > 5) Text("y ${group.count - 5} más", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    if (group.pending || content?.pending == true)
        Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (content != null) OutlinedButton(onClick = { onToggle(!content.hidden) }) {
            Text(ModerationRules.actionLabel(content.hidden))
        }
        TextButton(onClick = onReviewed) { Text("Marcar como revisado") }
    }
    if (canBlock) TextButton(onClick = onBlock) { Text("Bloquear al autor", color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun HiddenCard(content: ModeratedContent, onRestore: () -> Unit) = ModerationCard {
    Text(ModerationRules.typeLabel(content.targetType).uppercase(), color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Text(content.text, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
    Text("Autor: ${content.authorName} · Ocultado ${limaDate(content.moderatedAt)}",
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    if (content.pending) Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
    OutlinedButton(onClick = onRestore) { Text("Restaurar") }
}

@Composable
private fun BlockedCard(user: BlockedUser, canUnblock: Boolean, onUnblock: () -> Unit) = ModerationCard {
    Text(user.userName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Text("Motivo: ${user.reason}", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
    Text("Bloqueada ${limaDate(user.blockedAt)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    if (user.pending) Text("Pendiente de sincronizar", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
    if (canUnblock) OutlinedButton(onClick = onUnblock) { Text("Desbloquear") }
}
