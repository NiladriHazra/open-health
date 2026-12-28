package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Nutrient
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class FoodFlowTest {
    @Test fun ingredientSnapshotRetainsWeightAndCustomNutrients() {
        val entry = FoodEntry(name = "Bread", portion = "100 g", kcal = 245.0, fiber = 5.0,
            additionalNutrients = mapOf(Nutrient.IRON to 3.0))
        val food = customFood(FoodStore.encode(entry).toString())!!
        val item = recipeIngredient(food)
        assertEquals(100.0, item.grams!!, 0.0)
        assertEquals(1.5, Nutrient.IRON.fromFood(item.copy(quarters = 2).scaled()), 0.0)
        assertEquals(5.0, item.nutrients.fiber, 0.0)
        assertNull(customFood("not a saved food"))
    }

    @Test fun acceptsDecimalCommaAndRejectsNonFiniteOrNegativeValues() {
        assertEquals(0.0, customAmount("0")!!, 0.0)
        assertEquals(1.25, customAmount("1,25")!!, 0.0)
        listOf("-1", "NaN", "Infinity", "1e200", "1000001").forEach { assertNull(customAmount(it)) }
    }

    @Test fun manualFatContributesOnceAtTheSelectedLocalTime() {
        val date = LocalDate.of(2026, 9, 14)
        val time = LocalTime.of(12, 11)
        val zone = ZoneId.of("Asia/Kolkata")
        val food = macroEntry(Macro.FAT, 5.0, date, time, zone)
        assertEquals(date.atTime(time).atZone(zone).toInstant(), food.time)
        assertEquals(Meal.LUNCH, food.meal)
        assertEquals(45.0, food.kcal, 0.0)
        assertEquals(5.0, food.fat, 0.0)
        assertEquals(0.0, food.carbs + food.protein, 0.0)
        assertTrue(runCatching { macroEntry(Macro.CARBS, 0.0, date, time, zone) }.isFailure)
    }
}
