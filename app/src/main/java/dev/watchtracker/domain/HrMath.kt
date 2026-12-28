package dev.watchtracker.domain

import kotlin.math.roundToInt

object HrMath {
    /** Longest stretch one reading stands for, so a gap overnight isn't one reading's weight. */
    private const val MAX_WEIGHT_S = 10 * 60L

    /**
     * Average heart rate weighted by time, not by reading count. Watches read every ~10 minutes
     * at rest but every few seconds in a workout; a plain mean lets a 40-minute walk outweigh the
     * whole day.
     */
    fun timeWeightedAverage(samples: List<HrSample>): Int? {
        if (samples.isEmpty()) return null
        if (samples.size == 1) return samples[0].bpm
        val sorted = samples.sortedBy { it.time }
        var weighted = 0.0
        var total = 0L
        for (i in sorted.indices) {
            // Each reading covers half the gap to each neighbour, capped.
            val before = if (i > 0) (sorted[i].time.epochSecond - sorted[i - 1].time.epochSecond).coerceIn(0, MAX_WEIGHT_S) / 2 else 0
            val after = if (i + 1 < sorted.size) (sorted[i + 1].time.epochSecond - sorted[i].time.epochSecond).coerceIn(0, MAX_WEIGHT_S) / 2 else 0
            val w = (before + after).coerceAtLeast(1)
            weighted += sorted[i].bpm * w.toDouble()
            total += w
        }
        return (weighted / total).roundToInt()
    }
}
