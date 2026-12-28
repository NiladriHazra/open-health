package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MealPatternsTest {
    private val zone = ZoneId.of("America/New_York")
    private val date = LocalDate.of(2026, 3, 10)
    private val now = date.plusDays(1).atTime(2, 0).atZone(zone).toInstant()
    private fun meal(offset: Long, name: String = "Oatmeal", portion: String = "1 bowl") =
        FoodEntry(time = date.minusDays(offset).atTime(8, 0).atZone(zone).toInstant(),
            meal = Meal.BREAKFAST, name = name, portion = portion, kcal = 210.0)

    @Test fun localCalendarWeekRetainsGapsAndOnlyCountsMealsOnce() {
        val last = meal(0)
        val food = listOf(last, meal(0, "Pear", "1 pear"), meal(2), meal(6), meal(7), meal(-1))
        val data = listOf(TimedValue(last.time, 4.2), TimedValue(last.time, 4.2),
            TimedValue(last.time.plusSeconds(600), 5.0), TimedValue(meal(2).time, Double.NaN))
        val week = mealPatterns(date, zone, food, data, now)
        assertEquals((6L downTo 0L).map { date.minusDays(it) }, week.days.map { it.date })
        assertEquals(listOf(1, 0, 0, 0, 1, 0, 1), week.days.map { it.meals.size })
        assertEquals(3, week.mealCount)
        assertEquals(1, week.withReadings)
        assertEquals(2, week.days.last().meals.single().samples.size)
        assertEquals(listOf(date, date.minusDays(2), date.minusDays(6)), week.repeated.single().dates.map { it.date })
    }

    @Test fun repeatsRequireMatchingPortionAndProductOnDifferentDays() {
        val food = listOf(meal(0).copy(barcode = "012345678905"), meal(0).copy(barcode = "012345678905"),
            meal(1, " oatmeal ", "1 BOWL").copy(barcode = "0012345678905"),
            meal(2, portion = "2 bowls").copy(barcode = "012345678905"),
            meal(3).copy(barcode = "123456789012"), meal(4, portion = ""), meal(5, portion = ""),
            meal(0, "Toast").copy(meal = Meal.LUNCH), meal(0, "Toast"))
        val result = mealPatterns(date, zone, food, emptyList(), now)
        val repeat = result.repeated.single()
        assertEquals("Oatmeal", repeat.name)
        assertEquals(listOf(date, date.minusDays(1)), repeat.dates.map { it.date })
        assertEquals(1, repeat.dates.first().meals.size)
        assertEquals(0, result.withReadings)
    }

    @Test fun lateMealsAllowReadingsAcrossMidnightAndPreserveOverlap() {
        val at = date.atTime(23, 40).atZone(zone).toInstant()
        val food = listOf(meal(0).copy(time = at.minusSeconds(1200)), meal(0, "Toast").copy(time = at))
        val samples = listOf(TimedValue(at.plusSeconds(3600), 5.6), TimedValue(at.plusSeconds(7200), 5.0),
            TimedValue(at.plusSeconds(7201), 5.9))
        val result = mealPatterns(date, zone, food, samples, now)
        assertTrue(result.shared)
        assertEquals(2, result.withReadings)
        assertEquals(samples.take(2), result.days.last().meals.last().samples)
        val pending = mealPatterns(date, zone, food, samples, at)
        assertEquals(2, pending.mealCount)
        assertEquals(0, pending.withReadings)
    }

    @Test fun noFoodAndFutureFoodDoNotCreateCoverage() {
        val pending = meal(0)
        val week = mealPatterns(date, zone, listOf(pending), listOf(TimedValue(pending.time, 5.3)),
            pending.time.minusSeconds(1))
        assertEquals(0, week.mealCount)
        assertEquals(0, week.withReadings)
        assertTrue(week.repeated.isEmpty())
    }

    @Test fun firstTwentyCountsSavedItemsBeyondTheChartWindowAndReversesAfterDeletion() {
        val older = (7L..24L).map { meal(it) }
        val breakfast = listOf(meal(0), meal(0, "Pear", "1 fruit"))
        val history = older + breakfast
        val reached = mealPatterns(date, zone, history, emptyList(), now)
        assertEquals(20, reached.foodProgress)
        assertEquals(1, reached.mealCount)
        assertEquals(0, reached.withReadings)
        assertEquals(19, mealPatterns(date, zone, history.dropLast(1), emptyList(), now).foodProgress)
        assertEquals(18, mealPatterns(date.minusDays(1), zone, history, emptyList(), now).foodProgress)
        assertEquals(20, mealPatterns(date, zone, history + meal(1), emptyList(), now).foodProgress)
    }

    @Test fun excludesFutureInvalidAggregateAndDuplicateLogsWithoutLosingZeroCalorieFood() {
        val item = meal(0, "Sparkling water", "1 glass").copy(kcal = 0.0)
        val logs = listOf(item, item.copy(portion = "2 glasses"), meal(0, "   "), meal(0, "—"),
            meal(0, "Manual calories", "1 entry"), meal(0, "Manual carbs", "3 g"),
            meal(0).copy(id = ""), meal(0).copy(kcal = Double.NaN), meal(0).copy(kcal = -1.0),
            meal(0).copy(time = item.time.plusSeconds(1)), meal(2, portion = "").copy(kcal = 0.0))
        val week = mealPatterns(date, zone, logs, emptyList(), item.time)
        assertEquals(1, week.foodProgress)
    }

    @Test fun comparesOnlyTheLatestTwoSeparateDaysWithRecordedSamplesForThatServing() {
        val history = listOf(meal(4), meal(3), meal(2), meal(1, portion = "2 bowls"), meal(0))
        val points = listOf(0, 1, 3, 4).map { TimedValue(history[it].time.plusSeconds(900), 4.0 + it) }
        val pair = mealPatterns(date, zone, history, points, now).repeated.single().comparison!!
        assertEquals(listOf(points[3]), pair.recent.samples)
        assertEquals(listOf(points[1]), pair.previous.samples)
        val sparse = mealPatterns(date, zone, history, points.takeLast(2), now)
        assertNull(sparse.repeated.single().comparison)
    }

    @Test fun adjacentMidnightMealsCannotCompareOverlappingWindowsOrTheirSharedEndpoint() {
        val at = date.atStartOfDay(zone).toInstant().plusSeconds(1800)
        val logs = listOf(meal(1).copy(time = at.minusSeconds(WINDOW_SECONDS)), meal(0).copy(time = at))
        val result = mealPatterns(date, zone, logs, listOf(TimedValue(at, 5.0)), now)
        assertTrue(result.shared)
        assertNull(result.repeated.single().comparison)
    }
}
