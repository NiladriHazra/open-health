package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class NutritionGoalsTest {
    @Test fun selectedMetricHasExactlyThirtyDaysWithRealZerosAndGaps() {
        val end = LocalDate.of(2024, 3, 2)
        val meal = FoodTotals(490.0, 15.0, 60.0, 0.0, 3.0, 5.0, 90.0)
        val totals = mapOf(end.minusDays(30) to meal, end.minusDays(29) to meal, end to meal)
        val calories = goalWindow(totals, end, null)
        assertEquals(30, calories.size)
        assertEquals(end.minusDays(29) to 490.0, calories.first())
        assertEquals(end to 490.0, calories.last())
        assertNull(calories.first { it.first == LocalDate.of(2024, 2, 29) }.second)
        assertEquals(end to 0.0, goalWindow(totals, end, Macro.FAT).last())
        assertEquals(end to 60.0, goalWindow(totals, end, Macro.CARBS).last())
        assertEquals(end to 15.0, goalWindow(totals, end, Macro.PROTEIN).last())
    }

    @Test fun comparesOnlyLoggedValuesAgainstConfiguredTargets() {
        assertEquals("No food logged", goalComparison(null, 1900, true))
        assertEquals("No target", goalComparison(16.0, 0, false))
        assertEquals("At target", goalComparison(1900.3, 1900, true))
        assertEquals("2.5 g above", goalComparison(12.5, 10, false))
        assertEquals("300 kcal below", goalComparison(1600.0, 1900, true))
    }
}
