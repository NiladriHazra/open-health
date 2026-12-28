package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.PrKind
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

class StrengthHistoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val start = Instant.parse("2026-01-31T18:35:00Z")
    private val squat = LoggedSet("back_squat", 0, 45.0, 8)

    private fun session(id: Long, at: Instant, vararg rows: LoggedSet) =
        StrengthSession(id, "Workout", at, at.plusSeconds(900), null, rows.toList())

    @Test fun completeListsIncludeEveryEntryBeyondTheOldCutoffs() {
        val sessions = List(48) { index ->
            session(index.toLong(), start.minusSeconds(86400L * index),
                squat.copy(exerciseId = "custom:$index"), squat)
        }
        val months = strengthMonths(sessions, zone)
        assertEquals(sessions.map { it.id }, months.values.flatten().map { it.id })
        assertEquals(YearMonth.of(2026, 2), months.keys.first())
        assertEquals(YearMonth.of(2026, 1), months.keys.elementAt(1))
        val lifts = summarizeLifts(sessions, emptyList(), zone)
        assertEquals(49, lifts.size)
        assertEquals(48, lifts.first().sets)
        assertEquals(96, lifts.sumOf { it.sets })
        assertEquals("custom:47", lifts.last().id)
    }

    @Test fun workingSetsStayDistinctWhileDailyMaximumMatchesExerciseProgress() {
        val sessions = listOf(
            session(2, start.plusSeconds(3600), squat.copy(weightKg = 70.0, type = SetType.FAILURE)),
            session(1, start, squat, squat.copy(position = 1, type = SetType.DROP),
                squat.copy(weightKg = 250.0, type = SetType.WARM_UP),
                squat.copy(weightKg = 250.0, type = SetType.COOL_DOWN),
                squat.copy(weightKg = 250.0, done = false)),
            session(0, start.minusSeconds(600), squat.copy(weightKg = 40.0)),
        )
        val record = PersonalRecord(squat.exerciseId, PrKind.HEAVIEST, 70.0, null, 2L, start)
        val lift = summarizeLifts(sessions, listOf(record), zone).single()
        assertEquals(4, lift.sets)
        assertEquals(1, lift.records)
        assertEquals(2, lift.dailyMaxKg.size)
        assertEquals(StrengthMath.e1RmHistory(squat.exerciseId, sessions, zone).map { it.second }, lift.dailyMaxKg)
        assertEquals(StrengthMath.epley1Rm(70.0, 8), lift.bestKg, 0.0001)
    }

    @Test fun alternateMeasuresKeepSeparateCountsAndSearchUsesExerciseDetails() {
        val holds = squat.copy(exerciseId = "back_squat:alternate-measure", weightKg = 0.0, reps = 32)
        val lifts = summarizeLifts(listOf(session(1, start, squat, holds)), emptyList(), zone)
        assertEquals(2, lifts.size)
        assertEquals(32, lifts.last().mostReps)
        assertTrue(lifts.first().matchesLift("SQUAT"))
        assertTrue(lifts.first().matchesLift("barbell"))
        assertFalse(lifts.first().matchesLift("dumbbell"))
    }
}
