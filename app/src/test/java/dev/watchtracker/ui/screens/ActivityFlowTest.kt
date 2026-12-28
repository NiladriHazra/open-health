package dev.watchtracker.ui.screens

import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.Workout
import dev.watchtracker.domain.WorkoutLap
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.ui.workout.ActivityAmount
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ActivityFlowTest {
    private val start = Instant.parse("2026-12-18T23:59:00Z")
    private val midnight = start.plusSeconds(60)
    private val end = midnight.plusSeconds(60)
    private val row = WorkoutSummary(start, end, "Walking", "Around the block", 125, 141, null)

    @Test fun switchingUnitsPreservesThePhysicalAmount() {
        val energy = ActivityAmount.ENERGY
        val distance = ActivityAmount.DISTANCE
        assertEquals("836.8", energy.convert("200", true))
        assertEquals("200", energy.convert("836.8", false))
        assertEquals("1", distance.convert("1.609344", true))
        assertEquals("1.609344", distance.convert("1", false))
        assertEquals("", distance.convert("", true))
        assertEquals("", energy.convert("Infinity", false))
    }

    @Test fun optionalFieldsRespectManualActivityLimits() {
        assertTrue(ActivityAmount.ENERGY.valid(""))
        assertTrue(ActivityAmount.ENERGY.valid("0"))
        assertFalse(ActivityAmount.ENERGY.valid("1000000"))
        assertTrue(ActivityAmount.DISTANCE.valid("0.001"))
        assertFalse(ActivityAmount.DISTANCE.valid("0"))
        assertFalse(ActivityAmount.DISTANCE.valid("NaN"))
        assertFalse(ActivityAmount.DISTANCE.valid("."))
    }

    @Test fun midnightSessionDoesNotBorrowRecoveryOrNeighbouringSamples() {
        val session = row.toCardio(listOf(
            HrSample(start.minusSeconds(1), 79), HrSample(end, 141), HrSample(midnight, 130),
            HrSample(start, 120), HrSample(midnight.plusSeconds(4), 0),
        ))
        assertEquals(listOf(120, 130), session.heartRate.map { it.bpm })
        assertEquals(CardioType.WALK, session.type)
        assertEquals(125, row.toCardio(emptyList()).avgHr)
        assertTrue(activitySplits(row, session).isEmpty())
    }

    @Test fun recoveryUsesOnlyDistinctUnambiguousSamplesWithinTwoMinutes() {
        val first = HrSample(end.plusSeconds(30), 142)
        val last = HrSample(end.plusSeconds(120), 119)
        val samples = listOf(last, first, first, HrSample(end.minusSeconds(1), 155),
            HrSample(end.plusSeconds(60), 133), HrSample(end.plusSeconds(60), 141),
            HrSample(end.plusSeconds(90), 0), HrSample(end.plusSeconds(121), 117))
        assertEquals(listOf(first, last), postWorkoutPulse(end, samples, listOf(row)))
        assertEquals(listOf(HrSample(end, 146)), postWorkoutPulse(end, listOf(HrSample(end, 146)), listOf(row)))
    }

    @Test fun recoveryStopsAsSoonAsAnotherWorkoutBegins() {
        val next = row.copy(start = end.plusSeconds(45), end = end.plusSeconds(165))
        val samples = listOf(0L, 10L, 30L, 45L, 60L, 120L).map { HrSample(end.plusSeconds(it), 125) }
        assertEquals(samples.take(3), postWorkoutPulse(end, samples, listOf(row, next)))
        assertTrue(postWorkoutPulse(end, samples, listOf(row, next.copy(start = end.minusSeconds(3)))).isEmpty())
    }

    @Test fun pulseAveragesIncludeEveryReadingWithinEachHalfOpenLap() {
        val workout = Workout(start, end, "Walking", row.title, laps = listOf(
            WorkoutLap(start, midnight, 50.0), WorkoutLap(midnight, midnight.plusSeconds(20), 40.0),
            WorkoutLap(midnight, end, 90.0), WorkoutLap(end.minusSeconds(5), end, 5.0)
        ))
        val logged = row.copy(source = workout)
        val session = logged.toCardio(listOf(HrSample(midnight, 130), HrSample(start, 125),
            HrSample(midnight.plusSeconds(20), 150), HrSample(midnight, 140)))
        assertEquals(listOf(125, 135, 140, null), activitySplits(logged, session).map { it.avgHr })
    }

    @Test fun lapsUseTimeOrderExcludeInvalidIntervalsAndAssignBoundaryPulseOnce() {
        val workout = Workout(start, end, "Walking", row.title, laps = listOf(
            WorkoutLap(midnight, end, 90.0), WorkoutLap(start, end, 0.0),
            WorkoutLap(start.minusSeconds(1), midnight, 100.0), WorkoutLap(start, midnight, 110.0),
            WorkoutLap(end, end, 30.0),
        ))
        val logged = row.copy(source = workout)
        val session = logged.toCardio(listOf(HrSample(start, 120), HrSample(midnight, 130)))
        val splits = activitySplits(logged, session)
        assertEquals(listOf(1, 2), splits.map { it.index })
        assertEquals(listOf(110.0, 90.0), splits.map { it.distanceM })
        assertEquals(listOf(120, 130), splits.map { it.avgHr })
    }
}
