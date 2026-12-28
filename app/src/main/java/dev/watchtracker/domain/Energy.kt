package dev.watchtracker.domain

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.roundToInt

/** One input to the energy score, scored 0 to 100. */
data class EnergyComponent(val name: String, val score: Int, val weight: Double, val detail: String)

/** Where an Energy Score came from: Samsung Health itself, or our estimate from Health Connect data. */
enum class EnergySource { SAMSUNG, ESTIMATE }

data class EnergyScore(
    val date: LocalDate,
    val score: Int,
    val components: List<EnergyComponent>,
    val source: EnergySource = EnergySource.ESTIMATE,
) {
    val label: String
        get() = when {
            score >= 80 -> "Charged"
            score >= 60 -> "Good"
            score >= 40 -> "Fair"
            else -> "Low"
        }
}

/** Changes in measured morning scores. Gaps and source switches break comparisons. */
internal data class EnergyMovement(val gained: Int, val lost: Int, val comparisons: Int)

internal fun energyMovement(scores: List<EnergyScore>): EnergyMovement {
    var gained = 0
    var lost = 0
    var comparisons = 0
    scores.sortedBy { it.date }.zipWithNext { previous, next ->
        if (previous.source == next.source && previous.date.plusDays(1) == next.date) {
            val delta = next.score - previous.score
            if (delta > 0) gained += delta else lost -= delta
            comparisons++
        }
    }
    return EnergyMovement(gained, lost, comparisons)
}

/**
 * A 0 to 100 morning energy score, modelled on Samsung's Energy Score (which Samsung Health keeps
 * to itself and doesn't share to Health Connect). It's a weighted mix of:
 * - Last night's sleep (40%): sleep performance against need, with shortfalls weighted 1.6x.
 * - Sleep consistency (15%): spread of wake times over the last 7 nights.
 * - HRV vs your 30-day baseline (20%), and resting heart rate vs baseline (15%).
 * - Yesterday's load (10%): full marks up to strain 12, falling as strain climbs.
 * Missing inputs are left out and the rest re-weighted, so the score still works without HRV.
 */
object EnergyModel {
    fun forDay(days: List<DayMetrics>, date: LocalDate, zone: ZoneId): EnergyScore? {
        val byDate = days.associateBy { it.date }
        val day = byDate[date] ?: return null
        val history = days.filter { it.date < date && it.date >= date.minusDays(30) }
        val parts = ArrayList<EnergyComponent>()

        day.sleep?.let { s ->
            // Short nights hurt more than proportionally: every point below need costs 1.6.
            val score = (100 - (100 - s.performance) * 1.6).coerceIn(0.0, 100.0).roundToInt()
            parts += EnergyComponent("Sleep", score, 0.40, "${s.performance}% of need")
        }

        val wakes = (0L..6L).mapNotNull { byDate[date.minusDays(it)]?.sleep?.end?.atZone(zone)?.toLocalTime() }
            .map { (it.hour * 60 + it.minute).toDouble() }
        if (wakes.size >= 3) {
            val spread = wakes.stdDev()
            // ±15 min or less is perfect; ±90 min scores zero.
            val score = (100 * (1 - (spread - 15) / 75)).coerceIn(0.0, 100.0).roundToInt()
            parts += EnergyComponent("Consistency", score, 0.15, "Wake time ±${spread.roundToInt()} min")
        }

        val hrvBase = history.mapNotNull { it.hrv }
        if (day.hrv != null && hrvBase.size >= 3) {
            val z = (day.hrv - hrvBase.average()) / maxOf(hrvBase.stdDev(), 4.0)
            parts += EnergyComponent("HRV", zScore(z), 0.20, "${day.hrv.roundToInt()} ms vs ${hrvBase.average().roundToInt()} usual")
        }

        val rhrBase = history.mapNotNull { it.restingHr?.toDouble() }
        if (day.restingHr != null && rhrBase.size >= 3) {
            val z = (rhrBase.average() - day.restingHr) / maxOf(rhrBase.stdDev(), 2.0)
            parts += EnergyComponent("Resting HR", zScore(z), 0.15, "${day.restingHr} bpm vs ${rhrBase.average().roundToInt()} usual")
        }

        byDate[date.minusDays(1)]?.strain?.let { strain ->
            val score = if (strain <= 12) 100 else (100 - (strain - 12) * 11).coerceIn(0.0, 100.0).roundToInt()
            parts += EnergyComponent("Yesterday's load", score, 0.10, "Strain %.1f".format(java.util.Locale.US, strain))
        }

        if (parts.isEmpty() || parts.none { it.name == "Sleep" || it.name == "HRV" || it.name == "Resting HR" }) return null
        val totalWeight = parts.sumOf { it.weight }
        val score = (parts.sumOf { it.score * it.weight } / totalWeight).roundToInt().coerceIn(0, 100)
        return EnergyScore(date, score, parts)
    }

    /** Maps a z-score to 0..100; a usual morning (z = 0) scores 60, since average isn't perfect. */
    private fun zScore(z: Double): Int = (100 / (1 + exp(-1.2 * z - 0.4))).roundToInt().coerceIn(0, 100)
}
