package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.WorkoutSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class WeekMathTest {
    private val end = LocalDate.of(2026, 10, 9)

    private fun day(
        d: LocalDate,
        recovery: Int? = null,
        strain: Double? = null,
        rhr: Int? = null,
        steps: Long? = null,
        asleepMin: Long? = null,
        needMin: Long = 450,
        workouts: Int = 0,
    ) = DayMetrics(
        d, recovery, null, strain, emptyList(),
        asleepMin?.let { SleepSummary(Instant.EPOCH, Instant.EPOCH, Duration.ofMinutes(it + 20), Duration.ofMinutes(it), Duration.ofMinutes(needMin), emptyMap(), emptyList(), 0.9, 80) },
        rhr, false, null, null, null, steps, null, null, null, emptyList(),
        List(workouts) { WorkoutSummary(Instant.EPOCH, Instant.EPOCH.plusSeconds(1800), "Run", null, null, null, 8.0) },
    )

    @Test fun datesRunOldestFirstAndStepBackByWeeks() {
        assertEquals(LocalDate.of(2026, 10, 3), WeekMath.dates(end).first())
        assertEquals(end, WeekMath.dates(end).last())
        assertEquals(LocalDate.of(2026, 9, 26), WeekMath.dates(end, 1).first())
        assertEquals(LocalDate.of(2026, 10, 2), WeekMath.dates(end, 1).last())
    }

    @Test fun seriesLeavesMissingDaysNullAndSummaryIgnoresThem() {
        val days = listOf(day(end, recovery = 60), day(end.minusDays(2), recovery = 80))
        val s = WeekMath.series(days, WeekMath.dates(end), WeekMetric.RECOVERY::pick)
        assertEquals(7, s.size)
        assertEquals(5, s.count { it == null })
        assertEquals(70.0, WeekMath.summary(s)!!, 1e-9)
        assertNull(WeekMath.summary(List(7) { null }))
        assertEquals(3.0, WeekMath.summary(listOf(1.0, null, 2.0), total = true)!!, 1e-9)
    }

    @Test fun verdictFollowsTheMetricsDirection() {
        assertEquals(WeekMath.Verdict.BETTER, WeekMath.verdict(WeekMetric.RECOVERY, 70.0, 60.0))
        assertEquals(WeekMath.Verdict.WORSE, WeekMath.verdict(WeekMetric.RECOVERY, 50.0, 60.0))
        // Lower resting heart rate is the better week.
        assertEquals(WeekMath.Verdict.BETTER, WeekMath.verdict(WeekMetric.RESTING_HR, 52.0, 55.0))
        assertEquals(WeekMath.Verdict.WORSE, WeekMath.verdict(WeekMetric.RESTING_HR, 58.0, 55.0))
        // Strain is neither: more just means a bigger week.
        assertEquals(WeekMath.Verdict.CHANGED, WeekMath.verdict(WeekMetric.STRAIN, 12.0, 10.0))
        assertEquals(WeekMath.Verdict.SAME, WeekMath.verdict(WeekMetric.SLEEP, 7.0, 7.03))
        assertNull(WeekMath.verdict(WeekMetric.SLEEP, 7.0, null))
    }

    @Test fun numbersAndChangesReadCleanly() {
        assertEquals("64%", WeekMetric.RECOVERY.full(64.2))
        assertEquals("52 bpm", WeekMetric.RESTING_HR.full(52.4))
        assertEquals("7h 12m", WeekMetric.SLEEP.full(7.2))
        assertEquals("8,412", WeekMetric.STEPS.full(8412.0))
        assertEquals("+6%", WeekMetric.RECOVERY.delta(6.0))
        assertEquals("-2 bpm", WeekMetric.RESTING_HR.delta(-2.0))
        assertEquals("+25m", WeekMetric.SLEEP.delta(25 / 60.0))
        assertEquals("-1h 05m", WeekMetric.SLEEP.delta(-65 / 60.0))
        assertEquals("+1.2k", WeekMetric.STEPS.delta(1200.0))
        assertEquals("+1.2", WeekMetric.STRAIN.delta(1.2))
    }

    @Test fun nightsMetCountsOnlyRecordedNights() {
        val days = listOf(day(end, asleepMin = 460), day(end.minusDays(1), asleepMin = 300), day(end.minusDays(2)))
        assertEquals(1 to 2, WeekMath.nightsMet(days, WeekMath.dates(end)))
    }

    @Test fun highlightsOnlyForDataThatExists() {
        assertTrue(weekHighlights(emptyList(), end).isEmpty())
        val days = listOf(day(end, recovery = 81, strain = 9.0), day(end.minusDays(1), recovery = 40, strain = 15.5, workouts = 2))
        val h = weekHighlights(days, end)
        assertEquals(listOf("best", "hardest", "training"), h.map { it.key })
        assertEquals("81%", h[0].value)
        assertEquals(end, h[0].date)
        assertEquals("15.5", h[1].value)
        assertEquals(end.minusDays(1), h[1].date)
        assertEquals("1h 00m", h[2].value)
    }

    @Test fun compareTilesSkipMetricsWithNoReadings() {
        val days = listOf(day(end, recovery = 70, rhr = 50))
        assertEquals(listOf(WeekMetric.RECOVERY, WeekMetric.RESTING_HR), compareMetrics(days, end))
    }

    @Test fun weekRangeShortensWithinAMonth() {
        assertEquals("Oct 3 to 9", weekRange(LocalDate.of(2026, 10, 3), end))
        assertEquals("Sep 29 to Oct 5", weekRange(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 5)))
    }
}
