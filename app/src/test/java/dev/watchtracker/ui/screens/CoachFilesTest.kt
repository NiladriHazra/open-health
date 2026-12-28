package dev.watchtracker.ui.screens

import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.SentPhotoPreviews
import dev.watchtracker.data.appendCoachPhotos
import org.junit.Assert.*
import org.junit.Test

class CoachFilesTest {
    private val first = byteArrayOf(1)
    private val second = byteArrayOf(2)
    private val single = appendCoachPhotos(null, listOf(first))

    @Test fun previewOnlyKeepsTheVisibleSquareAtTheRequestedPixelSize() {
        // A 3x-density draft tile is 92 dp minus 4 dp of padding on each side.
        val wide = chatTile(1280, 720, 252)
        assertEquals(ChatTile(448, 252, 252), wide)
        assertEquals(98, wide.left)
        assertEquals(0, wide.top)
        val tall = chatTile(720, 1280, 252)
        assertEquals(0, tall.left)
        assertEquals(98, tall.top)
        assertEquals(ChatTile(498, 498, 498), chatTile(1280, 1280, 498))
    }

    @Test fun narrowAndOddPhotosStayCenteredWithoutUpsampling() {
        for ((width, height) in listOf(1 to 1280, 37 to 86, 1045 to 723, 1279 to 450, 40 to 40)) {
            val tile = chatTile(width, height, 320)
            assertEquals(minOf(width, height, 320), tile.side)
            assertTrue(tile.width <= width && tile.height <= height)
            assertTrue(tile.left >= 0 && tile.top >= 0)
            assertTrue(tile.width - tile.side - 2 * tile.left in 0..1)
            assertTrue(tile.height - tile.side - 2 * tile.top in 0..1)
        }
    }

    @Test fun consecutivePicksAppendAndRemoveOnlyTheChosenItem() {
        val draft = CoachDraft()
        draft.file = appendCoachPhotos(single, listOf(second))
        assertEquals(listOf(first, second), draft.file?.pages)
        draft.remove(0)
        assertSame(second, draft.file?.pages?.single())
        assertSame(second, draft.previews.single())
        draft.remove(0)
        assertNull(draft.file)
        assertTrue(draft.previews.isEmpty())
    }

    @Test fun savedPhotoMatchesSelectedPageWithoutReencoding() {
        val session = CoachFileSession()
        val draft = session.draft("owner", "room")
        draft.file = appendCoachPhotos(single, listOf(second))
        draft.remove(0)
        assertSame(second, draft.previews.single())
        draft.beginSend(session.sent, "room", 1, "Photo")(null)
        assertSame(second, session.sent.lookup("room", 1, "Photo").single())
        assertTrue(draft.previews.isEmpty())
    }

    @Test fun invalidAdditionsCannotReplaceExistingPhotosOrDocuments() {
        val full = appendCoachPhotos(single, List(9) { second })
        val pdf = CoachAttachment("document.pdf", listOf(first), pdf = true)
        assertTrue(runCatching { appendCoachPhotos(full, listOf(second)) }.isFailure)
        assertTrue(runCatching { appendCoachPhotos(pdf, listOf(second)) }.isFailure)
        assertTrue(runCatching { appendCoachPhotos(single, listOf(ByteArray(8 * 1024 * 1024))) }.isFailure)
        assertTrue(runCatching { appendCoachPhotos(single, listOf(byteArrayOf())) }.isFailure)
        assertEquals(10, full.pages.size)
        assertSame(first, full.pages.first())
        assertSame(first, pdf.pages.single())
        assertSame(first, single.pages.single())
    }

    @Test fun cancellingAndSwitchingThreadsKeepDraftsSeparateUntilDeletion() {
        val session = CoachFileSession()
        val draft = session.draft("owner", "a")
        draft.file = single
        draft.text.value = "Read this"
        session.begin(draft)
        assertNull(session.draft("owner", "b").file)
        session.cancel()
        assertSame(single, session.draft("owner", "a").file)
        assertEquals("Read this", draft.text.value)
        session.sent.save("a", 0, "Label", listOf(first))
        session.forget("a")
        assertNull(draft.file)
        assertEquals("", draft.text.value)
        assertTrue(session.sent.lookup("a", 0, "Label").isEmpty())
    }

    @Test fun accountChangeDropsAllPhotos() {
        val session = CoachFileSession()
        val draft = session.draft("one", "thread")
        draft.file = single
        session.sent.save("thread", 0, "Photo", listOf(first))
        assertNull(session.draft("two", "thread").file)
        assertNull(draft.file)
        assertTrue(session.sent.lookup("thread", 0, "Photo").isEmpty())
    }

    @Test fun sentPhotoRequiresSameThreadMessageAndPosition() {
        val sent = SentPhotoPreviews()
        sent.save("a", 1, "Read this", listOf(first))
        sent.save("b", 1, "Read this", listOf(second))
        assertSame(first, sent.lookup("a", 1, "Read this").single())
        assertSame(second, sent.lookup("b", 1, "Read this").single())
        assertTrue(sent.lookup("a", 0, "Read this").isEmpty())
        assertTrue(sent.lookup("a", 1, "Another").isEmpty())
        sent.forget("a")
        assertTrue(sent.lookup("a", 1, "Read this").isEmpty())
        assertSame(second, sent.lookup("b", 1, "Read this").single())
    }

    @Test fun evictsOldestWholeTurnAndSkipsOversizePreview() {
        val sent = SentPhotoPreviews(byteLimit = 2)
        sent.save("a", 1, "First", listOf(first, second))
        sent.save("b", 1, "Huge", listOf(ByteArray(3)))
        assertEquals(2, sent.lookup("a", 1, "First").size)
        sent.save("a", 2, "Next", listOf(second))
        assertTrue(sent.lookup("a", 1, "First").isEmpty())
        assertSame(second, sent.lookup("a", 2, "Next").single())
    }
    @Test fun failedSendRetainsPhotoCaptionAndThumbnailsUntilRetrySucceeds() {
        val session = CoachFileSession()
        val draft = session.draft("owner", "a")
        draft.file = single
        draft.text.value = "Help"
        val fail = draft.beginSend(session.sent, "a", 2, "Image")
        session.draft("owner", "b")
        fail("Sign in to retry")
        assertFalse(draft.loading)
        assertEquals("Help", draft.text.value)
        assertSame(first, draft.previews.single())
        assertSame(single, draft.file)
        assertTrue(session.sent.lookup("a", 2, "Image").isEmpty())
        assertNull(session.draft("owner", "b").file)
        val retry = draft.beginSend(session.sent, "a", 2, "Image")
        retry(null)
        assertNull(draft.file)
        assertTrue(draft.previews.isEmpty())
        assertSame(first, session.sent.lookup("a", 2, "Image").single())
        assertTrue(session.sent.lookup("b", 2, "Image").isEmpty())
    }

    @Test fun pdfSurvivesFailureAndStaleCallbacksCannotRestoreDeletedData() {
        val session = CoachFileSession()
        val draft = session.draft("owner", "a")
        val pdf = single.copy(pdf = true)
        draft.file = pdf
        assertTrue(draft.previews.isEmpty())
        draft.beginSend(session.sent, "a", 2, "PDF")("Offline")
        assertSame(pdf, draft.file)
        assertEquals("Offline", draft.issue)
        val finish = draft.beginSend(session.sent, "a", 2, "PDF")
        session.forget("a")
        finish("Retry")
        assertNull(draft.file)
        assertNull(draft.issue)
        assertTrue(session.sent.lookup("a", 2, "PDF").isEmpty())
    }

    @Test fun remainingSlotsReflectGalleryCameraRemovalAndPdf() {
        val draft = CoachDraft()
        assertEquals(10, draft.remainingPhotos)
        draft.file = appendCoachPhotos(single, List(8) { second })
        assertEquals(1, draft.remainingPhotos)
        draft.file = appendCoachPhotos(draft.file, listOf(first))
        assertEquals(0, draft.remainingPhotos)
        draft.remove(0)
        assertEquals(1, draft.remainingPhotos)
        draft.file = single.copy(pdf = true)
        assertEquals(0, draft.remainingPhotos)
        draft.remove(0)
        assertEquals(10, draft.remainingPhotos)
    }

    @Test fun consentAndSignoutClearMediaEvenWhenChatIsClosed() {
        val session = CoachFileSession()
        val draft = session.draft("owner", "a")
        draft.file = single
        session.bind("owner", consent = true)
        assertSame(single, draft.file)
        session.bind("owner", consent = false)
        assertNull(draft.file)
        session.draft("owner", "a").file = single
        session.bind(null, consent = true)
        assertNull(session.draft("owner", "a").file)
    }
}
