package dev.watchtracker.domain

import java.time.LocalDate
import kotlin.math.roundToInt

/** A starting value to review, never a substitute for a missing record. */
internal fun recentRestingRate(days: List<DayMetrics>, today: LocalDate): Int? {
    val range = today.minusDays(29)..today
    val readings = days.filter { it.date in range && !it.restingHrEstimated }
        .mapNotNull { it.restingHr }.filter { it in 25..210 }.sorted()
    if (readings.isEmpty()) return null
    return ((readings[(readings.size - 1) / 2] + readings[readings.size / 2]) * .5).roundToInt()
}

enum class ZoneMethod { MAX_HR, RESERVE, THRESHOLD, MANUAL }

/** Saved inputs for each method. Never infer a threshold or resting rate from age. */
data class ZonePreferences(
    val method: ZoneMethod = ZoneMethod.MAX_HR,
    val resting: Int = 0,
    val threshold: Int = 0,
    val cycling: Boolean = false,
    val manual: List<Int> = emptyList(),
) {
    /** An invalid edit stays in the editor. A changed profile can invalidate a saved plan. */
    fun resolve(maximum: Int): HeartZones? {
        if (maximum < 10) return null
        val starts = when (method) {
            ZoneMethod.MAX_HR -> return HeartZones.maximum(maximum)
            ZoneMethod.RESERVE -> {
                if (resting !in 25..(maximum - 10)) return null
                (5..9).map { resting + ((maximum - resting) * it + 9) / 10 }
            }
            ZoneMethod.THRESHOLD -> {
                if (threshold !in 40..maximum) return null
                // Friel run/bike boundaries. Combine 5a–5c. Keep the app's below-50%-max
                // floor so passive readings outside a workout don't count as exercise.
                val percentages = if (cycling) listOf(81, 90, 94, 100) else listOf(85, 90, 95, 100)
                listOf((maximum + 1) / 2) + percentages.map { (threshold * it + 99) / 100 }
            }
            ZoneMethod.MANUAL -> manual.toList()
        }
        if (starts.size != 5 || starts.first() < 25 || starts.last() > maximum ||
            !starts.zipWithNext().all { (a, b) -> a < b }) return null
        return HeartZones(maximum, method, starts)
    }
}

/** Inclusive first BPM of zones 1–5. Reuse one scale for all days, intervals and route segments. */
data class HeartZones internal constructor(
    val maximum: Int,
    val method: ZoneMethod,
    val starts: List<Int>,
) {
    fun index(bpm: Int): Int? {
        for (i in starts.indices.reversed()) if (bpm >= starts[i]) return i
        return null
    }

    companion object {
        // Round each lower bound up once. Floating point subtraction otherwise puts
        // exact boundaries like 120/200 in the preceding zone.
        fun maximum(bpm: Int) = HeartZones(bpm, ZoneMethod.MAX_HR, (5..9).map { (bpm * it + 9) / 10 })
    }
}
