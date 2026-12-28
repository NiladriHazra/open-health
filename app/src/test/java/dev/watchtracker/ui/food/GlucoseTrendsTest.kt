package dev.watchtracker.ui.food

import dev.watchtracker.domain.TimedValue
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GlucoseTrendsTest {
    private val zone = ZoneId.of("America/New_York")
    private val date = LocalDate.of(2026, 3, 8)
    private fun sample(hour: Int, value: Double, day: LocalDate = date, minute: Int = 0) =
        TimedValue(day.atTime(hour, minute).atZone(zone).toInstant(), value)

    @Test fun morningUsesLocalHoursAcrossDaylightSavingChanges() {
        val readings = listOf(sample(5, 10.0, minute = 59), sample(6, 4.0),
            sample(11, 6.0, minute = 59), sample(12, 8.0), sample(23, 7.0))
        val today = glucoseHistory(readings, date, zone).getValue(date)
        assertEquals(5.0, today.morning!!, 1e-8)
        assertEquals(7.0, today.mean, 1e-8)
        assertEquals(2, today.morningCount)
        assertEquals(5, today.count)
    }

    @Test fun missingAndInvalidSamplesAreGapsAndDuplicatesDoNotBiasTheMean() {
        val single = sample(13, 4.0, date.minusDays(2))
        val history = glucoseHistory(listOf(single, single, sample(0, Double.NaN), sample(13, -3.0),
            sample(2, 6.0, date.plusDays(1)), sample(9, 5.0, date.minusDays(90)),
            sample(9, 5.0, date.minusDays(89))), date, zone)
        assertEquals(setOf(date.minusDays(2), date.minusDays(89)), history.keys)
        assertEquals(GlucoseSummary(null, 4.0, null, count = 1, morningCount = 0), history.getValue(date.minusDays(2)))
        assertTrue(glucoseHistory(emptyList(), date, zone).isEmpty())
    }

    @Test fun coefficientOfVariationIsPercentageAndNeedsAPositiveMean() {
        val readings = listOf(sample(8, 4.0), sample(8, 4.0), sample(11, 6.0))
        val today = glucoseHistory(readings, date, zone).getValue(date)
        assertEquals(20.0, today.variability!!, 1e-8)
        assertEquals(2, today.count)
        assertEquals(2, today.morningCount)
        assertNull(glucoseHistory(listOf(sample(8, 0.0), sample(9, 0.0)), date, zone).getValue(date).variability)
    }
}
