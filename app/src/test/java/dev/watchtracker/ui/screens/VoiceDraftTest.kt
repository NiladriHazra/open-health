package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceDraftTest {
    @Test fun cancelledOrEmptySpeechKeepsExactDraft() {
        val draft = "Last night I  "
        assertEquals(draft, voiceDraft(draft, null))
        assertEquals(draft, voiceDraft(draft, "  "))
    }

    @Test fun transcriptionIsAppendedOnceWithWhitespaceTrimmed() {
        assertEquals("I slept well.", voiceDraft("I slept  ", " well. "))
        assertEquals("Explain my week", voiceDraft("", " Explain my week "))
    }
}
