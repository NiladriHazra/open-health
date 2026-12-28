package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.DayMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleInsightsTest {
    private val today = LocalDate.of(2026, 10, 8)

    private fun day(date: LocalDate, rhr: Int, hrv: Double, temp: Double) = DayMetrics(
        date = date, recovery = 60, recoveryDetail = null, strain = null, zoneMinutes = emptyList(), sleep = null,
        restingHr = rhr, restingHrEstimated = false, hrv = hrv, respiratoryRate = null, spo2 = null, steps = null,
        activeKcal = null, avgHr = null, peakHr = null, hrSamples = emptyList(), workouts = emptyList(), skinTempDeltaC = temp,
    )

    @Test
    fun `luteal shift in resting heart rate, HRV and temperature`() {
        val starts = listOf(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 29), LocalDate.of(2026, 8, 26), LocalDate.of(2026, 9, 23))
        val data = CycleData(periods = starts.map { PeriodSpan(it, it.plusDays(4)) })
        val periods = CycleMath.periods(data, today)
        val stats = CycleMath.stats(periods)
        val days = generateSequence(LocalDate.of(2026, 7, 1)) { it.plusDays(1) }.takeWhile { it.isBefore(LocalDate.of(2026, 9, 23)) }.map { d ->
            val luteal = CycleMath.phaseOf(d, periods, stats, data, today) == CyclePhase.LUTEAL
            if (luteal) day(d, 60, 45.0, 0.35) else day(d, 57, 50.0, 0.0)
        }.toList()

        val byMetric = CycleInsights.compare(days, data, today).associateBy { it.metric }
        assertEquals(3.0, byMetric.getValue(CycleMetric.RESTING_HR).lutealShift!!, 0.01)
        assertEquals(-5.0, byMetric.getValue(CycleMetric.HRV).lutealShift!!, 0.01)
        assertEquals(0.35, byMetric.getValue(CycleMetric.SKIN_TEMP).lutealShift!!, 0.01)

        val rhr = CycleInsights.describe(byMetric.getValue(CycleMetric.RESTING_HR))
        assertNotNull(rhr)
        assertTrue(rhr!!.contains("3.0 bpm higher"))
        assertTrue(!rhr.contains("—"))
        assertTrue(CycleInsights.describe(byMetric.getValue(CycleMetric.HRV))!!.contains("10% lower"))
    }

    @Test
    fun `too few days gives no headline`() {
        val c = PhaseComparison(CycleMetric.HRV, mapOf(CyclePhase.FOLLICULAR to 50.0, CyclePhase.LUTEAL to 45.0), mapOf(CyclePhase.FOLLICULAR to 2, CyclePhase.LUTEAL to 9))
        assertNull(c.lutealShift)
        assertNull(CycleInsights.describe(c))
    }
}
