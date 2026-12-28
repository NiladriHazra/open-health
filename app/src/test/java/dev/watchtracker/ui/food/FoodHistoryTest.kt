package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FoodHistoryTest {
    @Test fun onlyAnEmptySevenDayWindowCollapsesAndLoggedZeroCounts() {
        val end = LocalDate.of(2026, 1, 4)
        val zone = ZoneId.of("Asia/Kolkata")
        fun entry(daysAgo: Long) = FoodEntry(
            name = "Sample", kcal = 0.0, time = end.minusDays(daysAgo).atStartOfDay(zone).toInstant(),
        )
        val older = foodHistory(listOf(entry(7)), end, zone)
        assertFalse(hasFoodInTrendWeek(emptyMap(), end))
        assertFalse(hasFoodInTrendWeek(older, end))
        assertTrue(hasFoodInTrendWeek(older, end.minusDays(1)))
        assertTrue(hasFoodInTrendWeek(foodHistory(listOf(entry(6)), end, zone), end))
        assertTrue(hasFoodInTrendWeek(foodHistory(listOf(entry(0)), end, zone), end))
        assertFalse(hasFoodInTrendWeek(foodHistory(listOf(entry(-1)), end.plusDays(1), zone), end))
    }

    @Test fun groupsByLocalDateAndDoesNotFillMissingDays() {
        val date = LocalDate.of(2026, 10, 2)
        val zone = ZoneId.of("Asia/Kolkata")
        val food = FoodEntry(time = Instant.parse("2026-10-01T20:00:00Z"), name = "Example", kcal = 120.0)
        fun daysAgo(n: Long) = food.copy(time = date.minusDays(n).atStartOfDay(zone).toInstant())
        val result = foodHistory(listOf(food, daysAgo(0), daysAgo(89), daysAgo(90), daysAgo(-1)), date, zone)
        assertEquals(setOf(date, date.minusDays(89)), result.keys)
        assertEquals(240.0, result.getValue(date).kcal, 0.001)
    }
}
