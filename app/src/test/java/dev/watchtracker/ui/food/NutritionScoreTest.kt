package dev.watchtracker.ui.food

import dev.watchtracker.data.food.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class NutritionScoreTest {
    private val targets = FoodTargets(mapOf(Macro.PROTEIN to 100, Macro.CARBS to 150, Macro.FAT to 100),
        listOf(NutrientGoal(Nutrient.SODIUM, GoalKind.LIMIT, 2000.0, 100.0),
            NutrientGoal(Nutrient.ADDED_SUGARS, GoalKind.LIMIT, 30.0, 5.0)))
    private val food = FoodEntry(name = "Meal", kcal = 190.0, protein = 10.0, carbs = 15.0, fat = 10.0,
        sodiumMg = 400.0, additionalNutrients = mapOf(Nutrient.ADDED_SUGARS to 0.0))

    @Test fun portionSizeDoesNotChangeTheScore() {
        val result = nutritionScore(listOf(food), targets)
        assertEquals(NutritionScore(100, 50, 100), result)
        assertEquals(83, result?.value)
        assertEquals(result, nutritionScore(listOf(food, food), targets))
    }

    @Test fun missingValuesStayMissingForTheWholeDay() {
        val missing = food.copy(sodiumMg = 0.0, sugar = 25.0, additionalNutrients = emptyMap())
        assertEquals(NutritionScore(100, null, null), nutritionScore(listOf(food, missing), targets))
        val noLimits = targets.copy(nutrients = listOf(NutrientGoal(Nutrient.SODIUM, GoalKind.TARGET, 500.0, 10.0)))
        assertEquals(NutritionScore(100, null, null), nutritionScore(listOf(food), noLimits))
    }

    @Test fun noScoreWithoutARealPlanOrMacroData() {
        assertNull(nutritionScore(emptyList(), targets))
        assertNull(nutritionScore(listOf(food), FoodTargets(targets.macros - Macro.CARBS)))
        assertNull(nutritionScore(listOf(food.copy(fat = Double.NaN)), targets))
        assertNull(nutritionScore(listOf(food.copy(carbs = -1.0)), targets))
        assertNull(nutritionScore(listOf(food, FoodEntry(name = "Calories", kcal = 190.0)), targets))
        assertEquals(21, nutritionScore(listOf(food.copy(carbs = 0.0, fat = 0.0)), targets)?.balance)
    }

    @Test fun changesUseTwoCompleteRollingWeeks() {
        val end = LocalDate.of(2026, 2, 2)
        val scores = (0L..13L).associate { end.minusDays(it) to NutritionScore(if (it < 7) 70 else 50, null, null) }
        val changes = scoreChanges(scores, end)
        assertEquals(20, changes.first { it.days == 7 }.delta)
        assertNull(changes.first { it.days == 14 }.delta)
        assertTrue(scoreChanges(scores - end.minusDays(2), end).all { it.delta == null })
    }
}
