package dev.watchtracker.ui.screens

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ExpirationDayTest {
    @Test fun clampsShortMonthsAndLeapDays() {
        val today = LocalDate.of(2026, 1, 31)
        assertEquals(LocalDate.of(2028, 2, 29), expirationDay(today, 2028, 2, 31))
        assertEquals(LocalDate.of(2027, 2, 28), expirationDay(today, 2027, 2, 29))
    }

    @Test fun rollingBackToCurrentYearNeverSelectsAPastDay() {
        val today = LocalDate.of(2026, 12, 18)
        assertEquals(today, expirationDay(today, 2026, 5, 1))
        assertEquals(today, expirationDay(today, 2026, 12, 17))
        assertEquals(today.plusDays(1), expirationDay(today, 2026, 12, 19))
    }
}
