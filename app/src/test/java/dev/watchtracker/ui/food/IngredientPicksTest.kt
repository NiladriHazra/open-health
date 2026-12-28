package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test

class IngredientPicksTest {
    private val label = FoodEntry(id = "a", name = "Cheese", portion = "28 g", kcal = 92.0,
        protein = 6.0, additionalNutrients = mapOf(Nutrient.IRON to .45))

    @Test fun multipleTapsScaleTheOriginalPortionAndMicronutrientsOnlyOnce() {
        val picks = mutableListOf<IngredientPick>()
        repeat(3) { picks.changePortion(label, true) }
        val triple = picks.single().ingredient()
        assertEquals(84.0, triple.grams!!, .0001)
        assertEquals(276.0, triple.scaled().kcal, .0001)
        assertEquals(18.0, triple.scaled().protein, .0001)
        assertEquals(1.35, Nutrient.IRON.fromFood(triple.scaled()), .0001)
        picks.changePortion(label, false)
        assertEquals(184.0, picks.single().ingredient().scaled().kcal, .0001)
        repeat(3) { picks.changePortion(label, false) }
        assertTrue(picks.isEmpty())
    }

    @Test fun equalNamesKeepDistinctPortionsAndNeverInventAMass() {
        val slice = label.copy(id = "b", portion = "1 slice", kcal = 64.0)
        val picks = mutableListOf<IngredientPick>()
        listOf(label, slice, slice).forEach { picks.changePortion(it, true) }
        assertEquals(listOf(1, 2), picks.map { it.count })
        val part = picks.last().ingredient()
        assertNull(part.grams)
        assertEquals(128.0, part.scaled().kcal, .0001)
        assertEquals(8, part.quarters)
    }

    @Test fun onlyLabeledProductsAreGroupedAsProductsAndEmptyGroupsDisappear() {
        val packaged = label.copy(id = "b", barcode = "2000000000008")
        val plain = label.copy(id = "c", barcode = " ")
        val groups = ingredientGroups(listOf(packaged, label, plain))
        assertEquals(listOf(label, plain), groups.first().second)
        assertEquals(listOf(packaged), groups.last().second)
        assertEquals(1, ingredientGroups(listOf(packaged)).size)
        assertTrue(ingredientGroups(emptyList()).isEmpty())
    }
}
