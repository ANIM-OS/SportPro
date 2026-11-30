package dev.dreamteam.sportpro.ui.community

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import dev.dreamteam.sportpro.data.model.CommunityRules
import dev.dreamteam.sportpro.data.model.ModerationRules
import dev.dreamteam.sportpro.data.repository.ModerationRepository

/**
 * US-21: cada acción de moderación (ocultar, restaurar, marcar revisado, bloquear, desbloquear) pide el
 * motivo, que se guarda en moderationActions. [initial] precarga, p. ej., el motivo más reportado.
 */
@Composable
fun ModerationReasonDialog(
    title: String,
    confirmLabel: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by remember { mutableStateOf(initial.take(ModerationRules.MAX_REASON)) }
    val error = ModerationRules.validateActionReason(reason)
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text("El motivo queda en el registro de moderación junto con quién y cuándo.")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = reason, onValueChange = { reason = it.take(ModerationRules.MAX_REASON) },
                    label = { Text("Motivo") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("${reason.length}/${ModerationRules.MAX_REASON}") })
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason.trim()) }, enabled = error == null) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCELAR") } })
}

/** US-21: si la cuenta actual está bloqueada por el admin (blockedUsers/{uid}), en vivo. */
@Composable
fun rememberAccountBlocked(): Boolean {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    var blocked by remember(uid) { mutableStateOf(false) }
    DisposableEffect(uid) {
        val registration = ModerationRepository().observeSelfBlocked { blocked = it }
        onDispose { registration.remove() }
    }
    return blocked
}

/** US-21: aviso para la cuenta bloqueada. */
@Composable
fun BlockedAccountNotice(modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer) {
        Text(ModerationRules.BLOCKED_MESSAGE, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer,
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** US-21: si la cuenta actual es admin y qué cuentas están bloqueadas (una sola escucha por pantalla, solo admin). */
class AdminBlockState(val isAdmin: Boolean, val blockedIds: Set<String>)

@Composable
fun rememberAdminBlockState(): AdminBlockState {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    val repo = remember { ModerationRepository() }
    var isAdmin by remember(uid) { mutableStateOf(false) }
    var blockedIds by remember(uid) { mutableStateOf(emptySet<String>()) }
    DisposableEffect(uid) {
        repo.checkAdmin { isAdmin = it }
        onDispose { }
    }
    DisposableEffect(isAdmin) {
        if (!isAdmin) onDispose { } else {
            val r = repo.observeBlocked(onUpdate = { list -> blockedIds = list.map { it.userId }.toSet() }, onError = { })
            onDispose { r.remove() }
        }
    }
    return AdminBlockState(isAdmin, blockedIds)
}

/**
 * US-21: "Bloquear al autor" (solo admin, nunca a sí mismo ni a quien ya está bloqueado) en la vista de una
 * publicación o un comentario. Pide el motivo y queda en blockedUsers + moderationActions.
 */
@Composable
fun BlockAuthorButton(state: AdminBlockState, authorId: String, authorName: String, initialReason: String = "",
                      onResult: (notice: String?, error: String?) -> Unit) {
    val viewerId = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    if (!ModerationRules.canBlock(authorId, viewerId, state.isAdmin, state.blockedIds)) return
    val repo = remember { ModerationRepository() }
    var asking by remember { mutableStateOf(false) }
    val name = authorName.ifBlank { CommunityRules.DEFAULT_AUTHOR }
    TextButton(onClick = { asking = true }) { Text("Bloquear al autor", color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
    if (asking) ModerationReasonDialog(title = "Bloquear a $name", confirmLabel = "BLOQUEAR", initial = initialReason,
        onDismiss = { asking = false },
        onConfirm = { reason ->
            asking = false
            repo.block(authorId, name, reason,
                onSaved = { onResult("Cuenta bloqueada · Pendiente de sincronizar", null) },
                onSynced = { onResult("Cuenta bloqueada", null) },
                onError = { onResult(null, it) })
        })
}
