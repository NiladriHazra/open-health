package dev.watchtracker.ui.screens

import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.StageSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SleepChartInspectionTest {
    private val start = Instant.parse("2026-12-17T23:30:00Z")
    private val end = start.plusSeconds(3600)
    private val stages = listOf(
        StageSpan(start, start.plusSeconds(900), SleepStage.LIGHT),
        StageSpan(start.plusSeconds(900), start.plusSeconds(1800), SleepStage.REM),
        StageSpan(start.plusSeconds(2520), end, SleepStage.DEEP),
    )

    @Test fun exactTransitionsAndWakeEdgeStaySelectable() {
        assertEquals(0, nightStageAt(stages, start, end, 0f))
        assertEquals(1, nightStageAt(stages, start, end, .25f))
        assertEquals(2, nightStageAt(stages, start, end, .7f))
        assertEquals(2, nightStageAt(stages, start, end, 1f))
    }

    @Test fun missingIntervalsNeverShowAnAdjacentStage() {
        assertNull(nightStageAt(stages, start, end, .5f))
        assertNull(nightStageAt(stages, start, end, .6f))
        assertNull(nightStageAt(stages.drop(1), start, end, 0f))
        assertNull(nightStageAt(stages.dropLast(1), start, end, 1f))
        assertNull(nightStageAt(emptyList(), start, end, .9f))
        assertNull(nightStageAt(stages, start, end, Float.NaN))
        assertNull(nightStageAt(stages, start, start, 0f))
    }

    @Test fun scrubExcludesAxisAndUsesRecordedTimes() {
        val readings = listOf(start to 15.0, start.plusSeconds(1800) to 14.0, end to 16.0)
        fun hit(x: Float) = nearestNightSample(readings, sleepPlotFraction(x, 160f, 10f, 50f))
        assertEquals(0, hit(-2f))
        assertEquals(1, hit(36f))
        assertEquals(2, hit(86f))
        assertEquals(2, hit(160f))
    }
}
