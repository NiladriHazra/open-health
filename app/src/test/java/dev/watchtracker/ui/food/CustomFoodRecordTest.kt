package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test

class CustomFoodRecordTest {
    private val bread = FoodEntry(name = "Bread", portion = "1 slice", kcal = 78.0, iconKey = "bread",
        additionalNutrients = mapOf(Nutrient.IRON to 2.0))

    @Test fun brandWeightAndLeadingZeroesSurviveEditing() {
        val item = customLabel(bread, "Bread", "Mill", "1 slice", "25,5", "0 36000-29145 2")!!
        val saved = customFoodRecord(item.encode())!!
        assertEquals("Mill Bread", saved.food.name)
        assertEquals("Bread", saved.label)
        assertEquals("Mill", saved.brand)
        assertEquals("036000291452", saved.food.barcode)
        assertEquals("1 slice (25.5 g)", saved.food.portion)
        assertEquals(25.5, recipeIngredient(saved.food).grams!!, 0.0)
        assertEquals("bread", saved.food.iconKey)
        assertEquals(2.0, Nutrient.IRON.fromFood(saved.food), 0.0)
        val next = customLabel(saved.food, saved.label, "", saved.serving, "", "")!!
        assertEquals("Bread", next.food.name)
        assertEquals("1 slice", next.food.portion)
        assertNull(next.food.barcode)
    }

    @Test fun oldRecordsStillLoadWithAnUnmodifiedServing() {
        val old = customFoodRecord(FoodStore.encode(bread).toString())!!
        assertEquals(bread.name, old.label)
        assertEquals(bread.portion, old.serving)
        assertEquals("", old.weight)
        assertEquals("", old.brand)
        assertEquals(bread.id, old.food.id)
    }

    @Test fun badOptionalValuesPreventSave() {
        listOf("0", "-1", "NaN", "999999999").forEach {
            assertNull(customLabel(bread, "Bread", "", "1 slice", it, ""))
        }
        listOf("123", "036000291453", "https://example.com", "---").forEach {
            assertNull(customLabel(bread, "Bread", "", "1 slice", "", it))
        }
    }
}
