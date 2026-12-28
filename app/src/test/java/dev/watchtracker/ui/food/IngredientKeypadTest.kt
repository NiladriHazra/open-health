package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test

class IngredientKeypadTest {
    private val pepper = Ingredient("Pepper", "100 g", FoodTotals(
        251.0, 10.4, 64.0, 3.3, 25.0, 0.6, 20.0, mapOf(Nutrient.IRON to 10.0)), grams = 100.0)

    @Test fun fractionsScaleTheOriginalNutrientSnapshot() {
        val multiplier = KeypadAmount("1/3", IngredientUnit.PORTION).multiplier(pepper)!!
        val serving = pepper.resized(multiplier)
        assertEquals(100.0 / 3, serving.grams!!, 1e-10)
        assertEquals(251.0 / 3, serving.nutrients.kcal, 1e-10)
        assertEquals(10.0 / 3, serving.nutrients.additionalNutrients.getValue(Nutrient.IRON), 1e-10)
    }

    @Test fun preservesTheInputWhenPickingAUnit() {
        val input = KeypadAmount("1", IngredientUnit.PORTION)
        assertEquals(1.0, input.multiplier(pepper)!!, 0.0)
        assertEquals(.01, input.copy(unit = IngredientUnit.GRAM).multiplier(pepper)!!, 0.0)
        assertEquals(1.1, KeypadAmount("1,1", IngredientUnit.HUNDRED_GRAMS).multiplier(pepper)!!, 1e-10)
        assertNull(KeypadAmount("1", IngredientUnit.HUNDRED_GRAMS).multiplier(pepper.copy(grams = null)))
    }

    @Test fun invalidInputsNeverProduceTotals() {
        listOf("1/", "/3", "1/0", "2/3/4", "1/0.0", "0", "-2", "1.", "NaN", "1e2", "1000001")
            .forEach { assertNull(it, KeypadAmount(it, IngredientUnit.GRAM).multiplier(pepper)) }
    }

    @Test fun enteringAnAmountReplacesTheSelectionAndSupportsBackspace() {
        assertEquals("1", nextAmountKey("100", "1", true))
        assertEquals("1/", nextAmountKey("1", "/", true))
        assertEquals("1/0.", nextAmountKey("1/", ".", false))
        assertEquals("1/3", nextAmountKey("1/3", "/", false))
        assertEquals("1/3", nextAmountKey("1/30", "delete", false))
        assertEquals("0.", nextAmountKey("5", ".", true))
        assertEquals("5.2", nextAmountKey("5.2", ".", false))
    }
}
