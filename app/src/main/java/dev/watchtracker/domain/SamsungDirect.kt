package dev.watchtracker.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * What Samsung Health shares only through its own Data SDK, one entry per local date. Everything
 * else Samsung Health measures already reaches us through Health Connect, so it is never read
 * twice: these are the extras Health Connect has no record type or field for.
 */
data class SamsungDay(
    val date: LocalDate,
    /** Samsung's morning Energy Score, 0 to 100. */
    val energyScore: Int? = null,
    /** Samsung's sleep score for the night that ended on [date], 0 to 100. */
    val sleepScore: Int? = null,
    /** Average skin temperature during that night, in degrees Celsius (absolute, not a delta). */
    val skinTempC: Double? = null,
    /** Bedtime and wake time goals set in Samsung Health, as of [date]. */
    val bedtimeGoal: LocalTime? = null,
    val wakeGoal: LocalTime? = null,
) {
    val isEmpty: Boolean
        get() = energyScore == null && sleepScore == null && skinTempC == null && bedtimeGoal == null && wakeGoal == null
}

data class SamsungDirectData(
    val days: Map<LocalDate, SamsungDay> = emptyMap(),
    val syncedAt: Instant? = null,
    /** Body composition measurements, oldest first; rare, so kept whole rather than windowed. */
    val body: List<SamsungBody> = emptyList(),
) {
    fun window(from: LocalDate, to: LocalDate): SamsungDirectData =
        copy(days = days.filterKeys { !it.isBefore(from) && !it.isAfter(to) })

    /** The latest goals, from the most recent day that has them. */
    val latestGoals: Pair<LocalTime, LocalTime>?
        get() = days.values.filter { it.bedtimeGoal != null && it.wakeGoal != null }.maxByOrNull { it.date }
            ?.let { it.bedtimeGoal!! to it.wakeGoal!! }
}

/**
 * One body composition measurement from Samsung Health, as the watch's BIA sensor (or a Samsung
 * scale) recorded it. Health Connect only carries weight and body fat; the rest is Samsung-only.
 * Masses in kg, BMR in kcal a day.
 */
data class SamsungBody(
    val time: Instant,
    val weightKg: Double? = null,
    val fatPct: Double? = null,
    val fatKg: Double? = null,
    val skeletalMuscleKg: Double? = null,
    val waterKg: Double? = null,
    val fatFreeKg: Double? = null,
    val bmrKcal: Double? = null,
) {
    val isEmpty: Boolean
        get() = weightKg == null && fatPct == null && fatKg == null && skeletalMuscleKg == null && waterKg == null && fatFreeKg == null && bmrKcal == null
}

/** Rules for combining Samsung's direct values with what we compute from Health Connect. */
object SamsungMerge {
    /** Nights of history needed before a skin temperature deviation is meaningful. */
    const val MIN_BASELINE_NIGHTS = 3
    private const val BASELINE_NIGHTS = 30L

    /**
     * Turns Samsung's absolute nightly skin temperature into a deviation from the wearer's own
     * baseline (median of up to 30 earlier nights), the same shape Health Connect's skin
     * temperature record gives us, so recovery and cycle insights can use either.
     */
    fun skinTempDeltas(days: Map<LocalDate, SamsungDay>): Map<LocalDate, Double> {
        val nights = days.values.mapNotNull { d -> d.skinTempC?.takeIf { it in 25.0..42.0 }?.let { d.date to it } }.sortedBy { it.first }
        return nights.mapNotNull { (date, temp) ->
            val history = nights.filter { it.first < date && !it.first.isBefore(date.minusDays(BASELINE_NIGHTS)) }.map { it.second }
            if (history.size < MIN_BASELINE_NIGHTS) null else date to (temp - median(history))
        }.toMap()
    }

    /**
     * Keep direct scores independent of which temperature source the user selected.
     * When enabled, Samsung temperature fills only missing nights.
     */
    fun apply(days: List<DayMetrics>, samsung: SamsungDirectData, includeTemperature: Boolean = true): List<DayMetrics> {
        if (samsung.days.isEmpty()) return days
        val deltas = if (includeTemperature) skinTempDeltas(samsung.days) else emptyMap()
        return days.map { day ->
            val s = samsung.days[day.date]
            day.copy(
                samsungEnergyScore = s?.energyScore?.takeIf { it in 0..100 },
                samsungSleepScore = s?.sleepScore?.takeIf { it in 0..100 },
                skinTempDeltaC = day.skinTempDeltaC ?: deltas[day.date],
            )
        }
    }

    /** Samsung's own Energy Score wins when it exists for [date]; our estimate fills the gaps. */
    fun energy(ours: EnergyScore?, days: List<DayMetrics>, date: LocalDate): EnergyScore? {
        val samsung = days.firstOrNull { it.date == date }?.samsungEnergyScore ?: return ours
        return EnergyScore(date, samsung, ours?.components.orEmpty(), EnergySource.SAMSUNG)
    }

    private fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }
}
