package dev.watchtracker.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepGoalTest {
    private val today = LocalDate.of(2026, 10, 12)
    private val nights = List(90) { GoalNight(today.minusDays(it.toLong()), if (it < 30) 474 else 370, 100 - it) }

    @Test fun ignoresDuplicatesBadValuesOutOfWindowAndFutureNights() {
        val short = nights.dropLast(1)
        val rejected = listOf(short.first(), GoalNight(today.plusDays(1), 450, 100),
            GoalNight(today.minusDays(180), 440, 100), GoalNight(today.minusDays(90), 0, 60),
            GoalNight(today.minusDays(91), 450, 101))
        val estimate = SleepGoalEstimate.calculate(short + rejected, today)
        assertEquals(89, estimate.eligible)
        assertNull(estimate.minutes)
    }

    @Test fun usesMedianOfHighestRecoveryNightsAndRoundsToQuarterHour() {
        val outlier = nights.first().copy(asleepMinutes = 1200)
        val result = SleepGoalEstimate.calculate((nights.drop(1) + outlier).reversed(), today)
        assertEquals(480, result.minutes)
    }

    @Test fun matchesBoundsOfManualGoalAndExcludesOlderScores() {
        val extra = GoalNight(today.minusDays(92), 500, 100)
        for ((actual, expected) in listOf(900L to 600, 300L to 360)) {
            val estimate = SleepGoalEstimate.calculate(nights.map { it.copy(asleepMinutes = actual) } + extra, today)
            assertEquals(90, estimate.eligible)
            assertEquals(expected, estimate.minutes)
        }
    }
}
