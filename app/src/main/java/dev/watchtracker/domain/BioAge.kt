package dev.watchtracker.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** How one habit or measure moves biological age, in years (negative is younger). */
data class AgeFactor(
    val name: String,
    val years: Double,
    /** The user's value, formatted ("48 ml/kg/min", "7.4 h"). */
    val value: String,
    /** What "typical" means for this factor at the user's age. */
    val reference: String,
    /** True when the value is an estimate (e.g. VO2 max from resting heart rate). */
    val estimated: Boolean = false,
)

enum class Confidence(val label: String) { LOW("Low"), MEDIUM("Medium"), HIGH("High") }

data class BioAge(
    val chronological: Int,
    val biological: Double,
    /** Factors sorted by impact, largest first. */
    val factors: List<AgeFactor>,
    val confidence: Confidence,
    /**
     * Years of biological age gained per calendar year, from the last 30 days versus the 30
     * before (1.0 is ageing normally, below 1 is slowing down). Null without 60 days of data.
     */
    val paceOfAging: Double?,
) {
    val delta: Double get() = biological - chronological
}

/**
 * A transparent biological-age estimate: each factor is
 * compared with population norms for the user's age and converted into years using effect sizes
 * from large cohort studies on mortality. It is an educational estimate, not a clinical test.
 *
 * Factors (each capped so no single one dominates):
 * - Cardiorespiratory fitness: VO2 max vs an age norm (about 0.45 years per ml/kg/min). Without a
 *   measured VO2 max it's estimated as 15.3 × max HR ÷ resting HR (Uth et al.), at reduced weight.
 * - Resting heart rate vs 62 bpm (about 0.25 years per bpm); skipped when it already drove the
 *   VO2 max estimate.
 * - HRV (RMSSD) vs an age-adjusted norm.
 * - Sleep duration: 7 to 9 hours is neutral; less or more adds years.
 * - Sleep regularity: the spread of sleep midpoints.
 * - Daily steps vs 8,000.
 * - Body fat percentage vs a healthy band.
 */
object BioAgeModel {
    const val WINDOW_DAYS = 30
    private const val PACE_SHRINK = 0.1

    fun estimate(days: List<DayMetrics>, raw: RawHealthData, age: Int): BioAge? {
        val sorted = days.sortedBy { it.date }
        val recent = sorted.takeLast(WINDOW_DAYS)
        val current = factors(recent, raw, age, recent.lastOrNull()?.date) ?: return null
        val prior = sorted.dropLast(WINDOW_DAYS).takeLast(WINDOW_DAYS)
        val pace = if (prior.size >= WINDOW_DAYS / 2) {
            factors(prior, raw, age, prior.last().date)?.let { before ->
                // Raw pace is 1 + Δbio × 365/30; one month is noisy, so it's shrunk 90% toward 1.
                val change = current.sumOf { it.years } - before.sumOf { it.years }
                (1 + change * 365.0 / WINDOW_DAYS * PACE_SHRINK).coerceIn(0.0, 3.0)
            }
        } else {
            null
        }
        val biological = (age + current.sumOf { it.years }).coerceIn(age - 15.0, age + 15.0)
        val nights = recent.count { it.sleep != null }
        val confidence = when {
            current.size >= 5 && nights >= 14 -> Confidence.HIGH
            current.size >= 3 && nights >= 7 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
        return BioAge(age, biological, current.sortedByDescending { abs(it.years) }, confidence, pace)
    }

    /** VO2 max an average adult of [age] reaches (sexes averaged), ml/kg/min. */
    fun vo2Norm(age: Int): Double = 50.0 - 0.35 * (age - 20)

    /** Typical overnight RMSSD for [age], ms. */
    fun hrvNorm(age: Int): Double = 55.0 * exp(-0.017 * (age - 20))

    private fun factors(days: List<DayMetrics>, raw: RawHealthData, age: Int, end: LocalDate?): List<AgeFactor>? {
        if (days.isEmpty() || end == null) return null
        val zone = raw.zone
        val from = days.first().date
        val out = ArrayList<AgeFactor>()

        val rhr = days.mapNotNull { it.restingHr?.toDouble() }.averageOrNull()
        val measuredVo2 = raw.vo2max
            .filter { it.time.atZone(zone).toLocalDate().let { d -> d >= from.minusDays(90) && d <= end } }
            .maxByOrNull { it.time }?.value
        val maxHr = 208 - 0.7 * age
        val vo2 = measuredVo2 ?: rhr?.let { 15.3 * maxHr / it }
        if (vo2 != null) {
            val diff = vo2 - vo2Norm(age)
            val weight = if (measuredVo2 != null) 1.0 else 0.6
            out += AgeFactor(
                name = "Cardio fitness",
                years = (-0.45 * diff * weight).coerceIn(-8.0, 8.0),
                value = "${vo2.roundToInt()} ml/kg/min",
                reference = "Typical at $age: ${vo2Norm(age).roundToInt()}",
                estimated = measuredVo2 == null,
            )
        }
        if (rhr != null && measuredVo2 != null) {
            out += AgeFactor("Resting heart rate", (0.25 * (rhr - 62)).coerceIn(-4.0, 5.0), "${rhr.roundToInt()} bpm", "Typical: 62 bpm")
        }

        days.mapNotNull { it.hrv }.averageOrNull()?.let { hrv ->
            val ratio = ln(hrv / hrvNorm(age))
            out += AgeFactor("Heart rate variability", (-2.5 * ratio).coerceIn(-4.0, 4.0), "${hrv.roundToInt()} ms", "Typical at $age: ${hrvNorm(age).roundToInt()} ms")
        }

        val asleep = days.mapNotNull { it.sleep?.asleep?.toMinutes()?.div(60.0) }
        if (asleep.size >= 3) {
            val hours = asleep.average()
            val years = when {
                hours < 7 -> (7 - hours) * 0.75
                hours > 9 -> (hours - 9) * 0.5
                else -> -0.5
            }.coerceIn(-0.5, 4.0)
            out += AgeFactor("Sleep duration", years, "%.1f h".format(java.util.Locale.US, hours), "Best: 7 to 9 h")
        }

        val midpoints = days.mapNotNull { d ->
            d.sleep?.let { s ->
                val mid = s.start.plusSeconds(java.time.Duration.between(s.start, s.end).seconds / 2).atZone(zone).toLocalTime()
                // Minutes from 18:00 so midnight-crossing midpoints stay continuous.
                ((mid.hour * 60 + mid.minute - 18 * 60 + 1440) % 1440).toDouble()
            }
        }
        if (midpoints.size >= 5) {
            val spread = midpoints.stdDev()
            val years = when {
                spread < 30 -> -1.0
                spread < 60 -> 0.0
                else -> ((spread - 60) / 30).coerceAtMost(3.0)
            }
            out += AgeFactor("Sleep regularity", years, "±${spread.roundToInt()} min", "Best: within ±30 min")
        }

        days.mapNotNull { it.steps?.toDouble() }.filter { it > 0 }.takeIf { it.size >= 3 }?.average()?.let { steps ->
            val thousands = (steps - 8000) / 1000
            val years = if (thousands >= 0) (-0.3 * thousands).coerceAtLeast(-3.0) else (-0.5 * thousands).coerceAtMost(4.0)
            out += AgeFactor("Daily steps", years, "%,d".format(java.util.Locale.US, steps.roundToInt()), "Baseline: 8,000")
        }

        raw.bodyFatPct.filter { it.time.atZone(zone).toLocalDate() <= end }.maxByOrNull { it.time }?.value?.let { fat ->
            val years = when {
                fat > 25 -> ((fat - 25) * 0.3).coerceAtMost(4.0)
                fat < 8 -> 1.0
                else -> 0.0
            }
            out += AgeFactor("Body fat", years, "%.1f%%".format(java.util.Locale.US, fat), "Healthy: 8 to 25%")
        }

        return out.takeIf { it.isNotEmpty() }
    }
}
