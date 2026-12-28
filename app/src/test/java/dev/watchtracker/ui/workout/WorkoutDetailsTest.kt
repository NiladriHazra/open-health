package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import org.junit.Assert.*
import org.junit.Test

class WorkoutDetailsTest {
    @Test fun changingMeasureKeepsLoadsAndSeparatesLoggedUnits() {
        val base = RoutineExercise("arm_circles", 2, 10)
            .withTargets(listOf(SetTarget(1.0, 10, SetType.WARM_UP), SetTarget(2.0, 12)))
        val timed = base.changeMeasure(TargetKind.DURATION, 120.0)
        assertEquals(Measure.SECONDS, ExerciseLibrary.find(timed.exerciseId)?.measure)
        assertEquals(listOf(120, 120), timed.targets.map { it.reps })
        assertEquals(listOf(1.0, 2.0), timed.targets.map { it.weightKg })
        assertEquals(SetType.WARM_UP, timed.target(0).type)
        assertTrue(RoutineMath.estimateMinutes(listOf(timed)) > RoutineMath.estimateMinutes(listOf(base)))
        assertEquals(0.0, LoggedSet(timed.exerciseId, 0, 2.0, 120).volumeKg, 0.0)
        val reverted = timed.changeMeasure(TargetKind.REPS, 10.0)
        assertEquals(base.exerciseId, reverted.exerciseId)
        assertEquals(listOf(10, 10), reverted.targets.map { it.reps })
        assertEquals(20.0, LoggedSet(reverted.exerciseId, 0, 2.0, 10).volumeKg, 0.0)
    }

    @Test fun archivedExerciseStaysAvailableToTemplatesAndHistoryOnly() {
        val previous = ExerciseLibrary.all.filter { it.id.startsWith("custom:") }
        val exercise = Exercise("custom:review", "Custom curl", Muscle.BICEPS, emptyList(),
            Equipment.DUMBBELL, Pattern.ISOLATION)
        try {
            ExerciseLibrary.restoreCustom(listOf(exercise))
            val timedId = ExerciseLibrary.withDuration(exercise.id, true)
            val edited = exercise.copy(name = "My curl")
            ExerciseLibrary.restoreCustom(listOf(edited), setOf(edited.id))
            assertFalse(ExerciseLibrary.all.any { it.id == edited.id })
            assertTrue(ExerciseLibrary.search("My curl").isEmpty())
            assertEquals(edited, ExerciseLibrary.find(exercise.id))
            assertEquals(Measure.SECONDS, ExerciseLibrary.find(timedId)?.measure)
            assertEquals("My curl", ExerciseLibrary.find(timedId)?.name)
        } finally {
            ExerciseLibrary.restoreCustom(previous)
        }
    }

    @Test fun milesConvertPaceAndSpeedInOppositeDirections() {
        assertEquals(1.0, DistanceUnit.MILES.fromKm(1.609344), 1e-8)
        assertEquals(10.0, DistanceUnit.MILES.fromKm(16.09344), 1e-8)
        assertEquals(482.8032, DistanceUnit.MILES.pace(300.0), 1e-8)
        assertEquals(300.0, DistanceUnit.KM.pace(300.0), 1e-8)
        assertEquals(16.09344, DistanceUnit.KM.fromKm(16.09344), 1e-8)
    }
}
