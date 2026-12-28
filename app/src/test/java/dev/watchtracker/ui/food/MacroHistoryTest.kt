package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MacroHistoryTest {
    private val sunday = LocalDate.of(2026, 1, 4)
    private fun totals(protein: Double = 0.0, carbs: Double = 0.0, fat: Double = 0.0) =
        FoodTotals.of(listOf(FoodEntry(name = "Sample", kcal = protein * 4 + carbs * 4 + fat * 9,
            protein = protein, carbs = carbs, fat = fat)))

    @Test fun weeksBreakOnMondayAndIgnoreUnloggedDays() {
        val values = mapOf(sunday to totals(4.0), sunday.plusDays(1) to totals(8.0), sunday.plusDays(3) to totals())
        val rows = macroPeriods(values, sunday, sunday.plusDays(8), true)
        assertEquals(3, rows.size)
        assertEquals(sunday, rows[0].end)
        assertEquals(2, rows[1].days)
        assertEquals(listOf(4.0, 0.0, 0.0), rows[1].values(true, false))
        assertEquals(listOf(8.0, 0.0, 0.0), rows[1].values(false, false))
        assertNull(rows[2].values(false, false))
    }

    @Test fun historyOmitsEmptyWeeksButKeepsZeroAndChronology() {
        val march = sunday.plusWeeks(10)
        val values = mapOf(sunday to totals(1.0), march to totals())
        val periods = macroPeriods(values, sunday, march, true)
        assertEquals(11, periods.size)
        val history = loggedMacroWeeks(periods)
        assertEquals(listOf(YearMonth.from(march), YearMonth.from(sunday)), history.keys.toList())
        assertEquals(listOf(periods.last(), periods.first()), history.values.flatten())
        assertTrue(loggedMacroWeeks(macroPeriods(emptyMap(), sunday, march, true)).isEmpty())
    }

    @Test fun checkInWeightsLoggedDaysRatherThanWeeks() {
        val meals = mapOf(sunday to totals(3.0), sunday.plusDays(1) to totals(6.0), sunday.plusDays(4) to totals())
        val checkIn = macroCheckIn(macroPeriods(meals, sunday, sunday.plusDays(30), true))!!
        assertEquals(3, checkIn.days)
        assertEquals(listOf(3.0, 0.0, 0.0), checkIn.values(true, false))
        assertEquals(listOf(100.0, 0.0, 0.0), checkIn.values(true, true))
        assertNull(macroCheckIn(emptyList()))
        assertNull(macroCheckIn(macroPeriods(emptyMap(), sunday, sunday, true)))
    }

    @Test fun percentUsesCaloriesAndNeverDividesByZero() {
        val rows = macroPeriods(mapOf(sunday to totals(9.0, 0.0, 4.0), sunday.plusDays(1) to totals()),
            sunday, sunday.plusDays(1), false)
        assertEquals(listOf(50.0, 0.0, 50.0), rows.first().values(true, true))
        assertNull(rows.last().values(true, true))
        assertEquals(listOf(0.0, 0.0, 0.0), rows.last().values(false, false))
    }

    @Test fun contiguousSegmentsIgnoreZeroAndKeepTinyShares() {
        assertTrue(macroStops(emptyList()).isEmpty())
        assertTrue(macroStops(listOf(0.0, 0.0, 0.0)).isEmpty())
        val stops = macroStops(listOf(1.0, 0.0, 999.0))
        assertEquals(listOf(0f, .001f, .001f, 1f), stops.map { it.first })
        assertEquals(listOf(Macro.PROTEIN, Macro.PROTEIN, Macro.FAT, Macro.FAT), stops.map { it.second })
    }

    @Test fun scrubbingClampsOutsideChartAndHandlesMissingLayout() {
        assertNull(macroIndexAt(23f, 0, 5))
        assertNull(macroIndexAt(23f, 100, 0))
        assertEquals(0, macroIndexAt(-2f, 100, 5))
        assertEquals(1, macroIndexAt(20f, 100, 5))
        assertEquals(4, macroIndexAt(110f, 100, 5))
    }

    @Test fun recordedEnergyExcludesTodayGapsAndInvalidValues() {
        val records = mapOf(sunday to 50.0, sunday.minusDays(1) to 1900.0, sunday.minusDays(2) to Double.NaN,
            sunday.minusDays(3) to 0.0, sunday.minusDays(7) to 2100.0, sunday.minusDays(8) to 400.0)
        assertEquals(RecordedEnergy(2000, 2), recordedEnergy(sunday, records::get))
        assertNull(recordedEnergy(sunday) { null })
    }
}
