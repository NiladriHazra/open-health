package dev.watchtracker.ui.food

import dev.watchtracker.data.food.*
import dev.watchtracker.domain.TimedValue
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MealInsightsTest {
    private val at = Instant.parse("2026-12-01T23:30:00Z")
    private val food = FoodEntry(name = "Oats", portion = "40 g", kcal = 180.0, protein = 6.0, time = at)
    private val totals = FoodTotals.of(listOf(food))

    @Test fun favoriteIsIdempotentAndPreservesOtherEntries() {
        val old = setOf("existing")
        val saved = changeFavorite(old, food.id, true)
        assertEquals(old + food.id, saved)
        assertEquals(saved, changeFavorite(saved, food.id, true))
        assertEquals(old, changeFavorite(saved, food.id, false))
    }

    @Test fun unknownNutrientsAreDistinctFromExplicitZero() {
        val sweet = food.copy(sugar = 8.0)
        assertNull(nutrientReported(sweet, Nutrient.ADDED_SUGARS))
        assertNull(nutrientReported(food, Nutrient.SODIUM))
        val known = sweet.copy(additionalNutrients = mapOf(Nutrient.ADDED_SUGARS to 0.0))
        assertEquals(0.0, nutrientReported(known, Nutrient.ADDED_SUGARS)!!, 0.0)
    }

    @Test fun readingsSpanMidnightWithoutInterpolatingOrRepeatingSamples() {
        val start = TimedValue(at, 4.5)
        val end = TimedValue(at.plusSeconds(7200), 5.1)
        val readings = listOf(end, start, end, TimedValue(at.minusSeconds(1), 4.7),
            TimedValue(at.plusSeconds(7201), 5.5), TimedValue(at, Double.NaN), TimedValue(at, -1.0))
        assertEquals(listOf(start, end), mealReadings(at, readings))
        assertTrue(mealReadings(at, emptyList()).isEmpty())
    }

    @Test fun contributorExplainsMissingReportsAndLimitsWithoutAssumingSugarAmounts() {
        val sugar = Nutrient.ADDED_SUGARS
        val goals = FoodTargets(emptyMap(), listOf(NutrientGoal(sugar, GoalKind.LIMIT, 20.0, 1.0)))
        assertEquals("No amount reported for this serving.", limitDetail(food.copy(sugar = 6.0), goals, sugar))
        val zero = food.copy(additionalNutrients = mapOf(sugar to 0.0))
        assertEquals("0 g in this serving · 20 g daily limit", limitDetail(zero, goals, sugar))
        assertEquals("0 g in this serving · No daily limit set", limitDetail(zero, FoodTargets(emptyMap()), sugar))
    }

    @Test fun comparesOnlyLoggedDaysAndPositiveTargets() {
        val today = LocalDate.of(2026, 12, 1)
        val days = mapOf(today to totals, today.minusDays(2) to totals.copy(protein = 5.99))
        assertTrue(macroCoverage(days, emptyMap()).isEmpty())
        val targets = mapOf(Macro.PROTEIN to 6, Macro.CARBS to 0, Macro.FAT to 2)
        assertEquals(listOf(MacroCoverage(today.minusDays(2), 0, 2), MacroCoverage(today, 1, 2)),
            macroCoverage(days, targets))
    }

    @Test fun comparisonNeedsBothWindowsAndCountsDaysRatherThanTargetHits() {
        val today = LocalDate.of(2026, 12, 1)
        val days = (0L..5L).map { MacroCoverage(today.minusDays(it), if (it in 2L..4L) 1 else 2, 2) }
        assertEquals(1 to 2, goalComparison(days, today, 3))
        assertNull(goalComparison(days.drop(1), today, 3))
        assertNull(goalComparison(days.drop(1) + days.last(), today, 3))
    }

    @Test fun recipeSnapshotsFollowServingQuantityAndSurviveLocalStorage() {
        val recipe = Recipe("Porridge", 2, listOf(Ingredient("Oats", "40 g", totals, quarters = 6)))
        val serving = recipe.serving()
        assertEquals(0.75, serving.ingredients.single().quantity, 0.0)
        val doubled = Portion(serving, factor = 2.0).entry(Meal.BREAKFAST)
        val decoded = FoodStore.decode(FoodStore.encode(doubled))
        assertEquals(listOf(LoggedIngredient("Oats", "40 g", 1.5)), decoded.ingredients)
        assertTrue(FoodStore.decode(FoodStore.encode(food)).ingredients.isEmpty())
    }

    @Test fun comparisonRequiresAnEarlierMatchingServingAndAnActualSample() {
        val entry = food.copy(barcode = "036000291452")
        val prior = entry.copy(id = "prior", barcode = "0036000291452", time = at.minusSeconds(86400))
        val unmatched = listOf(
            prior.copy(id = "wrong product", time = at.minusSeconds(14400), barcode = "860004246480"),
            prior.copy(id = "wrong size", time = at.minusSeconds(18000), portion = "80 g"),
            prior.copy(id = "overlap", time = at.minusSeconds(7200)),
            prior.copy(id = "later", time = at.plusSeconds(86400)),
            prior.copy(id = "no signal", time = at.minusSeconds(36000)),
        )
        val samples = (unmatched + prior).map { TimedValue(it.time, if (it.id == "no signal") Double.NaN else 4.7) }
        assertNull(previousMealWindow(entry, unmatched, samples))
        assertNull(previousMealWindow(entry, listOf(prior), emptyList()))
        assertNull(previousMealWindow(entry.copy(portion = ""), listOf(prior), samples))
        assertEquals(prior.time, previousMealWindow(entry, unmatched + prior, samples))
        assertEquals(prior.time, previousMealWindow(entry, listOf(prior), listOf(TimedValue(prior.time.plusSeconds(7200), 5.1))))
    }

    @Test fun changeRequiresDistinctUnambiguousEndpoints() {
        val first = TimedValue(at, 5.4)
        val last = TimedValue(at.plusSeconds(300), 5.0)
        assertNull(readingChange(emptyList()))
        assertNull(readingChange(listOf(first)))
        assertNull(readingChange(listOf(first, TimedValue(at, 5.7), last)))
        assertNull(readingChange(listOf(first, last, TimedValue(last.time, 4.8))))
        assertEquals(-.4, readingChange(listOf(first, last))!!, 1e-9)
    }

    @Test fun contributionListIncludesConfiguredAndReportedNutrientsOnlyOnce() {
        val log = food.copy(additionalNutrients = mapOf(Nutrient.OMEGA3 to .3, Nutrient.ADDED_SUGARS to 0.0))
        val goals = FoodTargets(emptyMap(), listOf(NutrientGoal(Nutrient.SODIUM, GoalKind.LIMIT, 1200.0, 100.0)))
        val nutrients = mealNutrients(log, goals)
        assertEquals(Nutrient.SODIUM, nutrients.first())
        assertEquals(1, nutrients.count { it == Nutrient.SODIUM })
        assertTrue(Nutrient.OMEGA3 in nutrients)
        assertFalse(Nutrient.IRON in nutrients)
        assertEquals(0.0, nutrientReported(log, Nutrient.ADDED_SUGARS)!!, 0.0)
    }
}
