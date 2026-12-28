package dev.watchtracker.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.exp
import kotlin.math.sin

class EcgMathTest {
    /** A synthetic strip: narrow R spikes every [rrMs] on a slowly wandering baseline, in mV. */
    private fun strip(hz: Double, seconds: Double, rrMs: Double, invert: Boolean = false): List<Float> {
        val n = (hz * seconds).toInt()
        return List(n) { i ->
            val t = i / hz
            val phase = (t * 1000) % rrMs
            val r = 1.2 * exp(-((phase - 40) * (phase - 40)) / (2 * 8.0 * 8.0))
            val wander = 0.2 * sin(2 * Math.PI * 0.25 * t)
            ((if (invert) -r else r) + wander).toFloat()
        }
    }

    @Test
    fun `downsampling averages whole blocks`() {
        val (out, hz) = EcgMath.downsample(listOf(1f, 3f, 5f, 7f, 9f, 11f, 13f, 15f, 100f), 500.0, 125.0)
        assertEquals(125.0, hz, 1e-9)
        assertEquals(listOf(4f, 12f), out) // the trailing partial block is dropped
    }

    @Test
    fun `downsampling keeps the strip length in seconds`() {
        val raw = strip(500.0, 30.0, 800.0)
        val (out, hz) = EcgMath.downsample(raw, 500.0)
        assertEquals(30.0, out.size / hz, 0.01)
        assertEquals(3750, out.size)
        // Close to the target rate leaves the trace as it is.
        assertEquals(raw, EcgMath.downsample(raw, 130.0).first)
    }

    @Test
    fun `heart rate from the beats at either polarity`() {
        val (trace, hz) = EcgMath.downsample(strip(500.0, 30.0, 800.0), 500.0)
        assertEquals(75, EcgMath.heartRate(trace, hz))
        val (inverted, hz2) = EcgMath.downsample(strip(500.0, 30.0, 1000.0, invert = true), 500.0)
        assertEquals(60, EcgMath.heartRate(inverted, hz2))
        assertEquals(37.0, EcgMath.rPeaks(trace, hz).size.toDouble(), 1.0)
    }

    @Test
    fun `no heart rate from a flat or short strip`() {
        assertNull(EcgMath.heartRate(List(3750) { 0f }, 125.0))
        assertNull(EcgMath.heartRate(strip(125.0, 2.0, 800.0), 125.0))
    }
}
