package dev.watchtracker.ui.screens

import dev.watchtracker.ChatMessage
import dev.watchtracker.data.ReplyFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.watchtracker.data.ReplyFiles
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ReplyCorrectionTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun feedbackContainsOnlyTheSelectedLabelsAndNote() {
        val input = CorrectionInput(linkedSetOf(ReplyProblem.TONE, ReplyProblem.DATA), "  Use plain language.  ")
        assertEquals("Tone · Wrong data\n\nUse plain language.", input.feedbackBody())
        assertEquals("Note only", CorrectionInput(detail = "Note only").feedbackBody())
        assertEquals("Tone", CorrectionInput(setOf(ReplyProblem.TONE)).feedbackBody())
        assertEquals("", CorrectionInput(detail = "   ").feedbackBody())
    }

    @Test fun privateFeedbackCanBeRemovedAndStaysInItsAccount() {
        val body = CorrectionInput(setOf(ReplyProblem.TONE), "Keep it short.").feedbackBody()
        val files = ReplyFiles(dir.root, "owner")
        val saved = files.save(body, "Reply feedback")
        assertEquals(body, ReplyFiles(dir.root, "owner").list().single().text)
        assertEquals(0, ReplyFiles(dir.root, "another").list().size)
        files.delete(saved.id)
        assertEquals(0, files.list().size)
    }

    @Test fun previewWriterNeverFallsBackToAccountFiles() = runBlocking {
        val files = ReplyFiles(dir.root, "owner")
        val preview = mutableListOf<ReplyFile>()
        replyWriter(true, preview, files)("Sample feedback", "Tone")
        assertEquals("Sample feedback", preview.single().text)
        assertTrue(runCatching { replyWriter(true, null, files)("Private note", "Wrong data") }.isFailure)
        assertTrue(dir.root.listFiles()!!.isEmpty())
        replyWriter(false, preview, files)("Local feedback", "Wrong data")
        assertEquals("Local feedback", files.list().single().text)
        assertEquals(1, preview.size)
    }

    @Test fun retainedFeedbackBelongsOnlyToTheOriginalReplyAndAccount() {
        val session = CoachFileSession()
        val first = session.draft("owner", "a")
        val message = ChatMessage(false, "Same response")
        first.feedback = FeedbackDraft(message)
        val input = CorrectionInput(setOf(ReplyProblem.TONE), "More concise")
        first.feedback!!.input = input
        val restored = session.draft("owner", "a").feedback!!
        assertTrue(restored.belongsTo(message))
        assertFalse(restored.belongsTo(message.copy()))
        assertEquals(input, restored.input)
        assertNull(session.draft("owner", "b").feedback)
        assertNull(session.draft("another", "a").feedback)
        assertNull(first.feedback)
        assertNull(session.draft("owner", "a").feedback)
    }

    @Test fun compactChatRestoresOnlyForTheSameOwnerAndReadyThread() {
        val session = CoachFileSession()
        session.compactIndex("owner", "a", true).value = 2
        assertEquals(2, session.compactIndex("owner", "a", true).value)
        assertNull(session.compactIndex("owner", "b", true).value)
        session.compactIndex("owner", "b", true).value = 1
        assertNull(session.compactIndex("other", "b", true).value)
        session.compactIndex("other", "b", true).value = 1
        assertNull(session.compactIndex("other", "b", false).value)
        session.compactIndex("other", "b", true).value = 1
        session.draft("other", "b").feedback = FeedbackDraft(ChatMessage(false, "Same response"))
        session.bind("other", consent = false)
        assertNull(session.compactIndex("other", "b", true).value)
        assertNull(session.draft("other", "b").feedback)
    }

    @Test fun noReasonOrCommentPreservesDraft() {
        assertEquals("existing", correctionDraft("existing", emptySet(), " "))
    }

    @Test fun keepsDraftAndSelectedOrderWithoutQuotingPriorHealthInformation() {
        val reasons = linkedSetOf(ReplyProblem.MISSED, ReplyProblem.LENGTH)
        assertEquals("existing\n\n${ReplyProblem.MISSED.request} ${ReplyProblem.LENGTH.request} Yesterday only.",
            correctionDraft("existing", reasons, " Yesterday only. "))
        assertEquals("Yesterday only.", correctionDraft("", emptySet(), "Yesterday only."))
    }
}
