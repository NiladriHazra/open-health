package dev.watchtracker.data.food

import dev.watchtracker.domain.TimedValue
import dev.watchtracker.data.db.CacheAssembler
import dev.watchtracker.data.db.PointEntity
import dev.watchtracker.data.db.PointKind
import dev.watchtracker.ui.food.glucoseNumber
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GlucoseDayTest {
    private val date = LocalDate.of(2026, 12, 14)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val midnight = date.atStartOfDay(zone).toInstant()
    private val first = TimedValue(midnight, 4.8)
    private val last = TimedValue(midnight.plusSeconds(86399), 6.0)
    private val meal = FoodEntry(time = midnight.plusSeconds(36000), meal = Meal.BREAKFAST, name = "Fruit", kcal = 60.0)

    @Test fun usesSelectedLocalDayAndExcludesFollowingMidnight() {
        val history = listOf(last, first.copy(time = midnight.minusMillis(1)), first, first,
            last.copy(time = midnight.plusSeconds(86400)), first.copy(value = Double.NaN))
        val day = GlucoseDay(date, zone, history, emptyList(), true)
        assertEquals(listOf(first, last), day.readings)
        assertEquals(first, day.nearest(0.2f))
        assertEquals(last, day.nearest(0.9f))
        assertEquals(0f, day.position(first.time), 0f)
    }

    @Test fun revokingAccessHidesPreviouslyCachedSamplesAndMealMarkers() {
        val day = GlucoseDay(date, zone, listOf(first), listOf(meal), false)
        assertTrue(day.readings.isEmpty())
        assertTrue(day.markers.isEmpty())
        assertNull(day.nearest(.5f))
    }

    @Test fun groupsMealItemsButDoesNotInventReadings() {
        val day = GlucoseDay(date, zone, emptyList(),
            listOf(meal, meal.copy(name = "Yogurt"), meal.copy(time = midnight.minusSeconds(2)),
                meal.copy(meal = Meal.SNACK), meal.copy(time = meal.time.plusSeconds(10))), true)
        assertEquals(3, day.markers.size)
        assertEquals(listOf("Fruit", "Yogurt"), day.markers.first().foods)
        assertTrue(day.readings.isEmpty())
        assertNull(day.nearest(.5f))
    }

    @Test fun dstDayUsesRealElapsedHoursAndLocalGrid() {
        val ny = ZoneId.of("America/New_York")
        val spring = LocalDate.of(2026, 3, 8)
        val day = GlucoseDay(spring, ny, emptyList(), emptyList(), true)
        assertEquals(5f / 23f, day.gridPositions[1], .0001f)
        assertEquals(1f, day.gridPositions.last(), 0f)
        val fall = LocalDate.of(2026, 11, 1)
        val repeated = GlucoseDay(fall, ny, emptyList(), emptyList(), true)
        assertEquals(7f / 25f, repeated.gridPositions[1], .0001f)
    }

    @Test fun setupUsesLatestValidReadingEvenWhenSelectedDayIsEmpty() {
        val tomorrow = last.copy(time = midnight.plusSeconds(86400))
        val invalid = tomorrow.copy(time = tomorrow.time.plusSeconds(60), value = Double.NaN)
        val history = listOf(invalid, tomorrow, first, tomorrow, invalid.copy(value = -1.0))
        val day = GlucoseDay(date.minusDays(1), zone, history, emptyList(), true)
        assertTrue(day.readings.isEmpty())
        assertEquals(tomorrow, GlucoseDay.latestReading(history, true))
        assertNull(GlucoseDay.latestReading(history, false))
        assertNull(GlucoseDay.latestReading(listOf(invalid), true))
    }

    @Test fun partialSyncNeverExposesCachedGlucoseWhenPermissionIsMissing() {
        val points = listOf(PointEntity("g", PointKind.GLUCOSE, midnight.toEpochMilli(), 4.8, "source"),
            PointEntity("r", PointKind.RHR, midnight.toEpochMilli(), 65.0, "source"))
        fun read(missing: Set<String>) = CacheAssembler.assemble(zone, emptyList(), emptyList(),
            emptyList(), points, emptyList(), missing, emptySet())
        val hidden = read(setOf("Blood glucose"))
        assertEquals(emptyList<TimedValue>(), hidden.bloodGlucose)
        assertEquals(65.0, hidden.restingHr.single().value, 0.0)
        assertEquals(listOf(first), read(emptySet()).bloodGlucose)
    }

    @Test fun unitSwitchUsesHealthConnectConversion() {
        assertEquals("90", glucoseNumber(5.0, mg = true))
        assertEquals("180", glucoseNumber(10.0, mg = true))
    }
}
