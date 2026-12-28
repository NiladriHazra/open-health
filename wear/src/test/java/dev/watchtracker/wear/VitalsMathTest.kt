package dev.watchtracker.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.math.sqrt

class VitalsMathTest {
    /** Alternating 1000/1040 ms: every successive difference is 40 ms, so RMSSD is exactly 40. */
    private fun steady(count: Int): List<Int?> = List(count) { if (it % 2 == 0) 1000 else 1040 }

    @Test
    fun `rmssd of alternating beats is the step size`() {
        assertEquals(40.0, VitalsMath.rmssd(steady(40))!!, 1e-9)
    }

    @Test
    fun `too few clean beats gives no hrv`() {
        assertNull(VitalsMath.rmssd(steady(29)))
        assertEquals(40.0, VitalsMath.rmssd(steady(30))!!, 1e-9)
    }

    @Test
    fun `jumps over 20 percent are dropped as artifacts`() {
        // A missed beat (2000 ms) in the middle would add two huge differences if kept.
        val beats = steady(20) + listOf(2000) + steady(20)
        assertEquals(40.0, VitalsMath.rmssd(beats)!!, 1e-9)
        // Kept, the two jumps of about 1000 ms would push it past 200.
        val kept = (List(38) { 40.0 * 40.0 } + 960.0 * 960.0 + 1000.0 * 1000.0).average()
        assertTrue(sqrt(kept) > 200)
    }

    @Test
    fun `rejected beats break neighbours instead of joining them`() {
        val ibis = List(20) { 1000 } + listOf(250, 1100) + List(20) { 1100 }
        val statuses = List(ibis.size) { 0 }
        val clean = VitalsMath.cleanIbis(ibis, statuses)
        // 250 ms is out of range; 1000 -> 1100 would be a 100 ms difference if the gap were ignored.
        assertNull(clean[20])
        assertEquals(0.0, VitalsMath.rmssd(clean)!!, 1e-9)
    }

    @Test
    fun `beats flagged by the sensor are dropped`() {
        val clean = VitalsMath.cleanIbis(listOf(900, 950, 1000), listOf(0, 1, 0))
        assertEquals(listOf(900, null, 1000), clean)
    }

    @Test
    fun `summary needs heart rate or skin temperature`() {
        assertNull(VitalsMath.summarise(0L, emptyList(), steady(40), listOf(10.0)))
        val s = VitalsMath.summarise(5L, listOf(60, 62), steady(40), listOf(33.0, 33.4, 0.0))!!
        assertEquals(61.0, s.hr!!, 1e-9)
        assertEquals(33.2, s.skin!!, 1e-9)
        assertEquals(40, s.n)
        assertEquals(5L, s.t)
    }

    @Test
    fun `overnight window runs from 9 pm to 11 am`() {
        assertTrue(VitalsMath.inOvernightWindow(LocalTime.of(21, 0)))
        assertTrue(VitalsMath.inOvernightWindow(LocalTime.of(3, 0)))
        assertTrue(VitalsMath.inOvernightWindow(LocalTime.of(10, 59)))
        assertFalse(VitalsMath.inOvernightWindow(LocalTime.of(11, 0)))
        assertFalse(VitalsMath.inOvernightWindow(LocalTime.of(20, 59)))
    }

    @Test
    fun `breathing rate comes out of the beat rhythm`() {
        // Heart at ~60 bpm, speeding and slowing with 15 breaths a minute (0.25 Hz).
        var t = 0.0
        val ibis = (0 until 300).map {
            val ibi = 1000 + 60 * kotlin.math.sin(2 * Math.PI * 0.25 * t)
            t += ibi / 1000.0
            ibi.toInt()
        }
        val br = VitalsMath.breathingRate(ibis)!!
        org.junit.Assert.assertEquals(15.0, br, 1.0)
    }

    @Test
    fun `no breathing rate from noise or too few beats`() {
        val rnd = java.util.Random(7)
        org.junit.Assert.assertNull(VitalsMath.breathingRate((0 until 300).map { 900 + rnd.nextInt(200) }))
        org.junit.Assert.assertNull(VitalsMath.breathingRate(List(40) { 1000 }))
    }

    @Test
    fun `sdnn pnn50 and mean nn of alternating beats`() {
        val beats = steady(40)
        // Half at 1000 and half at 1040: mean 1020, sample SD = 20 * sqrt(40/39).
        assertEquals(20.0 * sqrt(40.0 / 39.0), VitalsMath.sdnn(beats)!!, 1e-9)
        assertEquals(1020.0, VitalsMath.meanNn(beats)!!, 1e-9)
        // Every difference is 40 ms: none over 50.
        assertEquals(0.0, VitalsMath.pnn50(beats)!!, 1e-9)
        val wide = List(40) { if (it % 2 == 0) 1000 else 1060 }
        assertEquals(100.0, VitalsMath.pnn50(wide)!!, 1e-9)
    }

    @Test
    fun `isolated artifacts are left out of sdnn`() {
        val beats = steady(20) + listOf(2000) + steady(20)
        assertEquals(VitalsMath.sdnn(steady(40))!!, VitalsMath.sdnn(beats)!!, 1.0)
        assertEquals(40, VitalsMath.normalBeats(beats).size)
    }

    @Test
    fun `no extra hrv measures below 30 beats`() {
        assertNull(VitalsMath.sdnn(steady(29)))
        assertNull(VitalsMath.pnn50(steady(29)))
        assertNull(VitalsMath.meanNn(steady(29)))
    }

    @Test
    fun `summary carries hrv extras and movement`() {
        val s = VitalsMath.summarise(1L, listOf(60), steady(40), emptyList(), MovementSummary(3.2, 4, 5))!!
        assertEquals(1020.0, s.nn!!, 1e-9)
        assertEquals(3.2, s.mv!!, 1e-9)
        assertEquals(4, s.still)
        assertEquals(5, s.am)
        // Movement alone still makes a window (worn, but no heart rate yet).
        assertTrue(VitalsMath.summarise(1L, emptyList(), emptyList(), emptyList(), MovementSummary(0.0, 5, 5)) != null)
    }

    @Test
    fun `buffer round trips the new fields and old entries still decode`() {
        val s = VitalSummary(9L, 60.0, 40.0, null, 40, null, 20.5, 12.5, 1020.0, 3.2, 4, 5)
        assertEquals(listOf(s), VitalsBuffer.decode(VitalsBuffer.encode(listOf(s))))
        val old = VitalsBuffer.decode("""[{"t":5,"n":40,"hr":61.0,"rmssd":40.0}]""").single()
        assertNull(old.sdnn)
        assertNull(old.still)
        assertEquals(40.0, old.rmssd!!, 1e-9)
    }
}
