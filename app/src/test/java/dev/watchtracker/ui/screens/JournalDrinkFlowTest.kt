package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class JournalDrinkFlowTest {
    @Test fun changingTheIntentRetainsThePresetAndClearsStaleComparisons() {
        val start = DrinkOptions(1.5, night = true, pinned = true, defaultAmount = 0.0)
        val limit = start.tracking(TrackingIntent.LIMIT, 2.0)
        assertEquals(TrackingIntent.LIMIT, limit.intent)
        assertEquals(false, limit.overAlcoholLimit(2.0))
        assertEquals(true, limit.overAlcoholLimit(2.5))
        val target = limit.tracking(TrackingIntent.TARGET, 1.0)
        assertNull(target.overAlcoholLimit(2.5))
        assertEquals(1.0, target.alcoholTarget)
        assertEquals(start, target.tracking(TrackingIntent.NONE, 1.0))
    }

    @Test fun aZeroLimitIsNotAnUntrackedDay() {
        val option = DrinkOptions(1.0).tracking(TrackingIntent.LIMIT, 0.0)
        assertEquals(TrackingIntent.LIMIT, option.intent)
        assertEquals(true, option.overAlcoholLimit(0.5))
        assertEquals(false, option.overAlcoholLimit(0.0))
    }

    @Test fun aDecimalRoundingErrorDoesNotReportAnOverage() {
        assertEquals("left", intakeComparison(0.1 + 0.2, 0.3, true))
        assertEquals("over limit", intakeComparison(2.5, 2.0, true))
        assertEquals("above target", intakeComparison(2.5, 2.0, false))
        assertEquals("below target", intakeComparison(1.5, 2.0, false))
    }

    @Test fun newLimitStartsBlankButPreviouslySavedZeroStaysVisible() {
        assertEquals("", drinkEditorText(0.0, true))
        assertEquals("0", drinkEditorText(0.0, false))
        assertEquals("2", drinkEditorText(2.0, true))
        assertEquals("1.5", drinkEditorText(1.5, false))
    }

    @Test fun wheelIndicesRespectTwelveHourAndTwentyFourHourClocks() {
        assertEquals(LocalTime.MIDNIGHT, drinkTime(11, 0, false, false))
        assertEquals(LocalTime.NOON, drinkTime(11, 0, true, false))
        assertEquals(LocalTime.of(13, 17), drinkTime(0, 17, true, false))
        assertEquals(LocalTime.of(23, 59), drinkTime(23, 59, false, true))
        assertEquals(LocalTime.of(0, 1), drinkTime(0, 1, true, true))
    }
}
