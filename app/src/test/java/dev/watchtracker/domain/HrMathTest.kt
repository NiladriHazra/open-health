package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class HrMathTest {
    private val t0 = Instant.parse("2026-10-08T01:30:00Z")

    @Test
    fun `no readings gives no average`() {
        assertNull(HrMath.timeWeightedAverage(emptyList()))
    }

    @Test
    fun `dense workout readings don't outvote a day of sparse ones`() {
        // 12 hours of resting readings every 10 minutes at 65, then a 30-minute walk read every
        // 5 seconds at 110 (360 readings, more than the 72 resting ones).
        val rest = (0 until 72).map { HrSample(t0.plusSeconds(it * 600L), 65) }
        val walkStart = t0.plusSeconds(72 * 600L)
        val walk = (0 until 360).map { HrSample(walkStart.plusSeconds(it * 5L), 110) }
        val all = rest + walk
        val plain = all.map { it.bpm }.average()
        val weighted = HrMath.timeWeightedAverage(all)!!
        assertTrue("plain mean $plain is dominated by the walk", plain > 100)
        // 12 h at 65 and 0.5 h at 110 is about 67.
        assertTrue("time-weighted $weighted", weighted in 65..70)
    }

    @Test
    fun `evenly spaced readings average plainly`() {
        val samples = listOf(60, 70, 80).mapIndexed { i, bpm -> HrSample(t0.plusSeconds(i * 60L), bpm) }
        assertEquals(70, HrMath.timeWeightedAverage(samples))
    }
}
