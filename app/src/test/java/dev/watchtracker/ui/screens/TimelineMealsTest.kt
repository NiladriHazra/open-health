package dev.watchtracker.ui.screens

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.food.FoodSymbols
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TimelineMealsTest {
    private val day = LocalDate.of(2026, 8, 5)
    private val zone = ZoneId.of("Asia/Kolkata")
    private val at = day.atTime(12, 5).atZone(zone).toInstant()
    private fun food(seconds: Long, meal: Meal = Meal.LUNCH) =
        FoodEntry(time = at.plusSeconds(seconds), meal = meal, name = "Rice", kcal = 13.8)

    @Test fun oneMealPreservesOriginalFoods() {
        val items = listOf(food(0), food(1), food(59))
        assertEquals(items, timelineMeals(items, day, zone).values.single().single())
    }

    @Test fun distinctMealsAndTimesRemainSeparate() {
        val items = listOf(food(0), food(0, Meal.SNACK), food(60))
        assertEquals(3, timelineMeals(items, day, zone).values.flatten().size)
    }

    @Test fun localMidnightDoesNotMixDays() {
        val midnight = day.atStartOfDay(zone).toInstant()
        val first = food(0).copy(time = midnight)
        val last = food(0).copy(time = midnight.minusMillis(1))
        assertEquals(listOf(first), timelineMeals(listOf(last, first), day, zone).values.single().single())
    }

    @Test fun foodNamesMatchWholeWordsOnly() {
        assertEquals("curry", FoodSymbols.suggest("Chicken curry")?.key)
        assertEquals("coffee", FoodSymbols.suggest("Iced Coffee")?.key)
        assertNull(FoodSymbols.suggest("eggshell"))
    }

    @Test fun syncAgeUsesDaysAndHandlesClockSkew() {
        assertEquals("Just now", syncLabel(at.plusSeconds(60), at))
        assertEquals("1m ago", syncLabel(at, at.plusSeconds(60)))
        assertEquals("2h ago", syncLabel(at, at.plusSeconds(7200)))
        assertEquals("2d ago", syncLabel(at, at.plusSeconds(172800)))
    }
}
