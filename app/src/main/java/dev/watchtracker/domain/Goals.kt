package dev.watchtracker.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** What a goal measures. Every metric is computed automatically from watch data. */
enum class GoalMetric(val label: String, val unit: String, val higherIsBetter: Boolean, val weekly: Boolean = false) {
    SLEEP_HOURS("Sleep", "h", true),
    BEDTIME_BY("Bedtime by", "", false),
    STEPS("Steps", "", true),
    WORKOUTS_PER_WEEK("Workouts", "/wk", true, weekly = true),
    ACTIVE_CALORIES("Active calories", "kcal", true),
    RECOVERY_AVG("Avg recovery", "%", true, weekly = true),
    RESTING_HR("Resting HR", "bpm", false),
    HRV("HRV", "ms", true),
    STRESS("Avg stress", "/3", false),
    STRAIN("Daily strain", "", true);

    companion object {
        fun parse(name: String): GoalMetric? = entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
}

/**
 * A target the coach agreed with the user. [target] is in the metric's unit; for [GoalMetric.BEDTIME_BY]
 * it is minutes after 18:00 (so 23:00 = 300, 00:30 = 390) to keep "earlier is better" monotonic.
 */
data class Goal(
    val id: String,
    val title: String,
    val metric: GoalMetric,
    val target: Double,
    val why: String,
    val createdOn: LocalDate,
)

data class GoalProgress(
    val goal: Goal,
    /** Today's value (or this week's, for weekly metrics). */
    val current: Double?,
    val met: Boolean,
    /** 0..1 towards the target for a progress ring. */
    val fraction: Float,
    /** Days the goal was met in the last 7 (daily goals). */
    val daysMet: Int,
    val daysTracked: Int,
)

object Goals {
    fun bedtimeMinutes(time: LocalTime): Double {
        val m = time.hour * 60 + time.minute
        return ((m - 18 * 60 + 24 * 60) % (24 * 60)).toDouble()
    }

    fun bedtimeOf(minutes: Double): LocalTime = LocalTime.of(18, 0).plusMinutes(minutes.roundToInt().toLong())

    private fun daily(metric: GoalMetric, day: DayMetrics, zone: ZoneId): Double? = when (metric) {
        GoalMetric.SLEEP_HOURS -> day.sleep?.asleep?.toMinutes()?.div(60.0)
        GoalMetric.BEDTIME_BY -> day.sleep?.start?.atZone(zone)?.toLocalTime()?.let(::bedtimeMinutes)
        GoalMetric.STEPS -> day.steps?.toDouble()
        GoalMetric.ACTIVE_CALORIES -> day.activeKcal
        GoalMetric.RESTING_HR -> day.restingHr?.toDouble()
        GoalMetric.HRV -> day.hrv
        GoalMetric.STRESS -> day.stress?.average
        GoalMetric.STRAIN -> day.strain
        GoalMetric.WORKOUTS_PER_WEEK -> day.workouts.size.toDouble()
        GoalMetric.RECOVERY_AVG -> day.recovery?.toDouble()
    }

    private fun meets(goal: Goal, value: Double): Boolean =
        if (goal.metric.higherIsBetter) value >= goal.target else value <= goal.target

    fun progress(goal: Goal, days: List<DayMetrics>, date: LocalDate, zone: ZoneId): GoalProgress {
        val byDate = days.associateBy { it.date }
        if (goal.metric.weekly) {
            val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val week = (0..6).mapNotNull { byDate[monday.plusDays(it.toLong())] }.filter { it.date <= date }
            val value = when (goal.metric) {
                GoalMetric.WORKOUTS_PER_WEEK -> week.sumOf { it.workouts.size }.toDouble()
                else -> week.mapNotNull { daily(goal.metric, it, zone) }.takeIf { it.isNotEmpty() }?.average()
            }
            val met = value != null && meets(goal, value)
            return GoalProgress(goal, value, met, fraction(goal, value), if (met) 1 else 0, 1)
        }
        val value = byDate[date]?.let { daily(goal.metric, it, zone) }
        val last7 = (0..6).mapNotNull { byDate[date.minusDays(it.toLong())] }.mapNotNull { daily(goal.metric, it, zone) }
        return GoalProgress(
            goal = goal,
            current = value,
            met = value != null && meets(goal, value),
            fraction = fraction(goal, value),
            daysMet = last7.count { meets(goal, it) },
            daysTracked = last7.size,
        )
    }

    private fun fraction(goal: Goal, value: Double?): Float {
        if (value == null || goal.target == 0.0) return 0f
        return if (goal.metric.higherIsBetter) {
            (value / goal.target).toFloat().coerceIn(0f, 1f)
        } else {
            // Lower is better: full when at/under target, fading as it overshoots by up to 50%.
            (1 - ((value - goal.target) / (goal.target * 0.5)).coerceAtLeast(0.0)).toFloat().coerceIn(0f, 1f)
        }
    }

    /** "8.0 h", "23:00", "10,000" style formatting for a goal value. */
    fun format(metric: GoalMetric, value: Double): String = when (metric) {
        GoalMetric.BEDTIME_BY -> bedtimeOf(value).toString()
        GoalMetric.SLEEP_HOURS -> "%.1f h".format(java.util.Locale.US, value)
        GoalMetric.STEPS, GoalMetric.ACTIVE_CALORIES -> "%,d".format(java.util.Locale.US, value.roundToInt()) + if (metric.unit.isNotEmpty()) " ${metric.unit}" else ""
        GoalMetric.STRESS, GoalMetric.STRAIN -> "%.1f".format(java.util.Locale.US, value) + metric.unit
        else -> "${value.roundToInt()}${if (metric.unit.startsWith("/") || metric.unit == "%") "" else " "}${metric.unit}"
    }
}
