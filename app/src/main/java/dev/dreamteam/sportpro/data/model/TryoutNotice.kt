package dev.dreamteam.sportpro.data.model

const val TRYOUT_ACTIVE = "ACTIVE"
const val TRYOUT_CANCELLED = "CANCELLED"
/** US-21: oculto por moderación (no se borra); solo lo ven su autor, el admin y los moderadores. */
const val TRYOUT_HIDDEN = "HIDDEN"

/** US-20: tryout or open call notice. Dates are epoch millis; null means the field was left empty. */
data class TryoutNotice(
    val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val title: String = "",
    val description: String = "",
    val category: String? = null,
    val position: String? = null,
    val tryoutDateMillis: Long? = null,
    val location: String? = null,
    val deadlineMillis: Long? = null,
    val status: String = TRYOUT_ACTIVE,
    val createdAtMillis: Long? = null,
    /** US-20: quién lo canceló (el autor, el admin o un moderador). */
    val cancelledBy: String? = null,
    /** Creado o cancelado en este celular y aún no confirmado por el servidor. */
    val pending: Boolean = false
)
