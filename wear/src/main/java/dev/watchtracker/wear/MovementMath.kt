package dev.watchtracker.wear

import kotlin.math.sqrt

/** Wrist movement over one window: [index] in milli-g, [stillMinutes] of [minutes] covered. */
data class MovementSummary(val index: Double, val stillMinutes: Int, val minutes: Int)

/**
 * Turns raw accelerometer samples into a movement index and still minutes, without keeping the
 * samples: each 5 s epoch keeps only a running count, sum and sum of squares of the acceleration
 * magnitude. The magnitude doesn't change when the wrist only turns, so it reacts to real
 * movement, and dividing by the window's typical magnitude (gravity, 1 g) makes it independent of
 * the sensor's raw units.
 */
class MovementAccumulator(private val epochMs: Long = EPOCH_MS) {
    private class Epoch { var n = 0; var sum = 0.0; var sumSq = 0.0 }

    private val epochs = LinkedHashMap<Long, Epoch>()

    fun add(timeMs: Long, x: Double, y: Double, z: Double) {
        val m = sqrt(x * x + y * y + z * z)
        if (m.isNaN() || m <= 0.0) return
        val e = epochs.getOrPut(timeMs / epochMs) { Epoch() }
        e.n++; e.sum += m; e.sumSq += m * m
    }

    val isEmpty: Boolean get() = epochs.isEmpty()

    fun clear() = epochs.clear()

    /** Summarises everything added since the last [clear]; null when too little arrived to judge. */
    fun summary(): MovementSummary? {
        val usable = epochs.entries.filter { it.value.n >= MIN_SAMPLES_PER_EPOCH }
        if (usable.size < MIN_EPOCHS) return null
        val gravity = usable.map { it.value.sum / it.value.n }.sorted().let { it[it.size / 2] }
        if (gravity <= 0.0) return null
        // Per epoch: spread of the magnitude, in g.
        val spread = usable.associate { (k, e) ->
            val mean = e.sum / e.n
            val variance = (e.sumSq / e.n - mean * mean).coerceAtLeast(0.0)
            k to sqrt(variance) / gravity
        }
        return MovementMath.summarise(spread.mapKeys { it.key * epochMs })
    }

    companion object {
        const val EPOCH_MS = 5_000L
        /** About 1 Hz at the least; the sensor runs at 10 to 25 Hz. */
        private const val MIN_SAMPLES_PER_EPOCH = 5
        /** One minute of epochs before a window gets a movement figure at all. */
        private const val MIN_EPOCHS = 12
    }
}

object MovementMath {
    /** An epoch whose magnitude wobbles less than this (in g) is still; sensor noise sits well below. */
    const val STILL_G = 0.010

    /**
     * [epochSpread] maps each epoch's start (ms) to its magnitude spread in g. A minute counts
     * as covered with at least half its epochs, and as still when every one of them is still.
     */
    fun summarise(epochSpread: Map<Long, Double>): MovementSummary? {
        if (epochSpread.isEmpty()) return null
        val index = epochSpread.values.average() * 1000
        val perMinute = epochSpread.entries.groupBy { it.key / 60_000L }
            .filter { it.value.size >= EPOCHS_PER_MINUTE / 2 }
        val still = perMinute.count { (_, epochs) -> epochs.all { it.value < STILL_G } }
        return MovementSummary(Math.round(index * 10) / 10.0, still, perMinute.size)
    }

    private const val EPOCHS_PER_MINUTE = 12
}
