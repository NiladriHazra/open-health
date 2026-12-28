package dev.watchtracker.data.food

import dev.watchtracker.ui.food.FoodSymbols
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class FoodIconTest {
    private val pepper = FoodEntry(
        id = "item", time = Instant.ofEpochMilli(123L), name = "Ground black pepper", portion = "100 g",
        meal = Meal.LUNCH, kcal = 251.0, protein = 10.4, carbs = 64.0, fat = 3.3,
        photo = "example.jpg", barcode = "12345678", source = FoodSource.PHOTO,
    )

    @Test fun olderLogWithoutIconStillReadsOriginalPhotoAndNutrition() {
        val old = JSONObject("""{"id":"a","time":123,"meal":"DINNER","name":"Soup","kcal":240.5,"photo":"meal.jpg"}""")
        val entry = FoodStore.decode(old)
        assertNull(entry.iconKey)
        assertEquals("meal.jpg", entry.photo)
        assertEquals(240.5, entry.kcal, 0.0)
        assertEquals(Meal.DINNER, entry.meal)
        assertFalse(FoodStore.encode(entry).has("iconKey"))
    }

    @Test fun saveRestoreAndClearDoNotChangeOriginalFoodOrPhoto() {
        val custom = pepper.copy(iconKey = "salt")
        val restored = FoodStore.decode(JSONObject(FoodStore.encode(custom).toString()))
        assertEquals(custom, restored)
        assertEquals(pepper, FoodStore.decode(FoodStore.encode(restored.copy(iconKey = null))))
    }

    @Test fun nullCorruptAndUnknownKeysFallBackWithoutDiscardingMeal() {
        listOf(JSONObject.NULL, 2, "../file", "x".repeat(40), "unknown_icon").forEach { value ->
            val restored = FoodStore.decode(FoodStore.encode(pepper).put("iconKey", value))
            assertNull(FoodSymbols.find(restored.iconKey))
            assertEquals(pepper, restored.copy(iconKey = null))
        }
    }

    @Test fun editResizeAndRelogKeepChoice() {
        val custom = pepper.copy(iconKey = "salt")
        val updated = Portion.of(custom).edited("Pepper", 250.0, 10.0, 64.0, 3.3).stepped(true).entry(Meal.DINNER)
        assertEquals("salt", updated.copy(id = "new").iconKey)
        assertEquals(pepper.photo, updated.photo)
    }

    @Test fun catalogKeysAreStableUniqueAndSearchableByCategoryAndAlias() {
        val all = FoodSymbols.search("All", "")
        assertEquals(all.size, all.map { it.key }.distinct().size)
        all.forEach { symbol ->
            assertEquals(symbol, FoodSymbols.find(FoodStore.decode(FoodStore.encode(pepper.copy(iconKey = symbol.key))).iconKey))
        }
        assertEquals("pepper", FoodSymbols.search("Condiments", " BLACK   Pepper ").single().key)
        assertEquals("salt", FoodSymbols.search("Condiments", "sodium").single().key)
        assertTrue(FoodSymbols.search("Fruit", "pepper").isEmpty())
        assertTrue(FoodSymbols.search("All", "roti").any { it.key == "flatbread" })
    }
}
