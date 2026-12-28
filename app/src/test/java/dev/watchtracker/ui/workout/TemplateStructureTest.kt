package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import org.junit.Assert.*
import org.junit.Test

class TemplateStructureTest {
    @Test fun preferencesAreOptInAndSurviveRoundTrip() {
        val flags = TemplateStructure(warm = true, cool = true, pairs = true)
        assertEquals(flags, TemplateStructure.decode(flags.encode()))
        assertEquals(TemplateStructure(), TemplateStructure.decode("x0111"))
        assertEquals(TemplateStructure(), TemplateStructure.decode(null))
    }

    @Test fun structurePreservesMovementAndAtLeastOneWorkingSet() {
        val routine = Routine(0, "Core", listOf(RoutineExercise("crunch", 2, 12),
            RoutineExercise("plank", 1, 30), RoutineExercise("bodyweight_squat", 2, 10)))
        assertEquals(routine, TemplateStructure().apply(routine))
        val plan = TemplateStructure(true, true, true, true, true).apply(routine).exercises
        assertEquals(routine.exercises.map { it.exerciseId }, plan.map { it.exerciseId })
        assertEquals(listOf(1, 1, null), plan.map { it.supersetId })
        assertEquals(SetType.WARM_UP, plan.first().target(0).type)
        assertEquals(SetType.COOL_DOWN, plan.last().target(1).type)
        assertTrue(plan.all { row -> row.targets.any { it.type == SetType.NORMAL } })
    }

    @Test fun advancedTypesStayOnWeightedIsolationMovements() {
        val isolation = ExerciseLibrary.builtIns.first { it.pattern == Pattern.ISOLATION && it.measure == Measure.WEIGHT_REPS }
        val plan = Routine(0L, "Arms", List(2) { RoutineExercise(isolation.id, 3, 10) })
        val rows = TemplateStructure(drop = true, failure = true).apply(plan).exercises
        assertEquals(SetType.DROP, rows.first().target(2).type)
        assertEquals(SetType.FAILURE, rows.last().target(2).type)
    }
}
