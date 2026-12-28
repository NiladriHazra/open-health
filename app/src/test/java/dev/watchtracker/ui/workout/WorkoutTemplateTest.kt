package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.PlannedExercise
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.WorkoutPlan
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutTemplateTest {
    private val plan = WorkoutPlan("Legs", "", listOf(PlannedExercise("squat", 3, 8, 90, "")))
    private val routine = Routine(12L, plan.name, plan.asRoutine())

    @Test fun cachedPlanCanBeSavedUntilMatchingRoutineExists() {
        assertFalse(plan.isTemplateIn(emptyList()))
        assertTrue(plan.isTemplateIn(listOf(routine)))
    }

    @Test fun differentExerciseTargetsAreNotDuplicates() {
        val changed = routine.copy(exercises = routine.exercises.map { it.copy(reps = 12) })
        assertFalse(plan.isTemplateIn(listOf(changed)))
    }
}
