package dev.watchtracker.ui.atom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Reference values are the web mascot's own output for the same inputs. */
class AtomTest {
    private fun rgb(hex: String) = hex.removePrefix("#").toInt(16)

    private fun assertClose(expected: String, actual: Int, tolerance: Int = 2) {
        val e = rgb(expected)
        for (shift in intArrayOf(16, 8, 0)) {
            val d = abs(((e shr shift) and 0xFF) - ((actual shr shift) and 0xFF))
            assertTrue("expected $expected, got #%06X".format(actual), d <= tolerance)
        }
    }

    @Test
    fun `sky body wash matches the web derivation`() {
        val expected = listOf("#A3C8FF", "#9EC5FF", "#91BDFF", "#88B7FB", "#85B4F9", "#79A6F3", "#729CEE", "#6B93E6", "#5A7DD4", "#5374CC")
        val actual = AtomColors.formRgb(AtomColor.SKY.hex)
        expected.forEachIndexed { i, hex -> assertClose(hex, actual[i]) }
    }

    @Test
    fun `sky wash runs light to rich like the mockup, pastel on top and saturated below`() {
        val form = AtomColors.formRgb(AtomColor.SKY.hex)
        // Mockup: top #B8D4FD, middle #91BDFB, bottom #71A3F4 (the derivation is deliberately a little richer).
        assertClose("#B8D4FD", form[0], tolerance = 24)
        assertClose("#91BDFB", form[3], tolerance = 12)
        assertClose("#71A3F4", form[7], tolerance = 24)
    }

    @Test
    fun `other colours and eye ink match the web derivation`() {
        val lemon = AtomColors.formRgb(AtomColor.LEMON.hex)
        assertClose("#FFEAB0", lemon[0])
        assertClose("#AC9D41", lemon[9])
        val slate = AtomColors.formRgb(AtomColor.SLATE.hex)
        assertClose("#92A1BA", slate[0])
        assertClose("#495678", slate[9])
        val (eye, eyeLift) = AtomColors.eyeRgb(AtomColor.SKY.hex)
        assertClose("#1E1A20", eye)
        assertClose("#302C32", eyeLift)
    }

    @Test
    fun `every eye pose compiles to the same anchor count`() {
        val shapes = AtomFace.ALL_POSES.map { it.shape } +
            AtomFace.EXPRESSIONS.values.flatMap { listOf(it.left.shape, it.right.shape) }
        shapes.forEach { assertEquals(AtomEyes.ANCHORS, AtomEyes.anchorCount(it)) }
        shapes.forEach { shape ->
            val points = AtomEyes.compile(EyeState(shape), right = false, boost = 1.0)
            assertEquals(AtomEyes.FLOATS, points.size)
        }
    }

    private fun numbers(svg: String) = Regex("-?\\d+\\.\\d+").findAll(svg).map { it.value.toFloat() }.toList()

    private fun assertPath(expected: String, actual: FloatArray) {
        val e = numbers(expected)
        assertEquals(AtomEyes.FLOATS, e.size)
        e.forEachIndexed { i, v -> assertEquals("point $i", v, actual[i], 0.02f) }
    }

    @Test
    fun `eye paths match the web geometry`() {
        assertPath(
            "M 46.00 47.00 C 45.81 42.17 44.62 37.54 42.72 34.13 C 40.87 30.72 38.47 28.80 36.00 28.80 C 33.53 28.80 31.13 30.72 29.28 34.13 C 27.38 37.54 26.19 42.17 26.00 47.00 C 25.81 51.83 26.73 56.46 28.58 59.87 C 30.48 63.28 33.16 65.20 36.00 65.20 C 38.84 65.20 41.52 63.28 43.42 59.87 C 45.27 56.46 46.19 51.83 46.00 47.00 Z",
            AtomEyes.compile(AtomFace.OPEN, right = false, boost = 1.0),
        )
        assertPath(
            "M 52.73 49.54 C 51.60 48.73 51.34 47.16 52.16 46.03 C 56.01 40.68 59.44 37.90 64.00 37.90 C 68.56 37.90 71.99 40.68 75.84 46.03 C 76.66 47.16 76.40 48.73 75.27 49.54 C 74.14 50.36 72.57 50.10 71.76 48.97 C 69.07 45.25 65.97 43.50 64.00 43.50 C 62.03 43.50 58.93 45.25 56.24 48.97 C 55.43 50.10 53.86 50.36 52.73 49.54 Z",
            AtomEyes.compile(AtomFace.HAPPY, right = true, boost = 1.0),
        )
        assertPath(
            "M 46.92 48.00 C 46.92 46.35 36.17 40.78 30.63 37.44 C 29.32 36.65 27.62 37.07 26.84 38.37 C 26.05 39.68 26.47 41.38 27.77 42.16 C 31.00 44.11 37.45 47.10 37.45 48.00 C 37.45 48.90 31.00 51.89 27.77 53.84 C 26.47 54.62 26.05 56.32 26.84 57.63 C 27.62 58.93 29.32 59.35 30.63 58.56 C 36.17 55.22 46.92 49.65 46.92 48.00 Z",
            AtomEyes.compile(AtomFace.SQUINT_IN, right = false, boost = 1.0),
        )
        assertPath(
            "M 34.55 48.00 C 34.55 47.10 41.00 44.11 44.23 42.16 C 45.53 41.38 45.95 39.68 45.16 38.37 C 44.38 37.07 42.68 36.65 41.37 37.44 C 35.83 40.78 25.08 46.35 25.08 48.00 C 25.08 49.65 35.83 55.22 41.37 58.56 C 42.68 59.35 44.38 58.93 45.16 57.63 C 45.95 56.32 45.53 54.62 44.23 53.84 C 41.00 51.89 34.55 48.90 34.55 48.00 Z",
            AtomEyes.compile(AtomFace.SQUINT_OUT, right = false, boost = 1.0),
        )
        assertPath(
            "M 52.86 45.77 C 52.44 40.37 53.19 35.08 54.89 31.05 C 56.56 27.03 59.06 24.61 61.87 24.31 C 64.67 24.02 67.62 25.87 70.09 29.46 C 72.60 33.04 74.43 38.06 75.14 43.43 C 75.85 48.79 75.33 54.07 73.66 58.09 C 71.95 62.12 69.23 64.56 66.13 64.89 C 63.03 65.21 59.86 63.39 57.35 59.80 C 54.88 56.22 53.28 51.17 52.86 45.77 Z",
            AtomEyes.compile(AtomFace.preset(AtomExpression.CONFUSED).right, right = true, boost = 1.2),
        )
    }

    @Test
    fun `jump physics matches the web simulation`() {
        val bounce = AtomPhysics.simulateJump(listOf(AtomPhysics.Hop(42.0)))
        assertEquals(902, bounce.durationMs)
        assertEquals(55, bounce.move.size)
        assertEquals(-41.602f, bounce.move[20].y, 0.01f)
        assertEquals(1.0097f, bounce.shape[20].sy, 0.0005f)
        assertEquals(-0.912f, bounce.gaze[20].y, 0.01f)
        val celebrate = AtomPhysics.simulateJump(listOf(AtomPhysics.Hop(38.0, -16.0), AtomPhysics.Hop(24.0, 14.0)), rise = 0.25)
        assertEquals(1456, celebrate.durationMs)
        assertEquals(-8.538f, celebrate.move[30].r, 0.01f)
        assertEquals(808, AtomPhysics.simulateJump(listOf(AtomPhysics.Hop(9.0)), rise = 0.16, crouch = 0.14).durationMs)
    }

    @Test
    fun `chat states map like the web mascot`() {
        assertEquals(AtomExpression.EXCITED, AtomState.NEW_MESSAGE.expression)
        assertEquals(AtomMotion.TYPING, AtomState.GENERATING.motion)
        assertEquals(AtomMotion.NOD, AtomState.SUCCESS.motion)
        assertEquals(AtomMotion.SHAKE, AtomState.ERROR.motion)
    }
}
