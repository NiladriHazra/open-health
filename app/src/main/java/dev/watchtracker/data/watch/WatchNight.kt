package dev.watchtracker.data.watch

import java.time.Instant
import kotlin.math.roundToInt

/** What the watch's own windows add to one night. Each field is null when the night didn't have it. */
data class WatchNightExtras(
    /** Mean of the windows' SDNN, ms. */
    val sdnn: Double?,
    /** Mean of the windows' pNN50, percent. */
    val pnn50: Double?,
    /** Mean NN interval, ms. */
    val meanNn: Double?,
    /** Lowest five-minute average heart rate. */
    val lowestHr5: Double?,
    val rmssdSeries: List<Pair<Instant, Double>>,
    val skinSeries: List<Pair<Instant, Double>>,
    val movementSeries: List<Pair<Instant, Double>>,
    /** Minutes with wrist movement while in bed, from the accelerometer. */
    val restlessMinutes: Int?,
    /** Share of covered minutes that were completely still, 0..1. */
    val stillShare: Double?,
)

/** Still time across the waking part of a day. */
data class StillDay(
    val stillMinutes: Int,
    val coveredMinutes: Int,
    /** Longest unbroken run of still windows, minutes. */
    val longestStillMinutes: Int,
)

object WatchNight {
    /** At least an hour of accelerometer coverage before movement is judged. */
    private const val MIN_COVERED_MINUTES = 60
    private const val WINDOW_MS = 5 * 60_000L

    fun extras(entries: List<WatchVital>, start: Instant, end: Instant): WatchNightExtras? {
        val night = entries.filter { it.t >= start.toEpochMilli() && it.t < end.toEpochMilli() }.sortedBy { it.t }
        if (night.isEmpty()) return null
        fun series(pick: (WatchVital) -> Double?) = night.mapNotNull { v -> pick(v)?.let { Instant.ofEpochMilli(v.t) to it } }
        val moved = night.filter { it.am != null && it.still != null }
        val covered = moved.sumOf { it.am!! }
        val enough = covered >= MIN_COVERED_MINUTES
        return WatchNightExtras(
            sdnn = night.mapNotNull { it.sdnn }.averageOrNull(),
            pnn50 = night.mapNotNull { it.pnn50 }.averageOrNull(),
            meanNn = night.mapNotNull { it.nn }.averageOrNull(),
            // Windows with enough clean beats only, so a half-off-wrist window can't set the low.
            lowestHr5 = night.filter { it.n >= 30 || it.rmssd != null }.mapNotNull { it.hr }.minOrNull(),
            rmssdSeries = series { it.rmssd },
            skinSeries = series { it.skin },
            movementSeries = if (enough) series { it.mv } else emptyList(),
            restlessMinutes = if (enough) moved.sumOf { (it.am!! - it.still!!).coerceAtLeast(0) } else null,
            stillShare = if (enough) moved.sumOf { it.still!! }.toDouble() / covered else null,
        )
    }

    /**
     * Still minutes between [from] and [to] outside [sleeps], with the longest unbroken still
     * stretch (windows within a minute of each other, every covered minute still). Null without
     * an hour of accelerometer coverage.
     */
    fun stillDay(entries: List<WatchVital>, from: Instant, to: Instant, sleeps: List<Pair<Instant, Instant>>): StillDay? {
        val awake = entries
            .filter { it.t >= from.toEpochMilli() && it.t < to.toEpochMilli() && it.am != null && it.still != null }
            .filter { v -> sleeps.none { (s, e) -> v.t >= s.toEpochMilli() && v.t < e.toEpochMilli() } }
            .sortedBy { it.t }
        val covered = awake.sumOf { it.am!! }
        if (covered < MIN_COVERED_MINUTES) return null
        var longest = 0
        var run = 0
        var lastT = Long.MIN_VALUE
        for (v in awake) {
            val fullyStill = v.am!! >= 4 && v.still!! >= v.am
            run = if (fullyStill && v.t - lastT <= WINDOW_MS + 60_000L) run + v.am else if (fullyStill) v.am else 0
            longest = maxOf(longest, run)
            lastT = v.t
        }
        return StillDay(awake.sumOf { it.still!! }, covered, longest)
    }

    private fun List<Double>.averageOrNull(): Double? = takeIf { it.isNotEmpty() }?.average()?.let { (it * 10).roundToInt() / 10.0 }
}
