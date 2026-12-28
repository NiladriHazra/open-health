package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.DayMetrics
import java.time.LocalDate
import kotlin.math.abs

/** The four phases as the cycle screens show them: ovulation gets its own band. */
enum class CycleBand(val label: String) { PERIOD("Period"), FOLLICULAR("Follicular"), OVULATORY("Ovulatory"), LUTEAL("Luteal") }

fun CyclePhase.band(): CycleBand = when (this) {
    CyclePhase.MENSTRUAL -> CycleBand.PERIOD
    CyclePhase.FOLLICULAR -> CycleBand.FOLLICULAR
    CyclePhase.FERTILE -> CycleBand.OVULATORY
    CyclePhase.LUTEAL -> CycleBand.LUTEAL
}

/** A metric's daily distance from the user's own baseline, as drawn on the cycle trend charts. */
enum class DeviationMetric(val label: String, val unit: String, val decimals: Int, val within: Double) {
    TEMPERATURE("Temperature Deviation", "°C", 1, 0.4),
    HRV("HRV Deviation", "ms", 1, 12.0),
    RHR("RHR Deviation", "bpm", 1, 4.0),
    RECOVERY("Recovery Deviation", "%", 0, 20.0),
}

data class DeviationPoint(
    val date: LocalDate,
    /** Raw distance from the baseline that day. */
    val actual: Double,
    /** Centred 5-day average, the line the chart draws. */
    val smooth: Double,
    val band: CycleBand?,
)

data class DeviationSeries(val metric: DeviationMetric, val points: List<DeviationPoint>) {
    val latest: DeviationPoint? get() = points.lastOrNull()

    /** "Within baseline", "Above baseline" or "Below baseline" for a point. */
    fun status(p: DeviationPoint): String = when {
        abs(p.smooth) < metric.within -> "Within baseline"
        p.smooth > 0 -> "Above baseline"
        else -> "Below baseline"
    }
}

/** Per-phase averages for the current cycle, for the "Cycle Analysis" table. */
data class PhaseRow(val band: CycleBand, val average: Double, val maxDeviation: Double)

object CycleTrends {
    private const val BASELINE_DAYS = 30
    private const val MIN_BASELINE = 7

    /**
     * Phase of every day in [from]..[to]: logged history first, then this cycle, then the
     * forecast. Null where nothing is known (before the first logged period).
     */
    fun timeline(data: CycleData, outlook: CycleOutlook, forecast: List<ForecastCycle>, from: LocalDate, to: LocalDate): Map<LocalDate, CycleBand> {
        val out = HashMap<LocalDate, CycleBand>()
        val periods = outlook.periods
        var d = from
        while (!d.isAfter(to)) {
            val band = if (!d.isAfter(outlook.today)) {
                CycleMath.phaseOf(d, periods, outlook.stats, data, outlook.today)?.band()
            } else {
                when (CycleMath.dayMark(d, outlook, forecast)) {
                    DayMark.PERIOD, DayMark.PREDICTED_PERIOD -> CycleBand.PERIOD
                    DayMark.FERTILE, DayMark.OVULATION -> CycleBand.OVULATORY
                    DayMark.NONE -> {
                        // Between forecast windows: after this cycle's ovulation it's luteal, else follicular.
                        val ov = (listOfNotNull(outlook.ovulation) + forecast.map { it.ovulation }).filter { !it.isAfter(d) }.maxOrNull()
                        val start = (listOfNotNull(outlook.cycleStart) + forecast.map { it.start }).filter { !it.isAfter(d) }.maxOrNull()
                        when {
                            start == null -> null
                            ov != null && ov.isAfter(start) -> CycleBand.LUTEAL
                            else -> CycleBand.FOLLICULAR
                        }
                    }
                }
            }
            if (band != null) out[d] = band
            d = d.plusDays(1)
        }
        return out
    }

    fun series(metric: DeviationMetric, days: List<DayMetrics>, phases: Map<LocalDate, CycleBand>): DeviationSeries {
        val sorted = days.sortedBy { it.date }
        val raw = sorted.mapNotNull { d -> value(metric, d)?.let { d.date to it } }
        val deviations = raw.mapIndexedNotNull { i, (date, v) ->
            if (metric == DeviationMetric.TEMPERATURE) return@mapIndexedNotNull date to v // already a deviation
            val history = raw.subList(maxOf(0, i - BASELINE_DAYS), i).map { it.second }
            if (history.size < MIN_BASELINE) null else date to (v - median(history))
        }
        val points = deviations.mapIndexed { i, (date, dev) ->
            val window = deviations.subList(maxOf(0, i - 2), minOf(deviations.size, i + 3)).map { it.second }
            DeviationPoint(date, dev, window.average(), phases[date])
        }
        return DeviationSeries(metric, points)
    }

    /** Averages and the largest swing per phase since [since]. */
    fun analysis(series: DeviationSeries, since: LocalDate): List<PhaseRow> =
        series.points.filter { !it.date.isBefore(since) && it.band != null }
            .groupBy { it.band!! }
            .map { (band, pts) -> PhaseRow(band, pts.map { it.smooth }.average(), pts.maxBy { abs(it.actual) }.actual) }
            .sortedBy { it.band.ordinal }

    private fun value(metric: DeviationMetric, d: DayMetrics): Double? = when (metric) {
        DeviationMetric.TEMPERATURE -> d.skinTempDeltaC
        DeviationMetric.HRV -> d.hrv
        DeviationMetric.RHR -> d.restingHr?.takeIf { !d.restingHrEstimated }?.toDouble()
        DeviationMetric.RECOVERY -> d.recovery?.toDouble()
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Clinical reference ranges (FIGO 2018) for the summary tags. */
    fun periodLengthOk(days: Int) = days in 2..8
    fun cycleLengthOk(days: Int) = days in 24..38
}
