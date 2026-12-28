package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.StressContext
import dev.watchtracker.domain.StressLevel
import dev.watchtracker.domain.StressPoint
import dev.watchtracker.domain.StressSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StressMathTest {
    private val t0 = Instant.parse("2026-10-08T08:00:00Z")
    private fun at(min: Long, level: Double, context: StressContext = StressContext.OTHER) = StressPoint(t0.plusSeconds(min * 60), level, context)

    @Test fun stressTilesUseIndependentLastReadingsWithinTheSelectedLocalDay() {
        val date = LocalDate.of(2026, 11, 1)
        val zone = ZoneId.of("America/New_York")
        val start = date.atStartOfDay(zone).toInstant()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant()
        val last = HrSample(end.minusSeconds(30), 75)
        val variability = TimedValue(start, 46.0)
        val result = latestStressReadings(date, zone,
            listOf(HrSample(end, 99), last, HrSample(start, 61), HrSample(end.minusSeconds(5), 0)),
            listOf(variability, TimedValue(start.minusSeconds(1), 89.0), TimedValue(end.minusSeconds(1), Double.NaN)),
            end.plusSeconds(60))
        assertEquals(last, result.hr)
        assertEquals(variability, result.hrv)
        assertEquals("Last HRV" to 46.0, result.variability(82.0))
    }

    @Test fun missingAndFutureReadingsNeverReceiveAnAggregateTimestamp() {
        val result = latestStressReadings(LocalDate.of(2026, 10, 8), ZoneId.of("UTC"),
            listOf(HrSample(t0.plusSeconds(4), 63)), listOf(TimedValue(t0.plusSeconds(5), 49.0)), t0)
        assertNull(result.hr)
        assertNull(result.hrv)
        assertEquals("Avg HRV" to 48.0, result.variability(48.0))
        assertNull(result.variability(Double.NaN).second)
    }

    @Test fun bucketsAverageWithinTenMinutes() {
        val b = StressMath.buckets(listOf(at(0, 0.5), at(5, 1.5), at(12, 2.5)))
        assertEquals(2, b.size)
        assertEquals(1.0, b[0].level, 1e-9)
        assertEquals(2.5, b[1].level, 1e-9)
    }

    @Test fun bucketContextIsTheMajority() {
        val b = StressMath.buckets(listOf(at(0, 1.0, StressContext.SLEEP), at(2, 1.0, StressContext.SLEEP), at(4, 1.0)))
        assertEquals(StressContext.SLEEP, b.single().context)
    }

    @Test fun segmentsBreakOnLongGaps() {
        val b = StressMath.buckets(listOf(at(0, 1.0), at(10, 1.0), at(120, 1.0), at(130, 1.0)))
        assertEquals(listOf(2, 2), StressMath.segments(b).map { it.size })
    }

    @Test fun longestRunJoinsShortGapsAndSkipsOtherContexts() {
        val pts = listOf(
            at(0, 0.2), at(10, 0.3), at(20, 0.4), // 0..20 low
            at(30, 1.5), // breaks it
            at(40, 0.1), at(50, 0.1), at(64, 0.2), at(78, 0.3), // 40..78 low, gaps up to 14 min
            at(80, 0.1, StressContext.SLEEP), // ignored
        )
        val run = StressMath.longestRun(pts, StressLevel.LOW)!!
        assertEquals(t0.plusSeconds(40 * 60), run.start)
        assertEquals(Duration.ofMinutes(39), run.length)
    }

    @Test fun longestRunNullWhenLevelNeverSeen() {
        assertNull(StressMath.longestRun(listOf(at(0, 0.2), at(5, 1.2)), StressLevel.HIGH))
    }

    @Test fun usualNeedsThreeDaysBeforeTheDate() {
        val date = LocalDate.of(2026, 10, 8)
        fun day(d: LocalDate, avg: Double) = DayMetrics(
            d, null, null, null, emptyList(), null, null, false, null, null, null, null, null, null, null, emptyList(), emptyList(),
            stress = StressSummary(emptyList(), avg, emptyMap(), null),
        )
        val two = listOf(day(date.minusDays(1), 1.0), day(date.minusDays(2), 2.0), day(date, 3.0))
        assertNull(StressMath.usual(two, date) { it.stress?.average })
        val three = two + day(date.minusDays(3), 3.0) + day(date.minusDays(40), 9.0)
        assertEquals(2.0, StressMath.usual(three, date) { it.stress?.average }!!, 1e-9)
    }

    @Test fun hoursAndMinutes() {
        assertEquals("45 min", hm(45.0))
        assertEquals("3h 05m", hm(185.0))
    }

    @Test fun minutesBeforeCutoffCountsHeldReadings() {
        val zone = java.time.ZoneOffset.UTC
        val s = StressSummary(listOf(at(0, 0.5), at(5, 2.5), at(30, 1.5), at(60, 0.2)), 1.0, emptyMap(), null)
        // 08:00 low holds 5 min, 08:05 high holds 10 (capped), 08:30 medium holds 10 (capped); 09:00 is past the cutoff.
        val m = StressMath.minutesBefore(s, null, java.time.LocalTime.of(8, 45), zone)
        assertEquals(5.0, m[StressLevel.LOW]!!, 1e-9)
        assertEquals(10.0, m[StressLevel.HIGH]!!, 1e-9)
        assertEquals(10.0, m[StressLevel.MEDIUM]!!, 1e-9)
    }
}
