package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import org.junit.Assert.*
import org.junit.Test

class FoodCatalogSearchTest {
    private val bowl = FoodEntry(name = "Açaí bowl", portion = "180 g", kcal = 10.0, barcode = "01928")
    private val toast = FoodEntry(name = "Avocado toast", kcal = 20.0)
    private val coffee = FoodEntry(name = "Coffee", kcal = 30.0)

    @Test fun indexIncludesHeadersAndKeepsDistinctPortions() {
        val other = bowl.copy(id = "other", portion = "2 bowls")
        val result = foodSections(listOf(coffee, toast, bowl, other), "")
        assertEquals(listOf("A", "C"), result.map { it.letter })
        assertEquals(listOf(0, 4), result.map { it.start })
        assertEquals(listOf(bowl, other, toast), result.first().foods)
        assertSame(coffee, result.last().foods.single())
    }

    @Test fun searchMatchesAccentsAndBarcodeAndKeepsOriginalNutrients() {
        val foods = listOf(coffee, bowl)
        assertSame(bowl, foodSections(foods, " 180 ACAI 019 ").single().foods.single())
        assertTrue(foodSections(foods, "coffee 019").isEmpty())
        assertEquals("#", foodSections(listOf(coffee.copy(name = "3 beans")), "").single().letter)
    }

    @Test fun searchRecipeByTitleAndIngredient() {
        val recipe = Recipe("Fruit toast", 1, listOf(Ingredient(bowl.name, bowl.portion, FoodTotals.of(listOf(bowl)))))
        assertTrue(matchesRecipe(recipe, "toast acai"))
        assertFalse(matchesRecipe(recipe, "acai coffee"))
    }
}
