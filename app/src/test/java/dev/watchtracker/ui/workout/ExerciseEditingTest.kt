package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.Equipment
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseEditingTest {
    @Test fun blankQueryIncludesEverything() {
        assertEquals(ExerciseLibrary.all.toSet(), ExerciseFilters().search("   ").toSet())
    }

    @Test fun multiSelectUnionsWithinFiltersButIntersectsBetweenFilters() {
        val results = ExerciseFilters(
            groups = setOf(MuscleGroup.ARMS, MuscleGroup.LEGS),
            equipment = setOf(Equipment.BARBELL, Equipment.DUMBBELL),
            types = setOf(Measure.WEIGHT_REPS),
        ).search("  PRESS   bench ")
        assertTrue(results.any { it.name == "Barbell Bench Press" })
        assertTrue(results.any { it.name == "Dumbbell Bench Press" })
        assertTrue(results.all { it.equipment == Equipment.BARBELL || it.equipment == Equipment.DUMBBELL })
        assertEquals(MuscleGroup.ARMS, results.first().group)
    }

    @Test fun secondaryMuscleAndTypeCanBeSearchedTogether() {
        val filters = ExerciseFilters(types = setOf(Measure.SECONDS))
        assertTrue(filters.search("plank obliques").any { it.name == "Plank" })
        assertTrue(filters.search("barbell bench press").isEmpty())
    }

    private val first = LiveSet(40.0, 5, done = true, warmup = true)
    private val second = LiveSet(80.0, 6)
    private val exercise = LiveExercise("lift", 6, 60, listOf(first, second))

    @Test fun duplicatePreservesWarmupAndLoadButNeverCountsAsDone() {
        val updated = exercise.withDuplicateSet(0)
        assertEquals(listOf(first, first.copy(done = false), second), updated.sets)
        assertEquals(listOf(first, second), exercise.sets)
        assertEquals(exercise, updated.withoutSet(1))
    }

    @Test fun invalidSelectionAndRemovingFinalSetAreNoOps() {
        val single = exercise.withoutSet(0)
        assertEquals(listOf(second), single.sets)
        assertSame(single, single.withoutSet(0))
        assertSame(exercise, exercise.withoutSet(-1))
        assertSame(exercise, exercise.withDuplicateSet(2))
    }
}
