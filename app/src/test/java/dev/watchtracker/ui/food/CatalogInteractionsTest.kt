package dev.watchtracker.ui.food

import dev.watchtracker.data.food.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class CatalogInteractionsTest {
    private val food = FoodEntry(name = "Toast", portion = "2 servings (100 g)", kcal = 216.0, protein = 8.0,
        iconKey = "bread", additionalNutrients = mapOf(Nutrient.IRON to 2.4))

    @Test fun aServingIsNotTheWholeLoggedPortion() {
        val p = Portion.of(food)
        val single = p.singleServing()
        assertEquals(108.0, single.nutrients.kcal, 0.0)
        assertEquals(50.0, single.grams!!, 0.0)
        val next = p.resizedServing(IngredientUnit.PORTION, 1.0 / 3.0)!!
        val logged = next.entry(Meal.LUNCH)
        assertEquals(36.0, logged.kcal, 1e-10)
        assertEquals(.4, Nutrient.IRON.fromFood(logged), 1e-10)
        assertTrue(logged.portion.startsWith("0.333333 serving"))
        assertEquals(logged.portion, Portion.of(logged).portionLabel)
        assertEquals("236.59 g", Portion.of(food.copy(portion = "236.59 g")).portionLabel)
        assertEquals(108.0, next.singleServing().nutrients.kcal, .001)
    }

    @Test fun resizingRejectsMissingMassAndInvalidQuantities() {
        val portion = Portion.of(food.copy(portion = "1 slice"))
        assertNull(portion.resizedServing(IngredientUnit.GRAM, 20.0))
        assertNull(portion.resizedServing(IngredientUnit.PORTION, Double.NaN))
        assertNull(portion.resizedServing(IngredientUnit.PORTION, 0.0))
    }

    @Test fun searchGroupsFollowLocalMidnightRatherThanUtc() {
        val zone = ZoneId.of("Asia/Kolkata")
        val day = LocalDate.of(2025, 1, 2)
        val left = food.copy(time = Instant.parse("2025-01-01T18:29:00Z"))
        val right = food.copy(time = Instant.parse("2025-01-01T18:30:00Z"))
        val result = catalogGroups(listOf(left, right), "", zone, day)
        assertEquals(listOf("Today" to listOf(right), "Yesterday" to listOf(left)), result)
        assertEquals("Matching foods", catalogGroups(listOf(left, right), "toast", zone, day).single().first)
    }

    @Test fun customCaloriesDoNotInventMacroAmounts() {
        val zone = ZoneId.of("Asia/Kolkata")
        val day = LocalDate.of(2025, 1, 2)
        val entry = calorieEntry(85.0, day, LocalTime.NOON, zone)
        assertEquals(85.0, entry.kcal, 0.0)
        assertEquals(day, entry.time.atZone(zone).toLocalDate())
        assertEquals(0.0, entry.protein + entry.fat + entry.carbs, 0.0)
    }

    @Test fun ingredientAppearanceSurvivesResizingAndReloadWithoutChangingNutrition() {
        val ingredient = recipeIngredient(food).copy(brand = "Bakery")
        val recipe = Recipe("Sandwich", 2, listOf(ingredient.resized(1.5)))
        val saved = Recipe.parse(recipe.serialize()).ingredients.single()
        assertEquals("bread", saved.iconKey)
        assertEquals("Bakery", saved.brand)
        assertEquals(324.0, saved.scaled().kcal, .0001)
    }
}
