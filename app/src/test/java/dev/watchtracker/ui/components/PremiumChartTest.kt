package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PremiumChartTest {
    private val history = listOf(50.0, 60.0, 55.0, 65.0, 45.0)

    @Test fun rangeNeedsThreeDays() {
        assertNull(usualRange(listOf(50.0, 60.0)))
        val range = usualRange(history)!!
        assertTrue(55.0 in range)
        assertEquals(55.0, (range.start + range.endInclusive) / 2, 1e-9)
    }

    @Test fun readingIsJudgedAgainstTheRange() {
        val range = usualRange(history)
        assertEquals(Standing.WITHIN, standing(56.0, range))
        assertEquals(Standing.ABOVE, standing(90.0, range))
        assertEquals(Standing.BELOW, standing(10.0, range))
        assertEquals(Standing.BUILDING, standing(10.0, null))
    }

    @Test fun unfinishedDayIsNeverCalledLow() {
        assertEquals(Standing.SO_FAR, standing(10.0, usualRange(history), partial = true))
    }
}
