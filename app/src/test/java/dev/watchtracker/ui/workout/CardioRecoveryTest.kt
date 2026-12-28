package dev.watchtracker.ui.workout

import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.domain.Workout
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioType
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class CardioRecoveryTest {
    private val end = Instant.parse("2026-12-18T23:59:30Z")
    private val start = end.minusSeconds(1800)
    private fun reading(seconds: Long, bpm: Int) = HrSample(end.plusSeconds(seconds), bpm)

    @Test fun closestMinuteSampleShowsActualDurationAndKeepsRises() {
        val samples = listOf(reading(63, 118), reading(2, 143), reading(59, 121), reading(90, 107))
        val result = requireNotNull(minuteRecovery(end, samples, emptyList()))
        assertEquals(22, result.drop)
        assertEquals(57L, result.seconds)
        assertEquals(-3, minuteRecovery(end, listOf(reading(0, 134), reading(60, 137)), emptyList())?.drop)
    }

    @Test fun sparseAndConflictingSamplesCannotProduceARecovery() {
        fun measure(vararg samples: HrSample) = minuteRecovery(end, samples.toList(), emptyList())
        assertNull(measure(reading(-1, 140), reading(60, 120)))
        assertNull(measure(reading(6, 140), reading(60, 120)))
        assertNull(measure(reading(0, 140), reading(66, 120)))
        assertNull(measure(reading(5, 140), reading(55, 120)))
        assertNull(measure(reading(0, 140), reading(60, 120), reading(60, 130)))
    }

    @Test fun nextActivityCutsOffRecoveryEvenAtTheTargetTimestamp() {
        val next = WorkoutSummary(end.plusSeconds(60), end.plusSeconds(600), "Run", null, null, null, null)
        val samples = listOf(reading(0, 145), reading(60, 117))
        assertNull(minuteRecovery(end, samples, listOf(next)))
        assertNull(minuteRecovery(end, samples, listOf(next.copy(start = end.minusSeconds(2)))))
    }

    @Test fun midnightUsesBothDaysButOnlyForTheRecordedSessionAndCurrentMonthWindow() {
        val zone = ZoneOffset.UTC
        val today = end.atZone(zone).toLocalDate().plusDays(1)
        val raw = RawHealthData(zone, listOf(reading(0, 145), reading(60, 117)),
            emptyList(), emptyList(), emptyList(), listOf(Workout(start, end, "Run", null)),
            emptyList(), emptyList(), emptyMap())
        val days = Scoring.buildDays(raw, UserSettings(), today, 2)
        val session = CardioSession("run", CardioSource.HEALTH_CONNECT, CardioType.RUN, "Run",
            start, end, null, null, emptyList(), emptyList())
        assertEquals(28, recoveryReadings(days, listOf(session, session), today, zone).single().pulse.drop)
        assertTrue(recoveryReadings(days.take(1), listOf(session), today, zone).isEmpty())
        assertTrue(recoveryReadings(days, listOf(session.copy(start = start.minusSeconds(3))), today, zone).isEmpty())
        assertTrue(recoveryReadings(days, listOf(session), today.plusDays(29), zone).isEmpty())
    }
}
