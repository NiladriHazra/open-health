package dev.watchtracker.ui.food

import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class GlucoseWindowTest {
    private val start = Instant.parse("2026-12-12T12:07:00Z")
    private fun minute(offset: Int) = start.plusSeconds(offset * 60L)

    private fun runs(vararg times: Int) = glucoseRuns(times.map { TimedValue(minute(it), 5.0) })

    @Test fun nearbyMealsShareAnIconWithoutLosingTimesOrSimultaneousEvents() {
        val meals = listOf(minute(0) to Meal.BREAKFAST, minute(0) to Meal.LUNCH,
            minute(6) to Meal.LUNCH, minute(15) to Meal.LUNCH)
        val window = GlucoseWindow(start, minute(120))
        val groups = glucoseMarkerGroups(window, meals.takeLast(1) + meals.take(3), .10f)
        assertEquals(listOf(3, 1), groups.map { it.size })
        assertEquals(meals, groups.flatten())
        assertEquals(listOf(2, 1, 1), glucoseMarkerGroups(window, meals, .04f).map { it.size })
        assertEquals(0, glucoseMarkerGroups(window, emptyList(), .10f).size)
    }

    @Test fun plotNeverBridgesMissingIntervalsOrSparseReadings() {
        assertEquals(emptyList<IntRange>(), runs())
        assertEquals(listOf(0..0), runs(5))
        assertEquals(listOf(0..2, 3..4, 5..5), runs(0, 5, 10, 20, 25, 80))
        assertEquals(listOf(0..2, 3..3), runs(0, 15, 30, 46))
        assertEquals(listOf(0..0, 1..1), runs(10, 60))
    }

    @Test fun conflictingTimesDoNotChooseAnArbitraryReading() {
        val samples = listOf(0, 5, 5, 10, 15).mapIndexed { i, time -> TimedValue(minute(time), 4.0 + i) }
        assertEquals(listOf(0..0, 1..1, 2..2, 3..4), glucoseRuns(samples))
    }

    @Test fun oneReadingKeepsTheMealTimeAndShortensEmptyHours() {
        val range = glucoseWindow(listOf(minute(18)), start, minute(120), meal = true)
        assertEquals(start, range.from)
        assertEquals(minute(30), range.to)
        assertEquals(.6f, range.position(minute(18)), .0001f)
    }

    @Test fun comparisonAndEventTimesAreIncludedAndCappedAtTwoHours() {
        val events = listOf(minute(120), minute(40), minute(0), minute(110))
        val range = glucoseWindow(events, start, minute(120), meal = true)
        assertEquals(GlucoseWindow(start, minute(120)), range)
        assertEquals(1f, range.position(minute(120)), .0001f)
    }

    @Test fun sparseDayUsesOnlyEventAndReadingHours() {
        val range = glucoseWindow(listOf(minute(21), minute(10)), start, minute(1440))
        assertEquals(GlucoseWindow(start, minute(30)), range)
        assertEquals(GlucoseWindow(start, minute(1440)), glucoseWindow(emptyList(), start, minute(1440)))
    }

    @Test fun lateReadingsRemainVisibleOnBothClockChangeDays() {
        val zone = ZoneId.of("America/New_York")
        for (day in listOf(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 11, 1))) {
            val from = day.atStartOfDay(zone).toInstant()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant()
            val range = glucoseWindow(listOf(to.minusSeconds(60)), from, to)
            assertEquals(GlucoseWindow(to.minusSeconds(1800), to), range)
        }
    }

    @Test fun cursorMatchesTheExactReadingWhenTimesCoincide() {
        val points = listOf(TimedValue(minute(0), 4.0), TimedValue(minute(5), 5.0),
            TimedValue(minute(5), 6.0), TimedValue(minute(10), 7.0))
        points.forEachIndexed { index, point -> assertEquals(index, selectedGlucoseIndex(points, point.copy())) }
        assertEquals(-1, selectedGlucoseIndex(points, TimedValue(minute(5), 7.0)))
        assertEquals(-1, selectedGlucoseIndex(points, TimedValue(minute(9), 7.0)))
        assertEquals(-1, selectedGlucoseIndex(points, null))
        assertEquals(-1, selectedGlucoseIndex(emptyList(), points.first()))
    }

    @Test fun cursorLookupSkipsUnrelatedSamplesOnADenseDay() {
        var reads = 0
        val points = object : AbstractList<TimedValue>() {
            override val size = 1440
            override fun get(index: Int): TimedValue {
                reads++
                return TimedValue(minute(index), 5.0)
            }
        }
        assertEquals(1435, selectedGlucoseIndex(points, TimedValue(minute(1435), 5.0)))
        org.junit.Assert.assertTrue("Expected a timestamp search, saw $reads reads", reads < 32)
    }

    @Test fun scrubbingUsesRealTimestampDistanceAndPreservesTies() {
        val points = floatArrayOf(.125f, .25f, .25f, .75f, .875f)
        assertEquals(0, nearestGlucosePoint(points, -.5f))
        assertEquals(1, nearestGlucosePoint(points, .25f))
        assertEquals(1, nearestGlucosePoint(points, .5f))
        assertEquals(3, nearestGlucosePoint(points, .51f))
        assertEquals(4, nearestGlucosePoint(points, 1.1f))
        assertEquals(0, nearestGlucosePoint(floatArrayOf(.5f), .95f))
    }
}
