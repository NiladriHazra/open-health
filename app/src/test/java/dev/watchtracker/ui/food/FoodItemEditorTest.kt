package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.LoggedIngredient
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.data.food.Portion
import org.junit.Assert.*
import org.junit.Test

class FoodItemEditorTest {
    private val item = FoodEntry(name = "Oats", portion = "40 g", kcal = 150.0, protein = 5.0, fiber = 2.0,
        barcode = "860004246480", additionalNutrients = mapOf(Nutrient.IRON to 1.5))
    private val fruit = recipeIngredient(FoodEntry(name = "Berries", portion = "100 g", kcal = 40.0,
        fiber = 6.0, additionalNutrients = mapOf(Nutrient.IRON to 0.4))).copy(quarters = 2)

    @Test fun noExtrasKeepsTheExactPortionAndBarcode() {
        val portion = Portion.of(item).copy(factor = 1.5)
        assertSame(portion, portion.withIngredients(emptyList()))
    }

    @Test fun scaledPortionAndExtrasAreCountedOnceAndRemainEditableAsAServing() {
        val result = Portion.of(item).copy(factor = 1.5).withIngredients(listOf(fruit))
        val entry = result.entry(Meal.BREAKFAST)
        assertEquals(item.id, entry.id)
        assertEquals(item.time, entry.time)
        assertNull(entry.barcode)
        assertEquals("1 serving", entry.portion)
        assertEquals(245.0, entry.kcal, 1e-9)
        assertEquals(7.5, entry.protein, 1e-9)
        assertEquals(6.0, entry.fiber, 1e-9)
        assertEquals(2.45, Nutrient.IRON.fromFood(entry), 1e-9)
        assertEquals("60 g", entry.ingredients.first().portion)
        val doubled = result.copy(factor = 2.0).entry(Meal.BREAKFAST)
        assertEquals(490.0, doubled.kcal, 1e-9)
        assertEquals(1.0, doubled.ingredients.last().quantity, 1e-9)
    }

    @Test fun existingIngredientSnapshotIsPreservedWithoutAddingTheEntireRecipeAgain() {
        val meal = item.copy(name = "Porridge", ingredients = listOf(LoggedIngredient("Oats", "40 g", 1.0)))
        val result = Portion.of(meal).copy(factor = 2.0).withIngredients(listOf(fruit)).entry(Meal.LUNCH)
        assertEquals(listOf("Oats", "Berries"), result.ingredients.map { it.name })
        assertEquals(listOf(2.0, 0.5), result.ingredients.map { it.quantity })
        assertEquals(320.0, result.kcal, 1e-9)
    }
}
