package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class ReportPeriod(val label: String) {
    WEEK("Week"), MONTH("Month"), YEAR("Year");

    fun start(day: LocalDate): LocalDate = when (this) {
        WEEK -> day.minusDays(6)
        MONTH -> day.withDayOfMonth(1)
        YEAR -> day.withDayOfYear(1)
    }

    fun shift(day: LocalDate, amount: Long): LocalDate = when (this) {
        WEEK -> day.plusWeeks(amount)
        MONTH -> day.plusMonths(amount)
        YEAR -> day.plusYears(amount)
    }
}

internal data class ReportDates(val from: LocalDate, val to: LocalDate) {
    val size: Int get() = ChronoUnit.DAYS.between(from, to).toInt() + 1
    val dates: List<LocalDate> get() = List(size) { from.plusDays(it.toLong()) }
}

internal data class RecapWindow(val period: ReportPeriod, val current: ReportDates, val prior: ReportDates)

/** Past periods use whole calendar months/years. Open periods compare the same elapsed dates,
 * with LocalDate clamping the 29th–31st to the last date available in the earlier period. */
internal fun recapWindow(period: ReportPeriod, anchor: LocalDate, today: LocalDate): RecapWindow {
    require(period != ReportPeriod.WEEK)
    val start = period.start(minOf(anchor, today))
    val end = period.shift(start, 1).minusDays(1)
    val through = minOf(end, today)
    val previousEnd = if (through == end) start.minusDays(1) else period.shift(through, -1)
    return RecapWindow(period, ReportDates(start, through), ReportDates(period.shift(start, -1), previousEnd))
}

internal data class RecapPoint(val start: LocalDate, val count: Int, val average: Double?)

internal data class RecapReadings(val range: ReportDates, val readings: Map<LocalDate, Double>) {
    val count = readings.size
    val average = readings.values.takeIf { it.isNotEmpty() }?.average()
    // With scattered samples show the readings and their coverage, without implying a trend.
    val comparable get() = count >= 3 && count * 2 >= range.size
}

internal data class RecapSeries(
    val metric: WeekMetric,
    val current: RecapReadings,
    val prior: RecapReadings,
    val points: List<RecapPoint>,
) {
    val difference: Double? get() {
        if (!current.comparable || !prior.comparable) return null
        return (current.average ?: return null) - (prior.average ?: return null)
    }
}

private val recapMetrics = listOf(WeekMetric.SLEEP, WeekMetric.STEPS, WeekMetric.RECOVERY,
    WeekMetric.RESTING_HR, WeekMetric.HRV, WeekMetric.STRAIN, WeekMetric.STRESS, WeekMetric.CALORIES)

/** Keep the daily values as the source of truth, even when the chart shows monthly means.
 * A month with two readings never gets the same weight as a month with thirty. */
internal fun recapSeries(days: List<DayMetrics>, window: RecapWindow): List<RecapSeries> {
    val byDate = days.associateBy { it.date }
    val dates = window.current.dates
    val earlier = window.prior.dates
    val groups = if (window.period == ReportPeriod.YEAR) dates.groupBy { it.month }.values
        else dates.map { listOf(it) }
    return recapMetrics.mapNotNull { metric ->
        fun readings(range: ReportDates, slots: List<LocalDate>) = RecapReadings(range, buildMap {
            slots.forEach { date ->
                val value = byDate[date]?.let(metric::pick)
                if (value != null && value.isFinite() && value >= 0.0) put(date, value)
            }
        })
        val current = readings(window.current, dates)
        if (current.count == 0) return@mapNotNull null
        val previous = readings(window.prior, earlier)
        RecapSeries(metric, current, previous, groups.map { group ->
            val values = group.mapNotNull { current.readings[it] }
            RecapPoint(group.first(), values.size, values.takeIf { it.isNotEmpty() }?.average())
        })
    }
}

/** Prefer a focus with useful coverage; one isolated reading should not bury a full history. */
internal fun initialRecapMetric(series: List<RecapSeries>, goals: Set<FocusArea>): WeekMetric? {
    val preferred = buildList {
        if (FocusArea.SLEEP in goals) add(WeekMetric.SLEEP)
        if (FocusArea.FITNESS in goals) add(WeekMetric.STEPS)
        if (FocusArea.STRESS in goals) add(WeekMetric.STRESS)
        if (FocusArea.WELLBEING in goals) add(WeekMetric.RECOVERY)
        if (FocusArea.LONGEVITY in goals) add(WeekMetric.RESTING_HR)
    }
    val substantial = series.filter { it.current.comparable }
    val options = substantial.ifEmpty { series }
    return preferred.firstOrNull { focus -> options.any { it.metric == focus } }
        ?: options.maxByOrNull { it.current.count }?.metric
}

internal fun RecapSeries.changeLabel(previous: String): String {
    val diff = difference ?: return when {
        prior.count == 0 -> "No readings for $previous"
        else -> "Too few recorded days to compare"
    }
    if (abs(diff) < metric.same) return "About the same as $previous"
    // Compare the numbers we show. Rounding only their delta can produce a one-minute discrepancy.
    val scale = when (metric) {
        WeekMetric.SLEEP -> 60.0
        WeekMetric.STRESS, WeekMetric.STRAIN, WeekMetric.WORKOUTS -> 10.0
        else -> 1.0
    }
    val displayed = abs((requireNotNull(current.average) * scale).roundToInt() -
        (requireNotNull(prior.average) * scale).roundToInt()) / scale
    if (displayed == 0.0) return "About the same as $previous"
    val amount = when (metric) {
        WeekMetric.RECOVERY -> displayed.roundToInt().let { "$it " + if (it == 1) "point" else "points" }
        WeekMetric.STEPS -> metric.number(displayed)
        else -> metric.full(displayed)
    }
    val direction = when (metric) {
        WeekMetric.SLEEP -> if (diff > 0) "longer" else "shorter"
        WeekMetric.STEPS -> if (diff > 0) "more steps" else "fewer steps"
        else -> if (diff > 0) "higher" else "lower"
    }
    return "$amount $direction than $previous"
}

/** Only use a goal on and after its creation date. Weekly goals aren't daily targets. */
internal fun RecapSeries.goalLine(goals: List<Goal>, days: List<DayMetrics>): String? {
    val kind = when (metric) {
        WeekMetric.STEPS -> GoalMetric.STEPS
        WeekMetric.SLEEP -> GoalMetric.SLEEP_HOURS
        WeekMetric.HRV -> GoalMetric.HRV
        WeekMetric.RESTING_HR -> GoalMetric.RESTING_HR
        WeekMetric.STRAIN -> GoalMetric.STRAIN
        WeekMetric.STRESS -> GoalMetric.STRESS
        WeekMetric.CALORIES -> GoalMetric.ACTIVE_CALORIES
        else -> return null
    }
    val goal = goals.filter { it.metric == kind && it.createdOn <= current.range.to && it.target.isFinite() }
        .maxByOrNull { it.createdOn }
    if (goal == null) {
        if (metric != WeekMetric.SLEEP) return null
        val nights = days.associateBy { it.date }.filterKeys { it in current.readings }
            .values.mapNotNull { it.sleep }.filter { it.need.toMinutes() > 0 }
        if (nights.isEmpty()) return null
        val met = nights.count { it.asleep >= it.need }
        return "Sleep need met on $met of ${nights.size} " + if (nights.size == 1) "night." else "nights."
    }
    val values = current.readings.filterKeys { it >= goal.createdOn }.values
    if (values.isEmpty()) return null
    val met = values.count { if (kind.higherIsBetter) it >= goal.target else it <= goal.target }
    val unit = if (metric == WeekMetric.STEPS) " steps" else ""
    val daysLabel = if (values.size == 1) "day" else "days"
    return "${metric.full(goal.target)}$unit goal · $met of ${values.size} $daysLabel"
}
