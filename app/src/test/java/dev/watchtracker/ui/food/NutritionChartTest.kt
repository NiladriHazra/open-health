package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class NutritionChartTest {
    @Test fun equalGramAmountsHaveEqualDotsOnlyInGramMode() {
        val totals = FoodTotals(130.0, 10.0, 0.0, 10.0, 0.0, 0.0, 0.0)
        val grams = macroShares(totals, percent = false)
        assertEquals(0.5, grams.getValue(Macro.PROTEIN), 1e-8)
        assertEquals(0.5, grams.getValue(Macro.FAT), 1e-8)
        val energy = macroShares(totals, percent = true)
        assertEquals(40.0 / 130, energy.getValue(Macro.PROTEIN), 1e-8)
        assertEquals(90.0 / 130, energy.getValue(Macro.FAT), 1e-8)
        assertEquals(0.0, energy.getValue(Macro.CARBS), 1e-8)
    }

    @Test fun noMacrosLeavesBothChartsEmpty() {
        val empty = FoodTotals.of(emptyList())
        listOf(false, true).forEach { percent ->
            assertTrue(macroShares(empty, percent).values.all { it == 0.0 })
        }
    }

    @Test fun lowIntakeAndFractionalTicksStayDistinct() {
        assertEquals(listOf("0", "<0.1", "0.4", "0.5", "1"),
            listOf(0.0, 0.04, 0.4, 0.5, 1.0).map(::foodTrendNumber))
    }

    @Test fun pairedDayCountMatchesAverageForASparseWeek() {
        val date = LocalDate.of(2026, 12, 31)
        val food = listOf(-1L, 0L, 1L, 6L, 7L).associate { date.minusDays(it) to 1600.0 }
        val data = netDays(date, food) { if (it == date.minusDays(1)) null else 1800.0 }
        val week = netWindow(data, date, 7)
        assertEquals(listOf(date.minusDays(6), date), week.map { it.date })
        assertEquals(-200.0, netForPeriod(data, date, 7, false)!!, 1e-8)
    }

    @Test fun netEnergyCursorLeavesGapsAndDoesNotPullInAdjacentDates() {
        val end = LocalDate.of(2026, 3, 2)
        fun sample(daysAgo: Long) = NetDay(end.minusDays(daysAgo), 1800.0, 1800.0)
        val slots = netSlots(listOf(sample(-1), sample(1), sample(3), sample(4)), end, 4)
        assertEquals(listOf(sample(3), null, sample(1), null), slots)
        assertEquals(2, slots.indexOfLast { it != null })
        assertEquals(0.0, slots[2]!!.net, 0.0)
    }
}
