package dev.watchtracker.ui.screens

import dev.watchtracker.domain.Coach
import dev.watchtracker.domain.RecoveryDetail
import dev.watchtracker.domain.Scoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrainCalibrationTest {
    private fun baseline(nights: Int) = RecoveryDetail(58.0, null, nights, false)

    @Test fun earlyRangeUsesRecoveryWhileTheBaselineBuilds() {
        val minimum = Scoring.MIN_BASELINE_NIGHTS
        val info = strainCalibrationInfo(54, baseline(minimum - 1), null)
        assertEquals(Coach.strainTarget(54), info.target)
        assertEquals((minimum - 1).toFloat() / minimum, info.progress!!, .001f)
        assertTrue(info.baseline!!.contains("${minimum - 1} of $minimum"))
        assertTrue(info.explanation.contains("54%"))
    }

    @Test fun establishedBaselineReportsItsFullCountWithoutAPendingBar() {
        for (nights in listOf(Scoring.MIN_BASELINE_NIGHTS, 26)) {
            val info = strainCalibrationInfo(78, baseline(nights), null)
            assertEquals(Coach.strainTarget(78), info.target)
            assertTrue(info.baseline!!.contains("$nights nights"))
            assertNull(info.progress)
        }
    }

    @Test fun planTakesPriorityEvenWithoutRecovery() {
        val plan = 7.5..11.0
        for (score in listOf(85, null)) {
            val info = strainCalibrationInfo(score, null, plan)
            assertEquals(plan, info.target)
            assertTrue(info.explanation.contains("daily plan"))
            assertNull(info.baseline)
            assertNull(info.progress)
        }
    }

    @Test fun missingRecoveryDoesNotInventATargetOrZeroNightBaseline() {
        val info = strainCalibrationInfo(null, null, null)
        assertNull(info.target)
        assertNull(info.baseline)
        assertNull(info.progress)
        assertTrue(info.explanation.contains("Sync"))
    }
}
