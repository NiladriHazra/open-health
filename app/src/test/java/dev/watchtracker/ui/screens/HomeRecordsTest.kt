package dev.watchtracker.ui.screens

import org.junit.Assert.*
import org.junit.Test

class HomeRecordsTest {
    @Test fun recentRecordTakesPrecedenceAndDoesNotRevealAnotherPromptOnDismiss() {
        assertEquals(RecordPrompt.SAVED, chooseRecordPrompt(false, false, 20L, 10L))
        assertNull(chooseRecordPrompt(false, false, 20L, 20L))
        assertEquals(RecordPrompt.SAVED, chooseRecordPrompt(true, true, 21L, 20L))
    }

    @Test fun pressureOnlyOfferedBeforeFirstReadingAndUntilDismissed() {
        assertEquals(RecordPrompt.PRESSURE, chooseRecordPrompt(false, false, null, 0L))
        assertNull(chooseRecordPrompt(true, false, null, 0L))
        assertNull(chooseRecordPrompt(false, true, null, 0L))
    }
}
