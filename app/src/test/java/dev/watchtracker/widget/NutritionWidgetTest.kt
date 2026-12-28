package dev.watchtracker.widget

import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.domain.DailyActivity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NutritionWidgetTest {
    @Test fun missingMealsAreDistinctFromLoggedZeroCalories() {
        val zero = FoodTotals.of(emptyList())
        assertEquals(EmptyWidget.FOOD, foodTileEmptyState(0.0, null))
        assertEquals(EmptyWidget.MACROS, NutritionTile.MACROS.emptyState(null, null))
        assertEquals(EmptyWidget.NET, NutritionTile.NET.emptyState(null, 1520.0))
        assertNull(foodTileEmptyState(0.0, zero))
        assertNull(foodTileEmptyState(120.0, null))
        assertNull(NutritionTile.MACROS.emptyState(zero, null))
        assertNull(NutritionTile.NET.emptyState(zero, 1520.0))
    }

    @Test fun missingBurnKeepsLoggedMealsAndNeverSuggestsLoggingAgain() {
        val meal = FoodTotals.of(emptyList()).copy(kcal = 240.0)
        listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach { burn ->
            assertEquals(EmptyWidget.NO_BURN, NutritionTile.NET.emptyState(meal, burn))
            assertNull(NutritionTile.MACROS.emptyState(meal, burn))
        }
        val invalid = meal.copy(kcal = Double.NaN)
        assertEquals(EmptyWidget.INVALID, NutritionTile.NET.emptyState(invalid, 1520.0))
        assertEquals(EmptyWidget.INVALID, foodTileEmptyState(invalid.kcal, invalid))
    }

    @Test fun portionSharesUseEnergyAndNeverAssumeAMissingValueIsZero() {
        val meal = FoodTotals.of(emptyList()).copy(fat = 4.0, carbs = 9.0, protein = 0.0)
        assertEquals(listOf(.5, .5, 0.0), macroFractions(meal))
        listOf(Double.NaN, Double.NEGATIVE_INFINITY, -1.0, Double.MAX_VALUE).forEach { invalid ->
            assertEquals(listOf(0.0, 0.0, 0.0), macroFractions(meal.copy(protein = invalid)))
        }
    }

    @Test fun missingOrInvalidDataDoesNotImplyADeficit() {
        assertNull(netCalories(null, 1500.0))
        assertNull(netCalories(Double.NaN, 1500.0))
        assertNull(netCalories(100.0, null))
        assertNull(netCalories(100.0, 0.0))
        assertNull(netCalories(100.0, Double.POSITIVE_INFINITY))
    }

    @Test fun netUsesTheDifferenceBeforeRounding() {
        assertEquals(-245, netCalories(1480.0, 1725.0))
        assertEquals(68, netCalories(876.25, 808.6))
        assertEquals(0, netCalories(808.6, 808.6))
    }

    @Test fun snapshotUsesTheSameBurnFloorAsTheNutritionScreen() {
        val today = LocalDate.of(2026, 12, 18)
        val activity = DailyActivity(null, 240.0, 100.0)
        assertEquals(240.0, WidgetSync.snapshotOf(emptyList(), today, activity).totalKcal)
        assertNull(WidgetSync.snapshotOf(emptyList(), today, activity.copy(totalKcal = null)).totalKcal)
    }

    @Test fun dotsMeasureCalorieShareInFatCarbProteinOrder() {
        val sample = FoodTotals(100.0, 5.0, 11.0, 4.0, 0.0, 0.0, 0.0)
        assertEquals(listOf(9, 11, 5), macroDots(sample))
        assertEquals(listOf(0, 0, 0), macroDots(FoodTotals.of(emptyList())))
    }
}
