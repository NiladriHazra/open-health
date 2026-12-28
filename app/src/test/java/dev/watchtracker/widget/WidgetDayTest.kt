package dev.watchtracker.widget

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.domain.EnergySource
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.UserSettings
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetDayTest {
    @Test fun eachWidgetIsReachableInExactlyOneGalleryRow() {
        val shown = dev.watchtracker.ui.screens.WidgetGroup.entries.flatMap { it.rows.flatten() }
        val supported = dev.watchtracker.ui.screens.GalleryWidget.entries
        assertEquals(supported.size, shown.size)
        assertEquals(supported.toSet(), shown.toSet())
    }

    @Test fun onlyPrivateWidgetActionsOpenMealEditors() {
        val alias = "dev.watchtracker.widget.MealShortcut"
        MealWidgetAction.entries.forEach { shortcut ->
            assertEquals(shortcut.name, mealShortcut(alias, shortcut.target)?.name)
            assertNull(mealShortcut("dev.watchtracker.MainActivity", shortcut.target))
            assertNull(mealShortcut(null, shortcut.target))
        }
        assertNull(mealShortcut(alias, "FOOD_UNKNOWN"))
        assertNull(mealShortcut(alias, "NUTRITION"))
    }

    private val date = LocalDate.of(2026, 3, 8)
    private val zone = ZoneId.of("America/New_York")

    @Test fun morningScoresKeepHolesAndSeparateDeviceReadingsFromEstimates() {
        val end = date.minusDays(1).atTime(7, 0).atZone(zone).toInstant()
        val raw = RawHealthData(zone, emptyList(), emptyList(), emptyList(),
            listOf(SleepSession(end.minusSeconds(25000), end, emptyList())), emptyList(),
            emptyList(), emptyList(), emptyMap())
        val days = Scoring.buildDays(raw, UserSettings(), date, 3)
        val estimates = morningHistory(days, date.minusDays(1), zone)
        assertEquals(EnergySource.ESTIMATE, estimates?.source)
        val observed = listOf(days[0].copy(samsungEnergyScore = 73), days[1], days[2].copy(samsungEnergyScore = 83))
        val current = requireNotNull(morningHistory(observed, date, zone))
        assertEquals(EnergySource.SAMSUNG, current.source)
        assertEquals(listOf(null, null, null, null, 73, null, 83), current.week)
        assertNull(current.delta)
        assertNull(morningHistory(observed.dropLast(1), date, zone))
        val stale = WidgetSync.snapshotOf(observed.dropLast(1), date, zone = zone)
        assertNull(stale.morning)
        assertTrue(stale.vitals.all { it.value == null })
        val latest = observed + days[2].copy(date = date.plusDays(1), samsungEnergyScore = 80)
        assertEquals(-3, morningHistory(latest, date.plusDays(1), zone)?.delta)
    }

    @Test fun partialVitalsKeepTheirColumnsAndNarrowTilesPrioritizeAvailableReadings() {
        val items = listOf(VitalSnap("Breath", "rpm", Double.NaN, null, null, 1),
            VitalSnap("HRV", "ms", null, null, null, 0), VitalSnap("Sleep", "h", 7.0, null, null, 1))
        assertEquals(listOf(null, null, 7.0), visibleVitals(items, 320f).map { it.value })
        assertEquals(listOf(items.last()), visibleVitals(items, 82f))
        assertTrue(visibleVitals(emptyList(), 320f).isEmpty())
    }

    @Test fun timelineNeverConnectsAMissingQuarterHourOrInvalidSamples() {
        val a = StressDot(60, .7)
        val b = StressDot(75, 1.4, activity = true)
        val c = StressDot(105, 2.1)
        val line = listOf(c, a, b, StressDot(-1, 2.0), StressDot(90, Double.NaN), StressDot(1440, .5))
        assertEquals(listOf(listOf(a, b), listOf(c)), stressRuns(line))
        assertTrue(stressRuns(emptyList()).isEmpty())
    }

    @Test fun sleepOverlayIsClippedToTodaysWallClockEvenWhenTheClockChanges() {
        val night = date.minusDays(1).atTime(23, 15).atZone(zone).toInstant()
        val wake = date.atTime(7, 30).atZone(zone).toInstant()
        val snapshot = WidgetSnapshot(date, null, null, null, null, null, null, null, 0L,
            sleepStartMillis = night.toEpochMilli(), sleepEndMillis = wake.toEpochMilli())
        assertEquals(0 to 450, sleepToday(snapshot, zone))
        assertNull(sleepToday(snapshot.copy(sleepEndMillis = null), zone))
        assertNull(sleepToday(snapshot.copy(date = date.plusDays(1)), zone))
    }

    @Test fun everyFoodButtonHasItsOwnTargetAndEnoughRoomToTap() {
        assertEquals(listOf("FOOD_IMPORT", "FOOD_CAPTURE", "FOOD_SCAN", "FOOD_DESCRIBE", "FOOD_SEARCH"),
            MealWidgetAction.entries.map { it.target })
        assertFalse(hasMealActions(239f, 170f))
        assertFalse(hasMealActions(350f, 120f))
        assertTrue(hasMealActions(240f, 140f))
    }

    @Test fun calorieWeekUsesLocalDatesAndRetainsMissingAndZeroDays() {
        fun food(offset: Long, kcal: Double) = FoodEntry(name = "Example", kcal = kcal,
            time = date.plusDays(offset).atTime(23, 40).atZone(zone).toInstant())
        val entries = listOf(food(-7, 555.0), food(-6, 250.0), food(-2, 0.0), food(0, 80.0), food(0, 40.0), food(1, 600.0))
        assertEquals(listOf(250.0, null, null, null, 0.0, null, 120.0), nutritionWeek(entries, date, zone).map { it?.kcal })
    }

    @Test fun unmetAndExceededGoalsRequireBothAnActualLogAndAChosenTarget() {
        assertEquals("No logs", goalBalance(null, 80, "g"))
        assertEquals("No logs", goalBalance(Double.NaN, 80, "g"))
        assertEquals("83 g", goalBalance(83.0, 0, "g"))
        assertEquals("3 g over", goalBalance(83.0, 80, "g"))
        assertEquals("7 g left", goalBalance(83.0, 90, "g"))
        assertEquals("Reached", goalBalance(80.0, 80, "g"))
    }
}
