package dev.watchtracker.ui.screens

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.StressSummary
import dev.watchtracker.ui.components.CalendarMetric
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HomeShareTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 18)
    private val day = DayMetrics(date, 69, null, 10.5, emptyList(), null, null, false, null, null, null,
        null, null, null, null, emptyList(), emptyList())
    private val meal = FoodEntry(time = Instant.parse("2026-12-17T18:30:00Z"), name = "Private label",
        kcal = 238.0, protein = 12.0, fat = 6.0, barcode = "private-code", photo = "private-photo")

    @Test fun onlyLocalDayAggregateValuesAppear() {
        val meals = listOf(meal, meal.copy(time = meal.time.minusSeconds(1)), meal.copy(time = meal.time.plusSeconds(86400)))
        val metrics = shareSections(day, meals, zone).getValue("Nutrition")
        assertEquals("238", metrics.single { it.label == "Calories" }.value)
        assertFalse(metrics.toString().contains("private", ignoreCase = true))
        assertFalse(shareSections(day, emptyList(), zone).containsKey("Nutrition"))
    }

    @Test fun changingPresentationCannotRestorePrivateValues() {
        val list = shareSections(day, listOf(meal), zone).getValue("Nutrition")
        val choices = ShareChoices(false, date = false, hidden = setOf("Fat", "Protein"))
        val filtered = choices.copy(dark = true, vertical = true).snapshot("Nutrition", date, list)
        assertNull(filtered.date)
        assertEquals(listOf("Calories", "Carbs"), filtered.fields.map { it.label })
        assertTrue(filtered.dark && filtered.vertical)
        assertEquals(4, list.size)
    }

    @Test fun hiddenReadingsStayHiddenIfOtherReadingsDisappear() {
        val overview = shareSections(day.copy(strain = null), emptyList(), zone).getValue("Overview")
        assertTrue(ShareChoices(true, hidden = setOf("Recovery")).snapshot("Overview", date, overview).fields.isEmpty())
    }

    @Test fun calendarDistinguishesMissingAndMeasuredStressAndClampsOverflows() {
        assertNull(CalendarMetric.STRESS.fraction(day))
        val baseline = StressSummary(emptyList(), 0.0, emptyMap(), null)
        assertEquals(0f, CalendarMetric.STRESS.fraction(day.copy(stress = baseline)))
        assertEquals(.5f, CalendarMetric.STRESS.fraction(day.copy(stress = baseline.copy(average = 1.5))))
        assertEquals(1f, CalendarMetric.STRESS.fraction(day.copy(stress = baseline.copy(average = 4.0))))
        assertEquals(.69f, CalendarMetric.RECOVERY.fraction(day))
    }
}
