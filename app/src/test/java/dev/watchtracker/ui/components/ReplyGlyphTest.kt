package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyGlyphTest {
    @Test fun oneSweepPerStageEvenAfterTheRowIsRecreated() {
        val reply = ReplyGlyphPlayback()
        assertTrue(reply.begin(stage = 0, writing = false, enabled = true))
        assertFalse(reply.begin(stage = 0, writing = false, enabled = true))
        assertTrue(reply.begin(stage = 1, writing = false, enabled = true))
        assertTrue(reply.begin(stage = 1, writing = true, enabled = true))
        assertFalse(reply.begin(stage = 1, writing = true, enabled = true))
        assertTrue(ReplyGlyphPlayback().begin(stage = 1, writing = true, enabled = true))
    }

    @Test fun quietEventsAreNeverReplayedWhenMotionReturns() {
        val reply = ReplyGlyphPlayback()
        assertFalse(reply.begin(stage = 0, writing = false, enabled = false))
        assertFalse(reply.begin(stage = 0, writing = false, enabled = true))
        assertTrue(reply.begin(stage = 1, writing = false, enabled = true))
        assertFalse(reply.begin(stage = 1, writing = false, enabled = false))
        assertFalse(reply.begin(stage = 1, writing = false, enabled = true))
        assertFalse(reply.begin(stage = 1, writing = true, enabled = false))
        assertFalse(reply.begin(stage = 1, writing = true, enabled = true))
        assertTrue(reply.begin(stage = 2, writing = true, enabled = true))
    }

    @Test fun peakAndEndsStayQuietlyBounded() {
        assertEquals(1f, ledCrest(0f), 0f)
        assertEquals(0f, ledCrest(-4f), 0f)
        assertEquals(0f, ledCrest(6f), 0f)
        for (i in 0..64) {
            val x = i / 8f
            assertEquals(ledCrest(x), ledCrest(-x), 0f)
            assertTrue(ledCrest(x) in 0f..1f)
            assertTrue(ledCrest(x) >= ledCrest(x + .125f))
        }
    }

    @Test fun firstTokenCannotChangeAQuietLedButAnActiveSweepStillSignalsWriting() {
        for (x in -9..9) {
            val standing = ledCrest(x * .85f)
            assertEquals(ledHeight(standing, 0f, false), ledHeight(standing, 0f, true), 0f)
            assertEquals(1f, ledHeight(standing, 1f, false), 0f)
            assertEquals(.58f, ledHeight(standing, 1f, true), 0f)
        }
    }
}
