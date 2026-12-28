package dev.watchtracker.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class MovementMathTest {
    /** Five minutes at 10 Hz of a wrist lying still: gravity on z in raw units of 4096 per g. */
    private fun still(acc: MovementAccumulator, fromMs: Long = 0L, minutes: Int = 5, scale: Double = 4096.0) {
        for (i in 0 until minutes * 600) acc.add(fromMs + i * 100L, 0.0, 0.0, scale * (1 + if (i % 2 == 0) 0.0005 else -0.0005))
    }

    @Test
    fun `a still wrist gives a near-zero index and all minutes still`() {
        val acc = MovementAccumulator()
        still(acc)
        val s = acc.summary()!!
        assertEquals(5, s.minutes)
        assertEquals(5, s.stillMinutes)
        assertTrue(s.index < 1.0)
    }

    @Test
    fun `units do not matter because gravity sets the scale`() {
        val raw = MovementAccumulator().also { still(it) }.summary()!!
        val ms2 = MovementAccumulator().also { still(it, scale = 9.81) }.summary()!!
        assertEquals(raw.stillMinutes, ms2.stillMinutes)
    }

    @Test
    fun `movement in one minute makes that minute not still`() {
        val acc = MovementAccumulator()
        for (i in 0 until 3000) {
            val t = i * 100L
            // Minute 2 (120..180 s): the arm swings with 0.3 g at 1 Hz.
            val swing = if (t in 120_000L until 180_000L) 0.3 * 4096 * sin(2 * Math.PI * t / 1000.0) else 0.0
            acc.add(t, 0.0, 0.0, 4096.0 + swing)
        }
        val s = acc.summary()!!
        assertEquals(5, s.minutes)
        assertEquals(4, s.stillMinutes)
        assertTrue(s.index > 10)
    }

    @Test
    fun `too little data gives nothing`() {
        val acc = MovementAccumulator()
        still(acc, minutes = 0)
        for (i in 0 until 50) acc.add(i * 100L, 0.0, 0.0, 4096.0)
        assertNull(acc.summary())
        acc.clear()
        assertTrue(acc.isEmpty)
    }

    @Test
    fun `half covered minutes are left out`() {
        val spread = (0 until 12).associate { it * 5_000L to 0.001 } + (12 until 15).associate { it * 5_000L to 0.001 }
        val s = MovementMath.summarise(spread)!!
        assertEquals(1, s.minutes)
        assertEquals(1, s.stillMinutes)
    }
}
