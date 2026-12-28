package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.DayMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleTrendsTest {
    private val today = LocalDate.of(2026, 10, 9)

    private fun day(date: LocalDate, rhr: Int? = null, temp: Double? = null) = DayMetrics(
        date = date, recovery = null, recoveryDetail = null, strain = null, zoneMinutes = List(5) { 0.0 },
        sleep = null, restingHr = rhr, restingHrEstimated = false, hrv = null, respiratoryRate = null, spo2 = null,
        steps = null, activeKcal = null, avgHr = null, peakHr = null, hrSamples = emptyList(), workouts = emptyList(), skinTempDeltaC = temp,
    )

    @Test
    fun timelineMarksLoggedPeriodAndFuture() {
        val data = CycleData(periods = listOf(PeriodSpan(today.minusDays(2), null)))
        val outlook = CycleMath.outlook(data, today)
        val forecast = CycleMath.forecast(outlook)
        val bands = CycleTrends.timeline(data, outlook, forecast, today.minusDays(5), today.plusDays(40))
        assertEquals(CycleBand.PERIOD, bands[today])
        assertEquals(null, bands[today.minusDays(4)])
        assertTrue(bands.values.contains(CycleBand.OVULATORY))
        assertTrue(bands.values.contains(CycleBand.LUTEAL))
        // The next predicted period is a period again.
        assertEquals(CycleBand.PERIOD, bands[outlook.nextPeriod!!.date])
    }

    @Test
    fun deviationIsAgainstOwnBaseline() {
        val days = (0 until 20).map { day(today.minusDays(19L - it), rhr = if (it < 15) 55 else 60) }
        val s = CycleTrends.series(DeviationMetric.RHR, days, emptyMap())
        // The first week only builds the baseline.
        assertEquals(today.minusDays(12), s.points.first().date)
        assertEquals(5.0, s.points.last().actual, 0.01)
        assertEquals("Above baseline", s.status(s.points.last()))
    }

    @Test
    fun temperatureIsAlreadyADeviation() {
        val days = (0 until 5).map { day(today.minusDays(4L - it), temp = -0.3) }
        val s = CycleTrends.series(DeviationMetric.TEMPERATURE, days, emptyMap())
        assertEquals(5, s.points.size)
        assertEquals(-0.3, s.points.last().smooth, 0.001)
        assertEquals("Within baseline", s.status(s.points.last()))
    }
}
