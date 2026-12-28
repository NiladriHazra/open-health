package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class IngredientLabelTest {
    private val food = FoodEntry(name = "Pepper", portion = "100 g", kcal = 251.0, protein = 10.40431,
        meal = Meal.LUNCH, time = Instant.parse("2026-11-01T12:00:00Z"),
        additionalNutrients = mapOf(Nutrient.COPPER to 0.16347))
    private val item = recipeIngredient(food).copy(quarters = 6)

    @Test fun labelEditsPreservePrecisionAndScaleExactlyOnce() {
        val result = item.correctedLabel(" Black pepper ", item.portion, item.labelFields(),
            mapOf(Nutrient.COPPER to "0.16347", Nutrient.CHLORIDE to "2,5"))!!
        assertEquals("Black pepper", result.name)
        assertEquals(item.grams, result.grams)
        assertEquals(item.quarters, result.quarters)
        assertEquals(food.protein, result.nutrients.protein, 0.0)
        val serving = Recipe.parse(Recipe("Soup", 2, listOf(result)).serialize()).serving()
        assertEquals(.16347 * .75, Nutrient.COPPER.fromFood(serving), 1e-10)
        assertEquals(1.875, Nutrient.CHLORIDE.fromFood(serving), 0.0)
    }

    @Test fun removingOneNutrientDoesNotInventAZero() {
        val fields = item.labelFields().toMutableList().apply { this[0] = "" }
        val edited = item.correctedLabel("Pepper", "1 pinch", fields, mapOf(Nutrient.IRON to "0"))!!
        assertNull(edited.grams)
        assertEquals(mapOf(Nutrient.IRON to 0.0), edited.scaled().additionalNutrients)
    }

    @Test fun invalidAmountsAndDuplicateCoreFieldsCannotBeApplied() {
        for (invalid in listOf("", "-1", "Infinity", "1e4", "1.2,1", "1000001")) {
            assertNull(item.correctedLabel("Pepper", "1 g", item.labelFields(), mapOf(Nutrient.ZINC to invalid)))
        }
        assertNull(item.correctedLabel("Pepper", "", item.labelFields(), mapOf(Nutrient.SODIUM to "5")))
        assertNull(item.correctedLabel("Pepper", "", item.labelFields().toMutableList().apply { this[0] = "0" }, emptyMap()))
        assertNull(item.correctedLabel("", "", item.labelFields(), emptyMap()))
    }

    @Test fun relatedFoodsMustMatchMealAndTimestampAndBeDifferentEntries() {
        val side = food.copy(id = "side", name = "Toast")
        val otherMeal = side.copy(id = "snack", meal = Meal.SNACK)
        val differentTime = side.copy(id = "later", time = food.time.plusSeconds(1))
        assertEquals(listOf(side), food.loggedTogether(listOf(food, otherMeal, side, differentTime)))
    }
}
