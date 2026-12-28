package dev.watchtracker.ui.screens

import java.time.LocalDate
import dev.watchtracker.domain.DailyActivity
import org.junit.Assert.assertEquals
import org.junit.Test

class BodyHistoryTest {
    private val first = LocalDate.of(2026, 11, 1)
    private val data = listOf(0L, 1L, 20L).map { first.plusDays(it) to 70.0 }

    @Test fun irregularReadingsKeepTheirCalendarSpacing() {
        assertEquals(.05f, dayFraction(first, first.plusDays(20), first.plusDays(1)), .001f)
        assertEquals(1, nearestReading(data, 12f, 112f, 6f))
        assertEquals(2, nearestReading(data, 60f, 112f, 6f))
    }
    @Test fun tapsAtEdgesStayWithinData() {
        assertEquals(0, nearestReading(data, -1f, 112f, 6f))
        assertEquals(2, nearestReading(data, 113f, 112f, 6f))
        assertEquals(0, nearestReading(data.take(1), 90f, 112f, 6f))
    }

    @Test fun comparisonsUseOnlyObservedCalendarWindows() {
        val twoWeeks = (0L..13L).map { first.plusDays(it) to 71.0 }
        val windows = comparisonWindows(twoWeeks)
        assertEquals(listOf(3, 7, 14), windows.map { it.first })
        assertEquals(listOf(3, 7, 14), windows.map { it.second.size })
        assertEquals(emptyList<Int>(), comparisonWindows(data).map { it.first })
        val gaps = listOf(0L, 17L, 20L).map { first.plusDays(it) to 70.0 }
        assertEquals(listOf(7), comparisonWindows(gaps).map { it.first })
    }

    @Test fun periodsHandleMonthEndsWithoutDuplicatesOrEmptyPages() {
        val end = LocalDate.of(2024, 3, 31)
        val history = listOf(end.minusYears(1), end.minusMonths(1), end.minusDays(30), end).map { it to 70.0 }
        val pages = readingPages(history, 1)
        assertEquals(listOf(2, 1, 1), pages.map { it.size })
        assertEquals(history, pages.reversed().flatten())
        assertEquals(listOf(history), readingPages(history, 0))
        assertEquals(1, readingPages(emptyList(), 1).size)
    }

    @Test fun energyKeepsMissingDatesEmptyAndExcludesActiveCalories() {
        val totals = listOf(1600.0, null, -2.0, 0.0, Double.NaN, 1950.0, 1700.0)
        val days = totals.indices.associate { first.plusDays(it.toLong()) to DailyActivity(null, 300.0, totals[it]) }
        assertEquals(mapOf(first.plusDays(5) to 1950.0), dailyEnergy(days, first.plusDays(1), first.plusDays(5)))
    }
}
