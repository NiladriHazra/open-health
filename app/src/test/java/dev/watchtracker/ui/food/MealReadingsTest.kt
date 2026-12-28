package dev.watchtracker.ui.food

import dev.watchtracker.domain.TimedValue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class MealReadingsTest {
    private val at = Instant.parse("2026-12-01T23:30:00Z")

    @Test fun tenMinuteWindowsCountOnceAcrossMidnightAndIncludeEndPoint() {
        val points = listOf(0L, 599, 600, 7199, 7200).map { TimedValue(at.plusSeconds(it), 4.7) }
        val slots = readingSlots(at, points)
        assertEquals(12, slots.size)
        assertEquals(listOf(0, 1, 11), slots.indices.filter { slots[it] })
    }

    @Test fun sparseDataDoesNotFillGapsOrCountInvalidValues() {
        val points = listOf(TimedValue(at.minusMillis(1), 4.0), TimedValue(at.plusSeconds(7201), 5.4),
            TimedValue(at, Double.NaN), TimedValue(at.plusSeconds(640), -1.0), TimedValue(at.plusSeconds(1080), 5.0))
        val slots = readingSlots(at, points)
        assertEquals(listOf(1), slots.indices.filter { slots[it] })
        assertEquals(0, readingSlots(at, emptyList()).count { it })
    }

    @Test fun intervalExplorerPreservesObservedValuesAndExactEndpoint() {
        val points = listOf(TimedValue(at, 4.1), TimedValue(at.plusSeconds(599), 4.2),
            TimedValue(at.plusSeconds(600), 4.6), TimedValue(at.plusSeconds(600), 4.9),
            TimedValue(at.plusSeconds(7199), 5.3), TimedValue(at.plusSeconds(7200), 4.8))
        val all = points.reversed() + points.first() + TimedValue(at.plusSeconds(7200).plusNanos(1), 6.1)
        val groups = mealIntervals(at, mealReadings(at, all))
        assertEquals(points, groups.flatten())
        assertEquals(listOf(2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2), groups.map { it.size })
        assertEquals(readingSlots(at, points), groups.map { it.isNotEmpty() })
    }

    @Test fun intervalTimesIdentifyTheNextLocalDay() {
        val utc = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC)
        assertEquals("23:30", mealReadingTime(at, at, utc))
        assertEquals("00:00 next day", mealReadingTime(at, at.plusSeconds(1800), utc))
        assertEquals("02:00", mealReadingTime(at, at.plusSeconds(1800), utc.withZone(ZoneOffset.ofHours(2))))
    }
}
