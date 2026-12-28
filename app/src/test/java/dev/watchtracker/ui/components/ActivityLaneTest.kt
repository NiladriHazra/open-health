package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityLaneTest {
    /** 7 px per character plus 20 px of padding, like a small chip. */
    private val measure: (String) -> Float = { it.length * 7f + 20f }

    private fun layout(spans: List<Pair<Float, Float>>, labels: List<String>, maxX: Float = 300f) =
        layoutLaneChips(spans, labels, measure, gap = 4f, maxX = maxX, slack = 20f)

    @Test
    fun `far apart activities each get their own chip at their start`() {
        val chips = layout(listOf(10f to 30f, 200f to 220f), listOf("Walk", "Run"))
        assertEquals(2, chips.size)
        assertEquals(10f, chips[0].x)
        assertEquals(200f, chips[1].x)
    }

    @Test
    fun `back to back activities fold into one chip instead of overlapping`() {
        // A 13-minute workout straight into a walk: on a day-wide chart they're a few px apart.
        val chips = layout(listOf(100f to 104f, 104f to 116f), listOf("Workout", "Walk"))
        assertEquals(1, chips.size)
        assertEquals(2, chips[0].count)
        assertEquals("Workout +1", chipLabel("Workout", chips[0].count))
    }

    @Test
    fun `chips never overlap and stay inside the plot`() {
        val spans = listOf(0f to 5f, 40f to 60f, 70f to 75f, 150f to 160f, 290f to 300f)
        val chips = layout(spans, listOf("Walk", "Workout", "Run", "Yoga", "Ride"))
        chips.zipWithNext().forEach { (a, b) -> assertTrue("$a overlaps $b", a.x + a.width + 4f <= b.x + 0.01f) }
        chips.forEach { assertTrue(it.x >= 0f && it.x + it.width <= 300.01f) }
        assertEquals(spans.size, chips.sumOf { it.count })
    }

    @Test
    fun `a chip near the right edge slides left to fit`() {
        val chips = layout(listOf(290f to 299f), listOf("Workout"))
        assertEquals(300f - measure("Workout"), chips.single().x)
    }

    @Test
    fun `activity styles map common watch types`() {
        assertEquals("Walk", activityStyle("Walking").label)
        assertEquals("Run", activityStyle("Running").label)
        assertEquals("Ride", activityStyle("Biking").label)
        assertEquals("Workout", activityStyle("Workout").label)
    }
}
