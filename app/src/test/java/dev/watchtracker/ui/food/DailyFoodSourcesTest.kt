package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class DailyFoodSourcesTest {
    @Test fun coverageSeparatesPermissionFromAnEmptyImportAndCountsMealsOnce() {
        val zone = ZoneOffset.UTC
        val date = LocalDate.of(2026, 9, 14)
        val time = date.atTime(23, 30).toInstant(zone)
        val snack = FoodEntry(name = "Toast", kcal = 75.0, meal = Meal.SNACK, time = time)
        val meals = listOf(snack, snack.copy(id = "second", name = "Tea"),
            snack.copy(id = "third", meal = Meal.LUNCH, time = time.minusSeconds(28800)))
        val now = time.plusSeconds(7200)
        assertNull(mealGlucoseOverview(date, zone, meals, null, now))
        val empty = mealGlucoseOverview(date, zone, meals, emptyList(), now)!!
        assertEquals(0, empty.covered)
        assertEquals(2, empty.groups.size)
        assertNull(empty.latest)
        assertTrue(mealGlucoseOverview(date, zone, emptyList(), emptyList(), now)!!.groups.isEmpty())
        val nextDay = TimedValue(time.plusSeconds(3600), 5.0)
        val sparse = mealGlucoseOverview(date, zone, meals, listOf(nextDay), now)!!
        assertEquals(1, sparse.covered)
        assertEquals(2, sparse.groups.size)
        assertEquals(nextDay, sparse.latest)
        assertEquals(1, sparse.focus!!.slots.count { it })
    }

    @Test fun sharedReadingsKeepOneMeasuredValueAndTheLatestMealWithoutGuessingBetweenConflicts() {
        val date = LocalDate.of(2026, 9, 14)
        val zone = ZoneOffset.UTC
        val at = date.atTime(12, 15).toInstant(zone)
        val lunch = FoodEntry(name = "Bowl", kcal = 255.0, meal = Meal.LUNCH, time = at)
        val snack = lunch.copy(id = "second", meal = Meal.SNACK, time = at.plusSeconds(1800))
        val recent = TimedValue(at.plusSeconds(2400), 5.4)
        fun result(vararg imported: TimedValue) = mealGlucoseOverview(date, zone, listOf(snack, lunch),
            imported.toList(), at.plusSeconds(3600))!!
        val shared = result(recent, recent, TimedValue(at, 5.0), TimedValue(at.plusSeconds(5400), 8.0))
        assertTrue(shared.shared)
        assertEquals(recent, shared.latest)
        assertEquals(Meal.SNACK, shared.focus!!.marker.meal)
        val conflict = result(recent, TimedValue(recent.time, 5.9))
        assertNull(conflict.latest)
        assertEquals(listOf(5.4, 5.9), conflict.focus!!.lastReadings.map { it.value })
    }

    @Test fun latestMealValueIgnoresUnrelatedReadingsAndDefaultsToPrivate() {
        assertFalse(NutritionDisplay().mealReading)
        val date = LocalDate.of(2026, 9, 14)
        val at = date.atTime(8, 5).toInstant(ZoneOffset.UTC)
        val meal = FoodEntry(name = "Toast", kcal = 75.0, meal = Meal.BREAKFAST, time = at)
        val end = TimedValue(at.plusSeconds(7200), 5.1)
        val readings = listOf(TimedValue(at.minusSeconds(10), 4.9), end, TimedValue(at.plusSeconds(7201), 6.8))
        val result = mealGlucoseOverview(date, ZoneOffset.UTC, listOf(meal), readings,
            at.plusSeconds(14400), syncFailed = true)!!
        assertTrue(result.syncFailed)
        assertEquals(end, result.latest)
        assertEquals(listOf(end), result.focus!!.samples)
    }

    @Test fun onlyReportedFoodsContributeToShares() {
        val first = FoodEntry(name = "First", kcal = 160.0, protein = 5.0, sodiumMg = 360.0)
        val second = FoodEntry(name = "Second", kcal = 420.0, protein = 15.0, sodiumMg = 120.0)
        val rows = dailySources(listOf(first, second, FoodEntry(name = "Unknown", kcal = 200.0)))
        val sodium = rows.single { it.nutrient == Nutrient.SODIUM }
        assertEquals(480.0, sodium.total, 1e-8)
        assertEquals(.75, sodium.largestShare!!, 1e-8)
        assertEquals(listOf(first, second), sodium.items.map { it.first })
        val protein = rows.single { it.macro == Macro.PROTEIN }
        assertEquals(listOf(second, first), protein.items.map { it.first })
        assertEquals(.75, protein.largestShare!!, 1e-8)
    }

    @Test fun zeroReportedAndMissingAreDifferent() {
        val unknown = FoodEntry(name = "Unknown", kcal = 200.0)
        assertTrue(dailySources(listOf(unknown)).isEmpty())
        val zero = unknown.copy(additionalNutrients = mapOf(Nutrient.OMEGA3 to 0.0))
        val row = dailySources(listOf(zero)).single()
        assertEquals(Nutrient.OMEGA3, row.nutrient)
        assertEquals(0.0, row.total, 0.0)
        assertNull(row.largestShare)
    }
}
