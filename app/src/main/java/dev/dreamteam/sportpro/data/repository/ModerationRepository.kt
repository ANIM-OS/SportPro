package dev.dreamteam.sportpro.data.repository

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import dev.dreamteam.sportpro.data.model.BlockedUser
import dev.dreamteam.sportpro.data.model.CommunityRules
import dev.dreamteam.sportpro.data.model.ModeratedContent
import dev.dreamteam.sportpro.data.model.ModerationReport
import dev.dreamteam.sportpro.data.model.ModerationRules
import dev.dreamteam.sportpro.data.model.ModerationTarget
import dev.dreamteam.sportpro.data.model.ReportGroup
import dev.dreamteam.sportpro.data.model.TRYOUT_ACTIVE
import dev.dreamteam.sportpro.data.model.TRYOUT_HIDDEN

/**
 * US-21: reportes, ocultar/restaurar, "Marcar como revisado", bloqueo de usuarios y registro de acciones.
 * Cada acción se guarda en el mismo batch que su entrada en moderationActions (quién, cuándo, motivo y acción).
 * Las escrituras no bloquean sin conexión: [onSaved] se llama al guardarse en el celular ("Pendiente de
 * sincronizar") y [onSynced] cuando el servidor lo confirma; si las reglas lo rechazan, [onError].
 */
class ModerationRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private fun post(postId: String) = firestore.collection("communityPosts").document(postId)
    private fun target(postId: String, commentId: String?): DocumentReference =
        if (commentId == null) post(postId) else post(postId).collection("comments").document(commentId)
    private fun ref(target: ModerationTarget): DocumentReference =
        target.noticeId?.let { firestore.collection("tryoutNotices").document(it) } ?: target(target.postId, target.commentId)
    private val actions get() = firestore.collection("moderationActions")
    private val blocked get() = firestore.collection("blockedUsers")

    private fun log(action: String, target: ModerationTarget, reason: String, uid: String, reportCount: Int? = null) =
        ModerationRules.actionFields(action, target.type, target.path, reason, uid, target.authorId.ifBlank { null }, reportCount) +
            ("createdAt" to FieldValue.serverTimestamp())

    /** Reporta una publicación ([commentId] null) o un comentario; un documento por usuario (ID = uid). */
    fun report(postId: String, commentId: String?, reason: String, onSaved: () -> Unit,
               onSynced: () -> Unit, onError: (String) -> Unit) {
        withProfileName(onError) { uid, name ->
            val data = ModerationRules.reportFields(postId, commentId, uid, name, reason) + ("createdAt" to FieldValue.serverTimestamp())
            target(postId, commentId).collection("reports").document(uid).set(data)
                .addOnSuccessListener { onSynced() }
                .addOnFailureListener { onError("No se pudo enviar el reporte (puede que ya lo hayas reportado).") }
            onSaved()
        }
    }

    /** US-21: reporta un aviso de prueba ajeno y vigente; un documento por usuario (ID = uid). */
    fun reportTryout(noticeId: String, reason: String, onSaved: () -> Unit, onSynced: () -> Unit, onError: (String) -> Unit) {
        withProfileName(onError) { uid, name ->
            val data = ModerationRules.tryoutReportFields(noticeId, uid, name, reason) + ("createdAt" to FieldValue.serverTimestamp())
            firestore.collection("tryoutNotices").document(noticeId).collection("reports").document(uid).set(data)
                .addOnSuccessListener { onSynced() }
                .addOnFailureListener { onError("No se pudo enviar el reporte (puede que ya lo hayas reportado).") }
            onSaved()
        }
    }

    private fun withProfileName(onError: (String) -> Unit, block: (uid: String, name: String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onError("Inicia sesión para reportar"); return }
        firestore.collection("users").document(uid).get()
            .addOnSuccessListener { profile ->
                block(uid, CommunityRules.authorName(profile.getString("firstName"), profile.getString("lastName")))
            }
            .addOnFailureListener { onError("Conéctate una vez para cargar tu perfil y poder reportar.") }
    }

    /**
     * Ocultar ([hidden] = true) o restaurar con quién y cuándo, y su entrada en el registro (mismo batch).
     * Publicaciones y comentarios: moderated; avisos: status ACTIVE ↔ HIDDEN. Solo moderador o admin (reglas).
     */
    fun setHidden(target: ModerationTarget, hidden: Boolean, reason: String, onSaved: () -> Unit,
                  onSynced: () -> Unit, onError: (String) -> Unit, reportCount: Int? = null) {
        val uid = auth.currentUser?.uid ?: run { onError("Inicia sesión para moderar"); return }
        ModerationRules.validateActionReason(reason)?.let { onError(it); return }
        val change: Map<String, Any> = (if (target.noticeId != null) mapOf("status" to if (hidden) TRYOUT_HIDDEN else TRYOUT_ACTIVE)
            else mapOf("moderated" to hidden)) + mapOf("moderatedBy" to uid, "moderatedAt" to FieldValue.serverTimestamp())
        firestore.batch()
            .update(ref(target), change)
            .set(actions.document(), log(if (hidden) ModerationRules.HIDE else ModerationRules.RESTORE, target, reason, uid, reportCount))
            .commit()
            .addOnSuccessListener { onSynced() }
            .addOnFailureListener {
                onError(if (hidden) "No se pudo ocultar: no tienes permisos de moderación o ya estaba oculto."
                else "No se pudo restaurar: no tienes permisos de moderación o ya estaba visible.")
            }
        onSaved()
    }

    /** "Marcar como revisado" todos los reportes pendientes de un contenido (PENDING → REVIEWED) + registro. */
    fun markReviewed(group: ReportGroup, authorId: String, reason: String, onSaved: () -> Unit, onSynced: () -> Unit,
                     onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onError("Inicia sesión para moderar"); return }
        ModerationRules.validateActionReason(reason)?.let { onError(it); return }
        val batch = firestore.batch()
        group.reports.forEach { report ->
            batch.update(firestore.document(report.path), mapOf(
                "status" to ModerationRules.REVIEWED,
                "reviewedBy" to uid,
                "reviewedAt" to FieldValue.serverTimestamp()
            ))
        }
        batch.set(actions.document(), log(ModerationRules.REVIEW, group.target.copy(authorId = authorId), reason, uid, group.count))
        batch.commit()
            .addOnSuccessListener { onSynced() }
            .addOnFailureListener { onError("No se pudo marcar como revisado.") }
        onSaved()
    }

    /** US-21: el admin bloquea a un usuario (blockedUsers/{uid}) y queda en el registro. */
    fun block(userId: String, userName: String, reason: String, onSaved: () -> Unit, onSynced: () -> Unit, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onError("Inicia sesión para moderar"); return }
        ModerationRules.validateActionReason(reason)?.let { onError(it); return }
        val user = ModerationTarget(authorId = userId)
        firestore.batch()
            .set(blocked.document(userId), mapOf(
                "userId" to userId, "userName" to userName.take(80), "reason" to reason.trim(),
                "blockedBy" to uid, "blockedAt" to FieldValue.serverTimestamp()
            ))
            .set(actions.document(), ModerationRules.actionFields(ModerationRules.BLOCK, ModerationRules.USER,
                "blockedUsers/$userId", reason, uid, user.authorId) + ("createdAt" to FieldValue.serverTimestamp()))
            .commit()
            .addOnSuccessListener { onSynced() }
            .addOnFailureListener { onError("No se pudo bloquear: solo el administrador bloquea, y no a sí mismo.") }
        onSaved()
    }

    /** US-21: el admin desbloquea (borra blockedUsers/{uid}) y queda en el registro. */
    fun unblock(userId: String, reason: String, onSaved: () -> Unit, onSynced: () -> Unit, onError: (String) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onError("Inicia sesión para moderar"); return }
        ModerationRules.validateActionReason(reason)?.let { onError(it); return }
        firestore.batch()
            .delete(blocked.document(userId))
            .set(actions.document(), ModerationRules.actionFields(ModerationRules.UNBLOCK, ModerationRules.USER,
                "blockedUsers/$userId", reason, uid, userId) + ("createdAt" to FieldValue.serverTimestamp()))
            .commit()
            .addOnSuccessListener { onSynced() }
            .addOnFailureListener { onError("No se pudo desbloquear: solo el administrador desbloquea.") }
        onSaved()
    }

    /** US-21: si la cuenta actual está bloqueada (en vivo). Sin sesión o sin permiso: false. */
    fun observeSelfBlocked(onChange: (Boolean) -> Unit): ListenerRegistration {
        val uid = auth.currentUser?.uid ?: run { onChange(false); return ListenerRegistration { } }
        return blocked.document(uid).addSnapshotListener { snap, error ->
            onChange(error == null && snap != null && snap.exists())
        }
    }

    /** US-21: cuentas bloqueadas (moderador o admin). */
    fun observeBlocked(onUpdate: (List<BlockedUser>) -> Unit, onError: (String) -> Unit): ListenerRegistration =
        blocked.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            if (error != null) { logQueryError("blockedUsers", error); onError("No se pudieron cargar las cuentas bloqueadas") }
            else onUpdate(snap?.documents.orEmpty().map { d ->
                BlockedUser(
                    userId = d.getString("userId") ?: d.id,
                    userName = d.getString("userName")?.takeIf { it.isNotBlank() } ?: CommunityRules.DEFAULT_AUTHOR,
                    reason = d.getString("reason").orEmpty(),
                    blockedBy = d.getString("blockedBy").orEmpty(),
                    blockedAt = d.getTimestamp("blockedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                    pending = d.metadata.hasPendingWrites()
                )
            }.sortedByDescending { it.blockedAt?.toDate()?.time ?: Long.MAX_VALUE })
        }

    /** US-21: solo el admin (admins/{uid}) bloquea y desbloquea. */
    fun checkAdmin(onResult: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: run { onResult(false); return }
        firestore.collection("admins").document(uid).get()
            .addOnSuccessListener { onResult(it.exists()) }
            .addOnFailureListener { onResult(false) }
    }

    private fun toReport(doc: DocumentSnapshot) = ModerationReport(
        path = doc.reference.path,
        targetType = doc.getString("targetType") ?: ModerationRules.COMMENT,
        postId = doc.getString("postId").orEmpty(),
        commentId = doc.getString("commentId"),
        reporterId = doc.getString("reporterId").orEmpty(),
        reporterName = doc.getString("reporterName")?.takeIf { it.isNotBlank() } ?: CommunityRules.DEFAULT_AUTHOR,
        reason = doc.getString("reason").orEmpty(),
        status = doc.getString("status") ?: ModerationRules.PENDING,
        createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        pending = doc.metadata.hasPendingWrites(),
        noticeId = doc.getString("noticeId")
    )

    /** Reportes pendientes de publicaciones, comentarios y avisos, agrupados por contenido (solo moderador o admin). */
    fun observePendingReports(onUpdate: (List<ReportGroup>) -> Unit, onError: (String) -> Unit): ListenerRegistration =
        firestore.collectionGroup("reports").whereEqualTo("status", ModerationRules.PENDING)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) { logQueryError("reports", error); onError("No se pudieron cargar los reportes") }
                else onUpdate(ModerationRules.groupPending(snap?.documents.orEmpty().map(::toReport)))
            }

    private fun toContent(doc: DocumentSnapshot): ModeratedContent {
        val parent = doc.reference.parent.id
        val authorName = doc.getString("authorName")?.takeIf { it.isNotBlank() } ?: CommunityRules.DEFAULT_AUTHOR
        val moderatedAt = doc.getTimestamp("moderatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val authorId = doc.getString("authorId").orEmpty()
        if (parent == "tryoutNotices") return ModeratedContent(
            postId = "", commentId = null, authorName = authorName,
            text = listOf(doc.getString("title").orEmpty(), doc.getString("description").orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
            hidden = doc.getString("status") == TRYOUT_HIDDEN, moderatedAt = moderatedAt,
            pending = doc.metadata.hasPendingWrites(), noticeId = doc.id, authorId = authorId
        )
        val isComment = parent == "comments"
        return ModeratedContent(
            postId = if (isComment) doc.reference.parent.parent?.id.orEmpty() else doc.id,
            commentId = if (isComment) doc.id else null,
            authorName = authorName,
            text = (if (isComment) doc.getString("text") else doc.getString("content")).orEmpty(),
            hidden = doc.getBoolean("moderated") == true,
            moderatedAt = moderatedAt,
            pending = doc.metadata.hasPendingWrites(),
            authorId = authorId
        )
    }

    /** Contenido de un reporte, en vivo (para mostrar su texto, autor y si está oculto). null si no existe. */
    fun observeContent(target: ModerationTarget, onUpdate: (ModeratedContent?) -> Unit): ListenerRegistration =
        ref(target).addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
            onUpdate(if (error == null && snap != null && snap.exists()) toContent(snap) else null)
        }

    /** Deja en logcat la causa real (p. ej. FAILED_PRECONDITION con el enlace para crear el índice). */
    private fun logQueryError(query: String, error: Exception) = Log.w("SportProModeration", "Consulta $query: ${error.message}", error)

    /** Publicaciones, comentarios y avisos ocultos (sección "Ocultos"), para poder restaurarlos. */
    fun observeHidden(onUpdate: (List<ModeratedContent>) -> Unit, onError: (String) -> Unit): ListenerRegistration {
        val byQuery = mutableMapOf<String, List<ModeratedContent>>()
        fun emit() = onUpdate(ModerationRules.hiddenNewestFirst(byQuery.values.flatten()))
        fun listen(name: String, query: com.google.firebase.firestore.Query, message: String) =
            query.addSnapshotListener(MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) { logQueryError(name, error); onError(message) }
                else { byQuery[name] = snap?.documents.orEmpty().map(::toContent); emit() }
            }
        val posts = listen("posts", firestore.collection("communityPosts").whereEqualTo("moderated", true),
            "No se pudieron cargar las publicaciones ocultas")
        val comments = listen("comments", firestore.collectionGroup("comments").whereEqualTo("moderated", true),
            "No se pudieron cargar los comentarios ocultos")
        val tryouts = listen("tryouts", firestore.collection("tryoutNotices").whereEqualTo("status", TRYOUT_HIDDEN),
            "No se pudieron cargar los avisos ocultos")
        return ListenerRegistration { posts.remove(); comments.remove(); tryouts.remove() }
    }
}
