package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.GlucoseDay
import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class MealGlucoseCoverageTest {
    private val date = LocalDate.of(2026, 12, 10)
    private val zone = ZoneOffset.UTC
    private val at = date.atTime(23, 30).toInstant(zone)
    private val dinner = FoodEntry(name = "Soup", meal = Meal.DINNER, time = at, kcal = 170.0)

    @Test fun oneLogWithTwoFoodsIsOneMatchEvenWhenSamplesCrossMidnight() {
        val sample = TimedValue(at.plusSeconds(7200), 5.0)
        val points = listOf(sample, sample, TimedValue(at.plusSeconds(7201), 6.0), TimedValue(at, Double.NaN))
        val entries = listOf(dinner, dinner.copy(name = "Bread"), dinner.copy(meal = Meal.LUNCH, time = at.minusSeconds(12000)))
        val day = GlucoseDay(date, zone, points, entries, true)
        val groups = glucoseMealGroups(day, points)
        assertEquals(2, groups.size)
        assertTrue(groups.first().samples.isEmpty())
        assertEquals(listOf("Soup", "Bread"), groups.last().marker.foods)
        assertEquals(listOf(sample), groups.last().samples)
        assertEquals(List(11) { false } + true, groups.last().slots)
    }

    @Test fun multipleSamplesDoNotFillMissingTenMinuteIntervals() {
        val points = listOf(0L, 60L, 300L, 600L, 6600L, 7200L, 7201L).map { TimedValue(at.plusSeconds(it), 5.0) }
        val group = glucoseMealGroups(GlucoseDay(date, zone, points, listOf(dinner), true), points).single()
        assertEquals(6, group.samples.size)
        assertEquals(listOf(0, 1, 11), group.slots.indices.filter { group.slots[it] })
    }

    @Test fun overlapRequiresAnActualSharedReading() {
        val entries = listOf(dinner.copy(time = at.minusSeconds(3600)), dinner)
        val distinct = listOf(TimedValue(at.minusSeconds(60), 5.0), TimedValue(at.plusSeconds(3601), 5.0))
        val day = GlucoseDay(date, zone, distinct, entries, true)
        assertFalse(hasSharedReadings(glucoseMealGroups(day, distinct + distinct)))
        val shared = distinct + TimedValue(at.plusSeconds(3600), 5.3)
        assertTrue(hasSharedReadings(glucoseMealGroups(day, shared)))
    }

    @Test fun missingFoodsOrValuesCannotCreateCoverage() {
        val points = listOf(TimedValue(at, Double.NaN), TimedValue(at, -2.0))
        assertTrue(glucoseMealGroups(GlucoseDay(date, zone, points, emptyList(), true), points).isEmpty())
        val withMeal = GlucoseDay(date, zone, points, listOf(dinner), true)
        val groups = glucoseMealGroups(withMeal, points)
        assertTrue(groups.single().samples.isEmpty())
        assertTrue(groups.single().slots.none { it })
        assertFalse(hasSharedReadings(groups))
    }

    @Test fun permissionOffNeverPairsReadings() {
        val points = listOf(TimedValue(at, 5.0))
        val day = GlucoseDay(date, zone, points, listOf(dinner), false)
        assertTrue(glucoseMealGroups(day, points).isEmpty())
    }

    @Test fun refreshReportsOnlyAdditionalValidReadingsOnTheVisibleDay() {
        val old = TimedValue(at, 5.0)
        val added = TimedValue(at.plusSeconds(300), 5.1)
        val points = listOf(old, added, added, TimedValue(at.plusSeconds(600), Double.NaN),
            TimedValue(at.plusSeconds(3600), 5.2))
        val day = GlucoseDay(date, zone, points, emptyList(), true)
        assertEquals(1, addedGlucoseReadings(day, setOf(old), false, false))
        assertEquals(0, addedGlucoseReadings(day, setOf(old, added), false, false))
        assertEquals(0, addedGlucoseReadings(day, null, false, false))
        assertEquals(0, addedGlucoseReadings(day, setOf(old), true, false))
        assertEquals(0, addedGlucoseReadings(day, setOf(old), false, true))
        val revoked = GlucoseDay(date, zone, points, emptyList(), false)
        assertEquals(0, addedGlucoseReadings(revoked, emptySet(), false, false))
    }

    @Test fun adjacentWindowsUseSignedMeansAndKeepMissingDaysAsGaps() {
        val values = (0L..179L).associate { date.minusDays(it) to if (it < 3) 12.0 else 15.0 }
        val rows = foodTrendComparisons(values, date)
        assertEquals(listOf(3, 7, 14, 30, 90), rows.map { it.span })
        assertEquals(-3.0, rows.first().change!!, 1e-9)
        assertEquals(-0.1, rows.last().change!!, 1e-9)
        assertTrue(foodTrendComparisons(values - date, date).all { it.change == null && it.amounts.last() == null })
        assertTrue(foodTrendComparisons(values + (date to Double.NaN), date).all { it.change == null })
        assertEquals(-7.0, foodTrendComparisons(values + (date to 0.0), date).first().change!!, 1e-9)
    }
}
