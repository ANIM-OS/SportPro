package dev.dreamteam.sportpro.data.model

import com.google.firebase.Timestamp

/**
 * US-21: qué se modera: una publicación, un comentario (postId + commentId) o un aviso de prueba (noticeId).
 * [authorId] es el autor del contenido (para el registro y para bloquearlo); vacío si aún no se conoce.
 */
data class ModerationTarget(
    val postId: String = "",
    val commentId: String? = null,
    val noticeId: String? = null,
    val authorId: String = ""
) {
    val type: String get() = when {
        noticeId != null -> ModerationRules.TRYOUT
        commentId != null -> ModerationRules.COMMENT
        else -> ModerationRules.POST
    }
    val key: String get() = ModerationRules.contentKey(postId, commentId, noticeId)
    val path: String get() = when {
        noticeId != null -> "tryoutNotices/$noticeId"
        commentId != null -> "communityPosts/$postId/comments/$commentId"
        else -> "communityPosts/$postId"
    }
}

/**
 * US-21: reporte de una publicación (communityPosts/{post}/reports/{uid}), de un comentario
 * (communityPosts/{post}/comments/{comentario}/reports/{uid}) o de un aviso (tryoutNotices/{aviso}/reports/{uid}).
 * [path] es la ruta completa del documento.
 */
data class ModerationReport(
    val path: String,
    val targetType: String,
    val postId: String,
    val commentId: String?,
    val reporterId: String,
    val reporterName: String,
    val reason: String,
    val status: String,
    val createdAt: Timestamp?,
    /** Escrito en este celular y aún no confirmado por el servidor. */
    val pending: Boolean = false,
    val noticeId: String? = null
) {
    val target: ModerationTarget get() = ModerationTarget(postId, commentId, noticeId)
    val key: String get() = target.key
}

/** US-21: publicación, comentario o aviso visto desde la pantalla de Moderación. */
data class ModeratedContent(
    val postId: String,
    val commentId: String?,
    val authorName: String,
    val text: String,
    val hidden: Boolean,
    val moderatedAt: Timestamp?,
    val pending: Boolean = false,
    val noticeId: String? = null,
    val authorId: String = ""
) {
    val target: ModerationTarget get() = ModerationTarget(postId, commentId, noticeId, authorId)
    val targetType: String get() = target.type
    val key: String get() = target.key
}

/** US-21: reportes pendientes de un mismo contenido (la pantalla los agrupa y ordena por cantidad). */
data class ReportGroup(val key: String, val reports: List<ModerationReport>) {
    val count: Int get() = reports.size
    val first: ModerationReport get() = reports.first()
    val target: ModerationTarget get() = first.target
    val latestMillis: Long get() = reports.maxOf { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
    val pending: Boolean get() = reports.any { it.pending }

    /** Motivos con su cantidad, el más repetido primero ("Spam ×2 · Acoso ×1"). */
    val reasons: List<Pair<String, Int>> get() =
        reports.groupingBy { it.reason }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

    val mainReason: String get() = reasons.first().first
}

/** US-21: cuenta bloqueada por el admin (blockedUsers/{uid}). */
data class BlockedUser(
    val userId: String,
    val userName: String,
    val reason: String,
    val blockedBy: String,
    val blockedAt: Timestamp?,
    val pending: Boolean = false
)

/** US-21: reglas puras de moderación (mismo criterio que firestore.rules). */
object ModerationRules {
    const val POST = "POST"
    const val COMMENT = "COMMENT"
    const val TRYOUT = "TRYOUT"
    const val USER = "USER"
    const val PENDING = "PENDING"
    const val REVIEWED = "REVIEWED"

    // Acciones del registro moderationActions.
    const val HIDE = "HIDE"
    const val RESTORE = "RESTORE"
    const val REVIEW = "REVIEW"
    const val BLOCK = "BLOCK"
    const val UNBLOCK = "UNBLOCK"

    const val MAX_REASON = 500
    const val BLOCKED_MESSAGE = "Tu cuenta está bloqueada para publicar y comentar"

    fun contentKey(postId: String, commentId: String?, noticeId: String? = null): String = when {
        noticeId != null -> "tryout:$noticeId"
        commentId == null -> "post:$postId"
        else -> "comment:$postId/$commentId"
    }

    fun typeLabel(targetType: String): String = when (targetType) {
        COMMENT -> "Comentario"
        TRYOUT -> "Aviso de prueba"
        else -> "Publicación"
    }

    /** Pendientes, los más nuevos primero (los aún sin hora del servidor arriba). */
    fun pendingNewestFirst(reports: List<ModerationReport>): List<ModerationReport> =
        reports.filter { it.status == PENDING }.distinctBy { it.path }
            .sortedByDescending { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }

    /**
     * US-21: pendientes agrupados por contenido; el más reportado primero y, a igual cantidad, el que tiene
     * el reporte más reciente. Dentro de cada grupo, los reportes más nuevos primero.
     */
    fun groupPending(reports: List<ModerationReport>): List<ReportGroup> =
        pendingNewestFirst(reports).groupBy { it.key }.map { (key, list) -> ReportGroup(key, list) }
            .sortedWith(compareByDescending<ReportGroup> { it.count }.thenByDescending { it.latestMillis })

    /** Ocultos, los ocultados más recientemente primero. */
    fun hiddenNewestFirst(items: List<ModeratedContent>): List<ModeratedContent> =
        items.filter { it.hidden }.distinctBy { it.key }
            .sortedByDescending { it.moderatedAt?.toDate()?.time ?: Long.MAX_VALUE }

    /**
     * Campos del reporte (sin createdAt, que pone el servidor). Las reglas exigen exactamente estos:
     * commentId solo en los de comentario y reporterName igual al nombre del perfil.
     */
    fun reportFields(postId: String, commentId: String?, reporterId: String, reporterName: String,
                     reason: String): Map<String, Any> = buildMap {
        put("targetType", if (commentId == null) POST else COMMENT)
        put("postId", postId)
        if (commentId != null) put("commentId", commentId)
        put("reporterId", reporterId)
        put("reporterName", reporterName)
        put("reason", reason.trim())
        put("status", PENDING)
    }

    /** Campos del reporte de un aviso de prueba (sin createdAt). */
    fun tryoutReportFields(noticeId: String, reporterId: String, reporterName: String, reason: String): Map<String, Any> = mapOf(
        "targetType" to TRYOUT, "noticeId" to noticeId, "reporterId" to reporterId,
        "reporterName" to reporterName, "reason" to reason.trim(), "status" to PENDING
    )

    /** Motivo de una acción de moderación: obligatorio y de hasta 500 caracteres. null si es válido. */
    fun validateActionReason(reason: String): String? = when {
        reason.isBlank() -> "Escribe el motivo de la acción."
        reason.trim().length > MAX_REASON -> "El motivo admite hasta $MAX_REASON caracteres."
        else -> null
    }

    /**
     * US-21: entrada del registro inmutable moderationActions (sin createdAt, que pone el servidor): quién
     * (actorId), la acción, sobre qué (tipo y ruta), el autor afectado, el motivo y, al revisar, cuántos reportes.
     */
    fun actionFields(action: String, targetType: String, targetPath: String, reason: String, actorId: String,
                     targetUserId: String? = null, reportCount: Int? = null): Map<String, Any> = buildMap {
        put("action", action)
        put("targetType", targetType)
        put("targetPath", targetPath)
        if (!targetUserId.isNullOrBlank()) put("targetUserId", targetUserId)
        put("reason", reason.trim())
        if (reportCount != null && reportCount > 0) put("reportCount", reportCount.toLong())
        put("actorId", actorId)
    }

    /** REPORTAR una publicación: rol habilitado, ajena, activa, no ocultada y ya sincronizada. */
    fun canReportPost(post: CommunityPost, viewerId: String, canEngage: Boolean): Boolean =
        canEngage && viewerId.isNotBlank() && post.authorId != viewerId && post.active && !post.moderated && !post.pending

    /** REPORTAR un aviso: rol habilitado, ajeno, vigente (ACTIVE) y ya sincronizado. */
    fun canReportTryout(notice: TryoutNotice, viewerId: String, canEngage: Boolean): Boolean =
        canEngage && viewerId.isNotBlank() && notice.authorId != viewerId && notice.status == TRYOUT_ACTIVE && !notice.pending

    /** El admin puede bloquear al autor si se conoce, no es él mismo y aún no está bloqueado. */
    fun canBlock(authorId: String, viewerId: String, isAdmin: Boolean, blockedIds: Set<String>): Boolean =
        isAdmin && authorId.isNotBlank() && authorId != viewerId && authorId !in blockedIds

    /** Texto del botón según el estado actual del contenido. */
    fun actionLabel(hidden: Boolean): String = if (hidden) "Restaurar" else "Ocultar"
}
