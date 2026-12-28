package dev.watchtracker.wear

import kotlin.math.abs
import kotlin.math.roundToInt

/** Maths for the 30 second ECG: shrinking the trace for the phone and finding the beats in it. */
object EcgMath {
    /** What the phone gets: plenty for drawing a paper-style strip, a quarter of the raw size. */
    const val TARGET_HZ = 125.0

    /**
     * Averages blocks of samples down to about [toHz]. Returns the shorter trace and its real
     * rate, which is [fromHz] divided by the whole block size.
     */
    fun downsample(samples: List<Float>, fromHz: Double, toHz: Double = TARGET_HZ): Pair<List<Float>, Double> {
        val factor = (fromHz / toHz).roundToInt().coerceAtLeast(1)
        if (factor == 1) return samples to fromHz
        val out = ArrayList<Float>(samples.size / factor + 1)
        var i = 0
        while (i + factor <= samples.size) {
            var sum = 0.0
            for (k in i until i + factor) sum += samples[k]
            out += (sum / factor).toFloat()
            i += factor
        }
        return out to fromHz / factor
    }

    /**
     * R peaks, as sample indices: the slope squared and smoothed over 120 ms (so either polarity
     * works), peaks above a third of the strip's strong beats, at least 300 ms apart, then moved
     * to the biggest swing nearby.
     */
    fun rPeaks(samples: List<Float>, hz: Double): List<Int> {
        if (samples.size < hz * 3) return emptyList()
        val n = samples.size
        val slope = DoubleArray(n)
        for (i in 1 until n - 1) {
            val d = (samples[i + 1] - samples[i - 1]).toDouble()
            slope[i] = d * d
        }
        val win = (0.12 * hz).roundToInt().coerceAtLeast(1)
        val energy = DoubleArray(n)
        var acc = 0.0
        for (i in 0 until n) {
            acc += slope[i]
            if (i >= win) acc -= slope[i - win]
            energy[i] = acc / win
        }
        val strong = energy.sorted().let { it[(it.size * 0.98).toInt().coerceAtMost(it.lastIndex)] }
        if (strong <= 0.0) return emptyList()
        val threshold = strong * 0.3
        val refractory = (0.3 * hz).roundToInt()
        val search = (0.08 * hz).roundToInt()
        val median = samples.sorted()[n / 2]
        val peaks = ArrayList<Int>()
        var i = 0
        while (i < n) {
            if (energy[i] > threshold) {
                // Highest energy in this burst, then the biggest swing from baseline around it.
                var top = i
                while (i < n && energy[i] > threshold) { if (energy[i] > energy[top]) top = i; i++ }
                val from = (top - win - search).coerceAtLeast(0)
                val to = (top + search).coerceAtMost(n - 1)
                val r = (from..to).maxBy { abs(samples[it] - median) }
                if (peaks.isEmpty() || r - peaks.last() >= refractory) peaks += r
                else if (abs(samples[r] - median) > abs(samples[peaks.last()] - median)) peaks[peaks.lastIndex] = r
            } else {
                i++
            }
        }
        return peaks
    }

    /** Average heart rate from the beats in the strip; null with fewer than five sensible beats. */
    fun heartRate(samples: List<Float>, hz: Double): Int? {
        val rr = rPeaks(samples, hz).zipWithNext { a, b -> (b - a) / hz * 1000 }.filter { it in 300.0..2000.0 }
        if (rr.size < 4) return null
        val median = rr.sorted()[rr.size / 2]
        return (60_000 / median).roundToInt()
    }
}
