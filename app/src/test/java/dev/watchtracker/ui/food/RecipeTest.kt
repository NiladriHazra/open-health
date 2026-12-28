package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals
import org.junit.Assert.*
import org.junit.Test

class RecipeTest {
    private val oats = Ingredient("Oats", "1 bowl", FoodTotals(200.0, 10.0, 30.0, 4.0, 5.0, 1.0, 20.0), 6)
    private val fruit = Ingredient("Fruit", "100 g", FoodTotals(60.0, 2.0, 14.0, 0.0, 3.0, 9.0, 0.0), 2)
    private val recipe = Recipe("Oats & fruit", 2, listOf(oats, fruit))

    @Test fun servingScalesAllNutrientsAndMakesANewLog() {
        assertEquals(FoodTotals(165.0, 8.0, 26.0, 3.0, 4.5, 3.0, 15.0), FoodTotals.of(listOf(recipe.serving())))
        assertNotEquals(recipe.serving().id, recipe.serving().id)
    }

    @Test fun persistedRecipeRetainsPortionsAndIdentity() {
        assertEquals(recipe, Recipe.parse(recipe.serialize()))
        assertEquals(82.5, recipe.copy(servings = 4).serving().kcal, 0.001)
    }

    @Test fun preventsUndefinedPortionsAndInvalidRecipes() {
        assertTrue(runCatching { recipe.copy(servings = 0) }.isFailure)
        assertTrue(runCatching { oats.copy(quarters = 0) }.isFailure)
        assertTrue(runCatching { recipe.copy(ingredients = emptyList()) }.isFailure)
        assertTrue(runCatching { fruit.copy(nutrients = fruit.nutrients.copy(fat = Double.NaN)) }.isFailure)
    }
}
