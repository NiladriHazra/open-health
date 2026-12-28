package dev.watchtracker.ui.cycle

import dev.watchtracker.domain.cycle.Contraceptive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CyclePresentationTest {
    private val today = LocalDate.of(2024, 3, 1)

    @Test fun durationIncludesFirstAndLastDayAndStopsAfterEnd() {
        assertEquals(1L, Contraceptive("Pill", today, null).durationDays(today))
        assertEquals(3L, Contraceptive("Pill", today.minusDays(2), null).durationDays(today))
        assertEquals(2L, Contraceptive("Pill", today.minusDays(2), today.minusDays(1)).durationDays(today))
    }

    @Test fun unknownAndInvalidDatesNeverDisplayADuration() {
        assertNull(Contraceptive("Patch", null, null).durationDays(today))
        assertNull(Contraceptive("Patch", today.plusDays(1), null).durationDays(today))
        assertNull(Contraceptive("Patch", today, today.minusDays(1)).durationDays(today))
    }

    @Test fun zeroAndSubDayVariabilityAreNotRoundedUpToOneDay() {
        assertEquals("—", variabilityLabel(null))
        assertEquals("0 days", variabilityLabel(0.0))
        assertEquals("<1 day", variabilityLabel(0.7))
        assertEquals("±1 day", variabilityLabel(1.0))
        assertEquals("±2 days", variabilityLabel(1.8))
    }
}
