package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test

class IngredientAmountTest {
    private val pepper = Ingredient("Black pepper", "100 g", FoodTotals(251.0, 10.4, 64.0, 3.3,
        25.0, .6, 20.0, mapOf(Nutrient.IRON to 10.0)), grams = 100.0)

    @Test fun changingTo110GramsPreservesAllNutrientsAcrossSave() {
        val ingredient = pepper.resized(pepper.multiple(110.0, IngredientUnit.GRAM)!!)
        val saved = Recipe.parse(Recipe("Pepper", 2, listOf(ingredient)).serialize())
        val after = saved.ingredients.single()
        assertEquals(110.0, after.grams!!, 0.0001)
        assertEquals("110 g", after.portion)
        assertEquals(276.1, after.scaled().kcal, .00001)
        assertEquals(70.4, after.scaled().carbs, .00001)
        assertEquals(5.5, Nutrient.IRON.fromFood(saved.serving()), .00001)
        assertEquals(11.0, saved.serving().sodiumMg, .00001)
    }

    @Test fun ouncesAndPoundsUseTheSameMassWithoutQuarterServingRounding() {
        val oz = pepper.multiple(1.0, IngredientUnit.OUNCE)!!
        val lb = pepper.multiple(.0625, IngredientUnit.POUND)!!
        assertEquals(oz, lb, 1e-10)
        assertEquals(28.349523125, pepper.resized(oz).grams!!, 1e-9)
        assertEquals(251.0 * oz, pepper.resized(oz).scaled().kcal, 1e-9)
    }

    @Test fun noWeightDoesNotInventAConversionOrLoseExistingMultipliers() {
        val item = pepper.copy(portion = "1 scoop", quarters = 5, grams = null)
        assertNull(item.multiple(12.0, IngredientUnit.GRAM))
        assertEquals(item, item.resized(1.25))
        assertEquals(6, item.resized(1.5).quarters)
        assertEquals(251.0 * .33, item.resized(.33).scaled().kcal, 1e-9)
    }

    @Test fun steppingDoesNotRoundTheOriginalFractionToTheDisplayedValue() {
        val third = 1.0 / 3
        for (unit in IngredientUnit.entries) {
            val up = pepper.stepped(third, unit, 1)!!
            assertEquals(third, pepper.stepped(up, unit, -1)!!, 1e-12)
        }
        assertNull(pepper.stepped(.05, IngredientUnit.GRAM, -1))
        assertNull(pepper.copy(grams = null).stepped(1.0, IngredientUnit.OUNCE, 1))
    }

    @Test fun invalidAmountsNeverBecomeIngredients() {
        listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.0, -5.0, 1e8).forEach {
            assertNull(pepper.multiple(it, IngredientUnit.GRAM))
        }
    }
}
