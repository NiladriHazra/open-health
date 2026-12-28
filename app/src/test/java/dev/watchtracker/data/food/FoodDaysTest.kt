package dev.watchtracker.data.food

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class FoodDaysTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 10, 10)
    private fun at(date: LocalDate, h: Int, m: Int) = date.atTime(h, m).atZone(zone).toInstant()

    @Test fun neverShiftsPastToday() {
        assertEquals(today.minusDays(1), FoodDays.shift(today, -1, today))
        assertNull(FoodDays.shift(today, 1, today))
        assertEquals(today, FoodDays.shift(today.minusDays(1), 1, today))
    }

    @Test fun sumsCaloriesPerDay() {
        val e = listOf(
            FoodEntry(time = at(today, 8, 0), name = "Oats", kcal = 300.0),
            FoodEntry(time = at(today, 13, 0), name = "Dal", kcal = 250.0),
            FoodEntry(time = at(today.minusDays(1), 20, 0), name = "Rice", kcal = 400.0),
        )
        val byDay = FoodDays.kcalByDay(e, zone)
        assertEquals(550.0, byDay[today]!!, 1e-9)
        assertEquals(400.0, byDay[today.minusDays(1)]!!, 1e-9)
        assertNull(byDay[today.minusDays(2)])
    }

    @Test fun readsMealTimes() {
        assertNull(FoodDays.timeRange(emptyList(), zone))
        assertEquals("8:30 am", FoodDays.timeRange(listOf(at(today, 8, 30), at(today, 8, 30)), zone))
        assertEquals("12:40 to 1:15 pm", FoodDays.timeRange(listOf(at(today, 13, 15), at(today, 12, 40)), zone))
        assertEquals("11:50 am to 12:20 pm", FoodDays.timeRange(listOf(at(today, 11, 50), at(today, 12, 20)), zone))
    }

    @Test fun suggestsTheMealForNowOnlyTodayAndOnlyWhenEmpty() {
        assertEquals(Meal.LUNCH, FoodDays.suggestedMeal(today, today, LocalTime.of(13, 0), emptySet()))
        assertNull(FoodDays.suggestedMeal(today, today, LocalTime.of(13, 0), setOf(Meal.LUNCH)))
        assertNull(FoodDays.suggestedMeal(today.minusDays(1), today, LocalTime.of(13, 0), emptySet()))
    }

    @Test fun recentSkipsWhatIsAlreadyLogged() {
        val recent = listOf(FoodEntry(name = "Dal", kcal = 1.0), FoodEntry(name = "Roti", kcal = 1.0))
        val offered = FoodDays.recentToOffer(recent, listOf(FoodEntry(name = "dal", kcal = 2.0)))
        assertEquals(listOf("Roti"), offered.map { it.name })
    }
}
