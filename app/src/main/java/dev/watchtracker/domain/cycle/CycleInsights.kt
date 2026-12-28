package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.DayMetrics
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

enum class CycleMetric(val label: String, val unit: String) {
    RECOVERY("Recovery", "%"),
    HRV("HRV", "ms"),
    RESTING_HR("Resting heart rate", "bpm"),
    SKIN_TEMP("Skin temperature", "°C"),
}

/** One metric averaged per phase over the user's history. */
data class PhaseComparison(
    val metric: CycleMetric,
    val means: Map<CyclePhase, Double>,
    val days: Map<CyclePhase, Int>,
) {
    /** Luteal minus follicular; null until both phases have [CycleInsights.MIN_DAYS] days. */
    val lutealShift: Double?
        get() {
            val f = means[CyclePhase.FOLLICULAR] ?: return null
            val l = means[CyclePhase.LUTEAL] ?: return null
            if ((days[CyclePhase.FOLLICULAR] ?: 0) < CycleInsights.MIN_DAYS || (days[CyclePhase.LUTEAL] ?: 0) < CycleInsights.MIN_DAYS) return null
            return l - f
        }
}

/**
 * How recovery, HRV, resting heart rate and skin temperature move with the cycle. In ovulatory
 * cycles progesterone after ovulation typically raises resting heart rate by 1 to 3 bpm and skin
 * temperature by 0.3 to 0.5 °C, and lowers HRV (e.g. Shilaih et al. 2018, Goodale et al. 2019),
 * so the luteal versus follicular difference is the headline.
 */
object CycleInsights {
    const val MIN_DAYS = 4

    fun compare(days: List<DayMetrics>, data: CycleData, today: LocalDate): List<PhaseComparison> {
        val periods = CycleMath.periods(data, today)
        if (periods.isEmpty()) return emptyList()
        val stats = CycleMath.stats(periods)
        val phased = days.mapNotNull { d -> CycleMath.phaseOf(d.date, periods, stats, data, today)?.let { it to d } }
        return CycleMetric.entries.mapNotNull { metric ->
            val byPhase = phased.mapNotNull { (phase, d) -> value(metric, d)?.let { phase to it } }.groupBy({ it.first }, { it.second })
            if (byPhase.isEmpty()) null
            else PhaseComparison(metric, byPhase.mapValues { it.value.average() }, byPhase.mapValues { it.value.size })
        }
    }

    private fun value(metric: CycleMetric, d: DayMetrics): Double? = when (metric) {
        CycleMetric.RECOVERY -> d.recovery?.toDouble()
        CycleMetric.HRV -> d.hrv
        CycleMetric.RESTING_HR -> d.restingHr?.takeIf { !d.restingHrEstimated }?.toDouble()
        CycleMetric.SKIN_TEMP -> d.skinTempDeltaC
    }

    /** A plain-language line for [c], or null while there isn't enough data. */
    fun describe(c: PhaseComparison): String? {
        val shift = c.lutealShift ?: return null
        val f = c.means.getValue(CyclePhase.FOLLICULAR)
        return when (c.metric) {
            CycleMetric.RESTING_HR -> if (abs(shift) < 0.5) "Resting HR steady across your cycle"
            else "Resting HR ${fmt(abs(shift), 1)} bpm ${if (shift > 0) "higher" else "lower"} after ovulation"

            CycleMetric.HRV -> {
                val pct = if (f > 0) shift / f * 100 else 0.0
                if (abs(pct) < 3) "HRV steady across your cycle"
                else "HRV ${fmt(abs(pct), 0)}% ${if (pct < 0) "lower" else "higher"} after ovulation"
            }

            CycleMetric.SKIN_TEMP -> if (abs(shift) < 0.1) "Skin temperature steady across your cycle"
            else "Skin ${fmt(abs(shift), 2)} °C ${if (shift > 0) "warmer" else "cooler"} after ovulation"

            CycleMetric.RECOVERY -> "Recovery ${fmt(f, 0)}% before, ${fmt(c.means.getValue(CyclePhase.LUTEAL), 0)}% after ovulation"
        }
    }

    private fun fmt(v: Double, decimals: Int) = String.format(Locale.US, "%.${decimals}f", v)
}
