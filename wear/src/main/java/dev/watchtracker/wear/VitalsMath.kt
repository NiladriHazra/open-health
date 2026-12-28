package dev.watchtracker.wear

import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.sqrt

/** One five-minute window as sent to the phone. [n] is how many clean beat intervals it had. */
data class VitalSummary(
    val t: Long,
    val hr: Double?,
    val rmssd: Double?,
    val skin: Double?,
    val n: Int,
    /** Breaths per minute, estimated from the rhythm of the beats (null when it isn't clear). */
    val br: Double? = null,
    /** Standard deviation of normal beat intervals, ms (null below [VitalsMath.MIN_BEATS]). */
    val sdnn: Double? = null,
    /** Share of successive normal beats differing by more than 50 ms, percent. */
    val pnn50: Double? = null,
    /** Mean normal beat interval, ms. */
    val nn: Double? = null,
    /** Movement index: mean wrist acceleration change per 5 s epoch, in milli-g (null without accelerometer data). */
    val mv: Double? = null,
    /** Minutes of this window with no wrist movement at all. */
    val still: Int? = null,
    /** Minutes of this window the accelerometer covered, so [still] can be read as a share. */
    val am: Int? = null,
)

/** Pure maths for turning raw sensor readings into window summaries, kept free of Android for tests. */
object VitalsMath {
    const val WINDOW_MS = 5 * 60_000L
    const val MIN_BEATS = 30
    private val IBI_RANGE = 300..2000
    /** A beat that changes by more than this share of the previous one is a missed or extra beat. */
    private const val ARTIFACT_FRACTION = 0.2
    private val SKIN_RANGE = 25.0..42.0

    /**
     * Beat intervals with every rejected one (bad status or out of 300..2000 ms) kept as a null,
     * so the beats on either side are never treated as neighbours.
     */
    fun cleanIbis(ibis: List<Int>, statuses: List<Int>): List<Int?> =
        ibis.mapIndexed { i, ibi -> ibi.takeIf { statuses.getOrNull(i) == 0 && it in IBI_RANGE } }

    /**
     * Root mean square of successive differences over neighbouring clean beats, dropping any
     * difference over 20% of the earlier beat as an artifact. Null below [MIN_BEATS] clean beats.
     */
    fun rmssd(ibis: List<Int?>): Double? {
        if (ibis.count { it != null } < MIN_BEATS) return null
        val diffs = successiveDiffs(ibis)
        if (diffs.size < 2) return null
        return sqrt(diffs.sumOf { it * it } / diffs.size)
    }

    /**
     * Breathing rate from respiratory sinus arrhythmia: the heart speeds up on each breath in and
     * slows on each breath out, so the beat-to-beat series rises and falls at the breathing rate.
     * The series is laid out in time, resampled at 4 Hz, detrended, and the strongest frequency
     * between 0.1 and 0.5 Hz (6 to 30 breaths a minute) is taken, but only if it clearly stands
     * out. Reliable at rest and in sleep, which is when the phone uses it.
     */
    fun breathingRate(ibis: List<Int?>): Double? {
        val clean = ibis.count { it != null }
        if (clean < 90 || clean < ibis.size * 0.85) return null
        // Missed beats keep the previous interval so timing stays continuous.
        var last = ibis.firstOrNull { it != null } ?: return null
        val times = ArrayList<Double>(ibis.size)
        val values = ArrayList<Double>(ibis.size)
        var t = 0.0
        for (v in ibis) {
            val ibi = v ?: last
            last = ibi
            t += ibi / 1000.0
            times += t; values += ibi.toDouble()
        }
        if (t < 120) return null
        val fs = 4.0
        val n = (t * fs).toInt()
        val series = DoubleArray(n)
        var j = 0
        for (k in 0 until n) {
            val x = k / fs + times[0]
            while (j < times.size - 2 && times[j + 1] < x) j++
            val f = ((x - times[j]) / (times[j + 1] - times[j])).coerceIn(0.0, 1.0)
            series[k] = values[j] + (values[j + 1] - values[j]) * f
        }
        val mean = series.average()
        for (k in series.indices) series[k] -= mean
        val freqs = generateSequence(0.1) { it + 0.005 }.takeWhile { it <= 0.5 }.toList()
        val power = freqs.map { f ->
            var re = 0.0; var im = 0.0
            for (k in series.indices) {
                val a = 2 * Math.PI * f * k / fs
                re += series[k] * kotlin.math.cos(a); im -= series[k] * kotlin.math.sin(a)
            }
            re * re + im * im
        }
        val total = power.sum().takeIf { it > 0 } ?: return null
        val best = power.indices.maxBy { power[it] }
        // A real breathing rhythm concentrates the band's energy around one frequency; noise spreads it.
        val share = (maxOf(0, best - 2)..minOf(power.lastIndex, best + 2)).sumOf { power[it] } / total
        if (share < 0.35) return null
        return freqs[best] * 60
    }

    /**
     * Normal-to-normal beats: clean beats that agree (within 20%) with at least one clean
     * neighbour, so an isolated missed or extra beat never counts as a real interval.
     */
    fun normalBeats(ibis: List<Int?>): List<Int> = ibis.indices.mapNotNull { i ->
        val v = ibis[i] ?: return@mapNotNull null
        val prev = ibis.getOrNull(i - 1)
        val next = ibis.getOrNull(i + 1)
        val withPrev = prev != null && abs(v - prev) <= ARTIFACT_FRACTION * prev
        val withNext = next != null && abs(next - v) <= ARTIFACT_FRACTION * v
        v.takeIf { withPrev || withNext }
    }

    /** SDNN: sample standard deviation of normal beats. Null below [MIN_BEATS]. */
    fun sdnn(ibis: List<Int?>): Double? {
        val nn = normalBeats(ibis)
        if (nn.size < MIN_BEATS) return null
        val mean = nn.average()
        return sqrt(nn.sumOf { (it - mean) * (it - mean) } / (nn.size - 1))
    }

    /** pNN50: percent of neighbouring normal-beat differences over 50 ms. Null below [MIN_BEATS]. */
    fun pnn50(ibis: List<Int?>): Double? {
        if (ibis.count { it != null } < MIN_BEATS) return null
        val diffs = successiveDiffs(ibis)
        if (diffs.size < 2) return null
        return 100.0 * diffs.count { abs(it) > 50 } / diffs.size
    }

    /** Mean normal beat interval in ms. Null below [MIN_BEATS]. */
    fun meanNn(ibis: List<Int?>): Double? = normalBeats(ibis).takeIf { it.size >= MIN_BEATS }?.average()

    private fun successiveDiffs(ibis: List<Int?>): List<Double> = ibis.zipWithNext().mapNotNull { (a, b) ->
        if (a == null || b == null) return@mapNotNull null
        val d = (b - a).toDouble()
        d.takeIf { abs(it) <= ARTIFACT_FRACTION * a }
    }

    fun summarise(
        start: Long,
        heartRates: List<Int>,
        ibis: List<Int?>,
        skin: List<Double>,
        movement: MovementSummary? = null,
    ): VitalSummary? {
        val hr = heartRates.filter { it in 25..240 }.takeIf { it.isNotEmpty() }?.average()
        val skinMean = skin.filter { it in SKIN_RANGE }.takeIf { it.isNotEmpty() }?.average()
        if (hr == null && skinMean == null && movement == null) return null
        return VitalSummary(
            t = start,
            hr = hr,
            rmssd = rmssd(ibis),
            skin = skinMean,
            n = ibis.count { it != null },
            br = breathingRate(ibis),
            sdnn = sdnn(ibis),
            pnn50 = pnn50(ibis),
            nn = meanNn(ibis),
            mv = movement?.index,
            still = movement?.stillMinutes,
            am = movement?.minutes,
        )
    }

    /** Overnight mode tracks from 21:00 to 11:00 local time. */
    fun inOvernightWindow(now: LocalTime): Boolean = now >= NIGHT_START || now < NIGHT_END

    val NIGHT_START: LocalTime = LocalTime.of(21, 0)
    val NIGHT_END: LocalTime = LocalTime.of(11, 0)
}
