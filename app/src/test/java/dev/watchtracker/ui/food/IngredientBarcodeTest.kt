package dev.watchtracker.ui.food

import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.data.food.Product
import org.junit.Assert.*
import org.junit.Test

class IngredientBarcodeTest {
    private val product = Product(
        "860004246480", "Oats", "Mill", "1 scoop", 37.5, 380.0, 13.0, 67.0,
        7.0, 10.0, 1.0, 4.0, nutrients100 = mapOf(Nutrient.IRON to 4.0),
    )

    @Test fun labelWeightAndMicronutrientsSurviveRecipeSave() {
        val item = recipeIngredient(product.ingredientEntry()!!)
        val saved = Recipe.parse(Recipe("Breakfast", 2, listOf(item)).serialize())
        assertEquals("Mill Oats", saved.ingredients.single().name)
        assertEquals(37.5, saved.ingredients.single().grams!!, 0.0)
        assertEquals(71.25, saved.serving().kcal, 0.0)
        assertEquals(0.75, Nutrient.IRON.fromFood(saved.serving()), 0.0)
    }

    @Test fun rescanningSelectsTheSameProductAndUses100gWithoutAServing() {
        val first = product.copy(servingKnown = false).ingredientEntry()!!
        assertEquals("100 g", first.portion)
        assertEquals(380.0, first.kcal, 0.0)
        assertEquals(first.id, product.ingredientEntry()!!.id)
        assertNotEquals(first.id, product.copy(barcode = "036000291452").ingredientEntry()!!.id)
    }

    @Test fun unusableBarcodesAndNutritionCannotBecomeIngredients() {
        assertNull(product.copy(barcode = "123").ingredientEntry())
        assertNull(product.copy(name = " ").ingredientEntry())
        assertNull(product.copy(servingGrams = Double.POSITIVE_INFINITY).ingredientEntry())
        assertNull(product.copy(protein100 = Double.NaN).ingredientEntry())
        assertNull(product.copy(carbs100 = 101.0).ingredientEntry())
        assertNull(product.copy(sodiumMg100 = -1.0).ingredientEntry())
    }
}
