package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class BiomarkerPinsTest {
    @Test fun restoredPinsPreserveOrderAndIgnoreObsoleteAndDuplicateMetrics() {
        val pins = BiomarkerPins.restore("Sleep|Unknown|HRV|Sleep", listOf("HRV", "Sleep", "Steps"))
        assertEquals(listOf("Sleep", "HRV"), pins.labels)
        assertEquals(emptyList<String>(), BiomarkerPins.restore(null, listOf("HRV")).labels)
    }

    @Test fun reorderingAndUnpinningLeaveSavedOrderUntouchedUntilSave() {
        val saved = BiomarkerPins(listOf("Sleep", "HRV"))
        val draft = saved.toggle("Steps").move("Steps", -1).toggle("HRV")
        assertEquals(listOf("Sleep", "Steps"), draft.labels)
        assertEquals(listOf("Sleep", "HRV"), saved.labels)
        assertEquals(draft, draft.move("Sleep", -1))
        assertEquals(draft, draft.move("Steps", 1))
        assertEquals(draft, draft.move("Unknown", 1))
    }
}
