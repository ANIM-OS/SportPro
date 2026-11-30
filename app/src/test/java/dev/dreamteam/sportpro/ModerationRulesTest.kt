package dev.dreamteam.sportpro

import com.google.firebase.Timestamp
import dev.dreamteam.sportpro.data.model.CommunityPost
import dev.dreamteam.sportpro.data.model.ModeratedContent
import dev.dreamteam.sportpro.data.model.ModerationReport
import dev.dreamteam.sportpro.data.model.ModerationRules
import dev.dreamteam.sportpro.data.model.ModerationTarget
import dev.dreamteam.sportpro.data.model.TRYOUT_ACTIVE
import dev.dreamteam.sportpro.data.model.TRYOUT_HIDDEN
import dev.dreamteam.sportpro.data.model.TryoutNotice
import dev.dreamteam.sportpro.domain.tryouts.TryoutState
import dev.dreamteam.sportpro.domain.tryouts.state
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** US-21: campos del reporte y del registro, agrupación de pendientes, ocultos, avisos y bloqueo. */
class ModerationRulesTest {
    private fun r(path: String, at: Long?, status: String = ModerationRules.PENDING) = ModerationReport(
        path, ModerationRules.POST, "p", null, "u", "Ana", "Spam", status, at?.let { Timestamp(it, 0) })

    private fun h(post: String, comment: String?, at: Long?, hidden: Boolean = true) =
        ModeratedContent(post, comment, "Autor", "texto", hidden, at?.let { Timestamp(it, 0) })

    private fun post(author: String = "otra", active: Boolean = true, moderated: Boolean = false, pending: Boolean = false) =
        CommunityPost(id = "p", authorId = author, active = active, moderated = moderated, pending = pending)

    @Test
    fun reportFields_post_withoutCommentId() {
        val f = ModerationRules.reportFields("p1", null, "u1", "Ana Díaz", "  Spam ")
        assertEquals(mapOf("targetType" to "POST", "postId" to "p1", "reporterId" to "u1",
            "reporterName" to "Ana Díaz", "reason" to "Spam", "status" to "PENDING"), f)
    }

    @Test
    fun reportFields_comment_withCommentId() {
        val f = ModerationRules.reportFields("p1", "c1", "u1", "Usuario SportPro", "Acoso o insulto")
        assertEquals("COMMENT", f["targetType"])
        assertEquals("c1", f["commentId"])
        assertEquals("PENDING", f["status"])
        assertFalse(f.containsKey("createdAt"))
    }

    @Test
    fun pending_newestFirst_withoutReviewedNorDuplicates() {
        val list = ModerationRules.pendingNewestFirst(listOf(
            r("a", 10), r("b", 30), r("c", 20, ModerationRules.REVIEWED), r("d", null), r("b", 30)))
        assertEquals(listOf("d", "b", "a"), list.map { it.path })
    }

    @Test
    fun hidden_newestFirst_onlyHidden() {
        val list = ModerationRules.hiddenNewestFirst(listOf(
            h("p1", null, 5), h("p1", "c1", 9), h("p2", null, 7, hidden = false), h("p1", "c1", 9)))
        assertEquals(listOf("comment:p1/c1", "post:p1"), list.map { it.key })
        assertEquals("COMMENT", list.first().targetType)
    }

    @Test
    fun canReportPost_onlyOthersVisibleAndSynced() {
        assertTrue(ModerationRules.canReportPost(post(), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportPost(post(author = "yo"), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportPost(post(), "yo", canEngage = false))
        assertFalse(ModerationRules.canReportPost(post(moderated = true), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportPost(post(active = false), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportPost(post(pending = true), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportPost(post(), "", canEngage = true))
    }

    @Test
    fun labels() {
        assertEquals("Publicación", ModerationRules.typeLabel("POST"))
        assertEquals("Comentario", ModerationRules.typeLabel("COMMENT"))
        assertEquals("Ocultar", ModerationRules.actionLabel(hidden = false))
        assertEquals("Restaurar", ModerationRules.actionLabel(hidden = true))
    }

    private fun rep(path: String, post: String, comment: String?, notice: String?, at: Long, reason: String = "Spam") =
        ModerationReport(path, "X", post, comment, "u", "Ana", reason, ModerationRules.PENDING, Timestamp(at, 0), noticeId = notice)

    @Test
    fun groupPending_byContent_mostReportedFirst() {
        val groups = ModerationRules.groupPending(listOf(
            rep("a1", "p1", null, null, 10),
            rep("b1", "p1", "c1", null, 50, "Acoso"),
            rep("t1", "", null, "n1", 20, "Falso"),
            rep("t2", "", null, "n1", 30, "Falso"),
            rep("t3", "", null, "n1", 40, "Spam"),
            rep("a2", "p1", null, null, 60),
            rep("x", "p9", null, null, 70).copy(status = ModerationRules.REVIEWED)))
        assertEquals(listOf("tryout:n1", "post:p1", "comment:p1/c1"), groups.map { it.key })
        assertEquals(listOf(3, 2, 1), groups.map { it.count })
        assertEquals(listOf("t3", "t2", "t1"), groups.first().reports.map { it.path })
        assertEquals("Falso", groups.first().mainReason)
        assertEquals(listOf("Falso" to 2, "Spam" to 1), groups.first().reasons)
        assertEquals(ModerationRules.TRYOUT, groups.first().target.type)
    }

    @Test
    fun groupPending_tieBrokenByNewestReport() {
        val groups = ModerationRules.groupPending(listOf(rep("a", "p1", null, null, 10), rep("b", "p2", null, null, 90)))
        assertEquals(listOf("post:p2", "post:p1"), groups.map { it.key })
    }

    @Test
    fun target_typeKeyAndPath() {
        assertEquals("tryoutNotices/n1", ModerationTarget(noticeId = "n1").path)
        assertEquals("communityPosts/p1/comments/c1", ModerationTarget("p1", "c1").path)
        assertEquals("communityPosts/p1", ModerationTarget("p1").path)
        assertEquals("tryout:n1", ModerationRules.contentKey("", null, "n1"))
        assertEquals("Aviso de prueba", ModerationRules.typeLabel(ModerationRules.TRYOUT))
    }

    @Test
    fun tryoutReportFields_matchRules() {
        assertEquals(mapOf("targetType" to "TRYOUT", "noticeId" to "n1", "reporterId" to "u1", "reporterName" to "Ana",
            "reason" to "Falso", "status" to "PENDING"), ModerationRules.tryoutReportFields("n1", "u1", "Ana", " Falso "))
    }

    @Test
    fun actionFields_whoWhatWhyAndCount() {
        val f = ModerationRules.actionFields(ModerationRules.HIDE, "POST", "communityPosts/p1", " Spam ", "mod", "autor", 3)
        assertEquals(mapOf("action" to "HIDE", "targetType" to "POST", "targetPath" to "communityPosts/p1", "targetUserId" to "autor",
            "reason" to "Spam", "reportCount" to 3L, "actorId" to "mod"), f)
        val g = ModerationRules.actionFields(ModerationRules.RESTORE, "COMMENT", "x", "ok", "mod")
        assertFalse(g.containsKey("targetUserId") || g.containsKey("reportCount") || g.containsKey("createdAt"))
    }

    @Test
    fun actionReason_isRequiredAndLimited() {
        assertTrue(ModerationRules.validateActionReason("  ") != null)
        assertTrue(ModerationRules.validateActionReason("x".repeat(501)) != null)
        assertEquals(null, ModerationRules.validateActionReason("Spam reiterado"))
    }

    @Test
    fun canReportTryout_onlyOthersActiveAndSynced() {
        val n = TryoutNotice(id = "n", authorId = "otra", status = TRYOUT_ACTIVE)
        assertTrue(ModerationRules.canReportTryout(n, "yo", canEngage = true))
        assertFalse(ModerationRules.canReportTryout(n.copy(authorId = "yo"), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportTryout(n, "yo", canEngage = false))
        assertFalse(ModerationRules.canReportTryout(n.copy(status = TRYOUT_HIDDEN), "yo", canEngage = true))
        assertFalse(ModerationRules.canReportTryout(n.copy(pending = true), "yo", canEngage = true))
    }

    @Test
    fun hiddenTryout_isOcultoState() {
        assertEquals(TryoutState.OCULTO, TryoutNotice(status = TRYOUT_HIDDEN).state(0))
    }

    @Test
    fun canBlock_onlyAdminOthersNotYetBlocked() {
        assertTrue(ModerationRules.canBlock("autor", "admin", isAdmin = true, blockedIds = emptySet()))
        assertFalse(ModerationRules.canBlock("autor", "mod", isAdmin = false, blockedIds = emptySet()))
        assertFalse(ModerationRules.canBlock("admin", "admin", isAdmin = true, blockedIds = emptySet()))
        assertFalse(ModerationRules.canBlock("autor", "admin", isAdmin = true, blockedIds = setOf("autor")))
        assertFalse(ModerationRules.canBlock("", "admin", isAdmin = true, blockedIds = emptySet()))
    }
}
