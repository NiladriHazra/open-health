package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SleepInsightsTest {
    private val date = LocalDate.of(2026, 12, 10)
    private val zone = ZoneId.of("UTC")
    private val start = date.atTime(1, 0).atZone(zone).toInstant()

    @Test fun napStagesAreClippedAndOverlappingMinutesCountOnce() {
        fun span(a: Long, b: Long, stage: SleepStage) = StageSpan(start.plusSeconds(60*a), start.plusSeconds(60*b), stage)
        val nap = SleepSession(start, start.plusSeconds(3600), listOf(
            span(40, 70, SleepStage.LIGHT), span(-1, 10, SleepStage.AWAKE), span(10, 45, SleepStage.SLEEPING),
        ))
        assertEquals(Duration.ofMinutes(50), nap.napAsleep())
        assertEquals(Duration.ofMinutes(60), nap.copy(stages = emptyList()).napAsleep())
    }

    @Test fun scoreBandsIncludeBothBoundariesAndDontAssumeThirtyNights() {
        assertEquals(listOf(1, 2, 1), sleepScoreBands(listOf(69L, 70L, 85L, 86L)))
        assertEquals(listOf(0, 0, 0), sleepScoreBands(emptyList()))
    }

    @Test fun calendarOffsetsDoNotCountMissingDaysAsZero() {
        val readings = (0L..13L).associate { date.minusDays(it) to if (it < 7) 420L else 480L }
        val week = sleepChanges(readings - date.minusDays(1), date).first { it.days == 7 }
        assertEquals(-60L, week.delta)
        assertNull(sleepChanges(readings, date).first { it.days == 30 }.delta)
        assertTrue(sleepChanges(readings.filterKeys { it < date.minusDays(3) }, date).all { it.delta == null })
    }

    @Test fun estimateUsesActualGoalAndCapsCatchUpWhileSchedulesStayIndependent() {
        val sleep = SleepSession(start, start.plusSeconds(5 * 3600L), emptyList())
        val raw = RawHealthData(zone, emptyList(), emptyList(), emptyList(), listOf(sleep),
            emptyList(), emptyList(), emptyList(), emptyMap())
        val settings = UserSettings(sleepNeedHours = 7.5)
        val days = Scoring.buildDays(raw, settings, date, 1)
        fun bed(s: UserSettings) = requireNotNull(Coach.forDay(days.single(), days, date, zone, settings = s).bedtime)
        val estimated = bed(settings)
        val estimate = requireNotNull(estimated.estimate)
        assertEquals(Duration.ofMinutes(450), estimate.goal)
        assertEquals(Duration.ofMinutes(90), estimate.catchUp)
        assertEquals(Duration.ofMinutes(540), estimate.sleepNeeded)
        assertEquals(Duration.ofMinutes(25), estimate.total - estimate.sleepNeeded)
        assertEquals(Duration.ofMinutes(565), estimate.total)
        assertEquals(estimated.timeInBed, estimate.total)
        val scheduled = bed(settings.copy(bedtime = LocalTime.of(22, 0), wakeTime = LocalTime.of(6, 0)))
        assertNull(scheduled.estimate)
        assertEquals(Duration.ofHours(8), scheduled.timeInBed)
    }
}
