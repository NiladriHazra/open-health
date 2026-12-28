package dev.watchtracker.domain

import java.time.LocalDate
import kotlin.math.roundToInt

internal data class GoalNight(val date: LocalDate, val asleepMinutes: Long, val recovery: Int)

internal data class SleepGoalEstimate(val eligible: Int, val minutes: Int?) {
    companion object {
        const val REQUIRED = 90
        const val WINDOW = 180

        /** A descriptive snapshot. Never change a user's target until they accept it. */
        fun calculate(history: List<GoalNight>, today: LocalDate): SleepGoalEstimate {
            val first = today.minusDays(WINDOW - 1L)
            val nights = history.filter {
                it.date in first..today && it.asleepMinutes in 1L..1440L && it.recovery in 0..100
            }.distinctBy { it.date }.sortedByDescending { it.date }.take(REQUIRED)
            if (nights.size < REQUIRED) return SleepGoalEstimate(nights.size, null)
            val best = nights.sortedByDescending { it.recovery }.take(30).map { it.asleepMinutes }.sorted()
            val median = (best[14] + best[15]) / 2.0
            return SleepGoalEstimate(nights.size, ((median / 15).roundToInt() * 15).coerceIn(360, 600))
        }
    }
}
