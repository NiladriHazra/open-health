package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineChangesTest {
    private val first = RoutineExercise("back_squat", 2, 10, restSec = 25, weightKg = 20.0, supersetId = 1,
        targets = listOf(SetTarget(20.0, 10, SetType.WARM_UP), SetTarget(40.0, 6)))
    private val next = first.copy(exerciseId = "romanian_deadlift")
    private val routine = Routine(1L, "Full body", listOf(first, next, first.copy(supersetId = null)))

    @Test fun copiesUseDistinctBoundedNames() {
        assertEquals("Full body copy", routine.copyName(listOf(routine)))
        assertEquals("Full body copy 2", routine.copyName(listOf(routine.copy(name = "Full Body COPY"))))
        val long = routine.copy(name = "a".repeat(40))
        val copy = long.copy(name = long.copyName(emptyList()))
        assertEquals(40, copy.name.length)
        assertEquals("a".repeat(33) + " copy 2", long.copyName(listOf(copy)))
    }

    @Test fun reorderingPreservesDuplicateExercisesAndDoesNotChangeOriginal() {
        val original = routine.exercises
        val moved = original.moveExercise(0, 2)
        assertEquals(listOf(next, first.copy(supersetId = null), first), moved)
        assertEquals(original, moved.moveExercise(2, 0))
        assertSame(first, original.first())
        assertSame(original, original.moveExercise(1, 3))
        assertSame(original, original.moveExercise(-1, 0))
    }

    @Test fun replacementKeepsSetTypesRepsRestAndLinksWithoutTransferringLoad() {
        val replacement = first.replacingWith(requireNotNull(ExerciseLibrary.find("lunge")))
        assertEquals(first.copy(exerciseId = "lunge", weightKg = 0.0,
            targets = listOf(SetTarget(0.0, 10, SetType.WARM_UP), SetTarget(0.0, 6))), replacement)
        assertSame(first, first.replacingWith(requireNotNull(ExerciseLibrary.find(first.exerciseId))))
    }

    @Test fun switchingUnitsResetsRepsButKeepsWarmups() {
        val timed = first.replacingWith(requireNotNull(ExerciseLibrary.find("plank")))
        assertEquals(30, timed.reps)
        assertEquals(listOf(SetTarget(0.0, 30, SetType.WARM_UP), SetTarget(0.0, 30)), timed.targets)
        val lift = timed.replacingWith(requireNotNull(ExerciseLibrary.find("back_squat")))
        assertTrue(lift.targets.all { it.reps == 8 })
    }

    @Test fun muscleSelectionIncludesSecondaryMusclesAndCombinesWithEquipment() {
        val filters = ExerciseFilters(muscles = setOf(Muscle.HAMSTRINGS, Muscle.BICEPS), equipment = setOf(Equipment.BODYWEIGHT))
        assertEquals(listOf("lunge"), filters.search("lunge", ExerciseLibrary.builtIns).map { it.id })
        val source = requireNotNull(ExerciseLibrary.find("arnold_press"))
        assertEquals(2, source.equipmentCount)
    }
}
