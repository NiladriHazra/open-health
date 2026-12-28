package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.data.food.NutrientEntry
import dev.watchtracker.data.food.total
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class NutritionGoalRowTest {
    @Test fun missingLogsAndMissingTargetsAreDistinctFromZero() {
        assertEquals("No logs · 72 g goal", macroGoalSummary(null, 72))
        assertEquals("72 g left", macroGoalSummary(0.0, 72))
        assertEquals("11.3 g · No target", macroGoalSummary(11.3, 0))
        assertEquals("No target", macroGoalSummary(null, 0))
    }

    @Test fun progressAndChartPreserveTheSameFractionalDifferences() {
        assertEquals("7.7 g over", macroGoalSummary(79.7, 72))
        assertEquals("Goal reached", macroGoalSummary(72.0, 72))
        assertEquals("0.025 g left", macroGoalSummary(71.975, 72))
        assertEquals("0.025 g below", goalComparison(71.975, 72, false))
    }

    @Test fun sourcesInterleaveMealsAndManualEntriesWithoutLosingEqualIdsOrTimes() {
        val time = Instant.parse("2026-12-18T12:00:00Z")
        val nutrient = Nutrient.CHOLESTEROL
        val meal = FoodEntry(id = "shared", time = time, name = "Egg", kcal = 100.0,
            additionalNutrients = mapOf(nutrient to 100.7))
        val foods = listOf(meal, FoodEntry(time = time, name = "Water", kcal = 0.0))
        val manual = listOf(
            NutrientEntry(nutrient, 10.0, time.minusSeconds(1), "early"),
            NutrientEntry(nutrient, 30.0, time, "tie"),
            NutrientEntry(Nutrient.CAFFEINE, 30.0, time, "other"),
            NutrientEntry(nutrient, 50.0, time.plusSeconds(1), "shared"),
        )
        val sources = nutrientSources(nutrient, foods, manual)
        assertEquals(listOf(50.0, 30.0, 100.7, 10.0), sources.map { it.amount })
        assertEquals(meal, sources[2].food)
        assertEquals(nutrient.total(foods, manual), sources.sumOf { it.amount }, .0001)
    }
}
