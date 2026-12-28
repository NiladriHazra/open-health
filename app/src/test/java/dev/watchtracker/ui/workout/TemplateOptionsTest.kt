package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import org.junit.Assert.*
import org.junit.Test

class TemplateOptionsTest {
    private val home = TemplateSetup(TrainingLevel.BEGINNER, TrainingSpace.HOME, TrainingSpace.HOME.equipment, TemplateGoal.STRENGTH)

    @Test fun pinsIgnoreDeletedOrDuplicateIdsAndPreserveTheRemainingOrder() {
        val routines = (1L..4L).map { Routine(it, "Workout $it", emptyList()) }
        val (pins, rest) = routines.pinnedFirst(listOf(4, 99, 1, 4))
        assertEquals(listOf(4L, 1L), pins.map { it.id })
        assertEquals(listOf(2L, 3L), rest.map { it.id })
        assertEquals(routines, routines.pinnedFirst(listOf(99)).second)
    }

    @Test fun changingLayoutsDoesNotClearPinsAndNewPinsResetExpandedView() {
        val shelf = RoutineShelf(ids = listOf(2L))
        shelf.expanded = true
        shelf.changeLayout()
        assertTrue(shelf.listView)
        assertEquals(listOf(2L), shelf.pins)
        shelf.save(listOf(1L, 3L, 1L))
        assertEquals(listOf(1L, 3L), shelf.pins)
        assertFalse(shelf.expanded)
        assertTrue(shelf.listView)
    }

    @Test fun savedSetupIsBackwardCompatibleAndKeepsExclusions() {
        assertEquals(home, TemplateSetup.decode("BEGINNER|HOME|STRENGTH|BODYWEIGHT"))
        val updated = home.copy(excluded = setOf("crunch", "push_up"))
        assertEquals(updated, TemplateSetup.decode(updated.encode()))
        val all = GuidedTemplate.choices(home.level, home.equipment).map { it.id }.toSet()
        assertNull(TemplateSetup.decode(home.copy(excluded = all).encode()))
    }

    @Test fun exclusionIsAppliedBeforePlanningAndNeverFallsBackToDeniedExercises() {
        val choices = GuidedTemplate.choices(home.level, home.equipment)
        val denied = choices.drop(1).map { it.id }.toSet()
        val draft = requireNotNull(GuidedTemplate.draft(home.level, home.equipment, home.goal, 60, emptySet(),
            TemplateEffort.LIGHT, excluded = denied))
        assertEquals(listOf(choices.first().id), draft.exercises.map { it.exerciseId })
        assertNull(GuidedTemplate.draft(home.level, home.equipment, home.goal, 60, emptySet(), TemplateEffort.LIGHT,
            excluded = denied + choices.first().id))
    }

    @Test fun quickSplitAndCachedPlansRespectChangedExclusions() {
        val original = QuickPlans.build(TrainingSplit.FULL, 60, null)
        val banned = setOf(original.exercises.first().exerciseId)
        assertFalse(original.permits(banned))
        assertTrue(QuickPlans.build(TrainingSplit.FULL, 60, null, banned).permits(banned))
        val all = ExerciseLibrary.builtIns.map { it.id }.toSet()
        assertFalse(QuickPlans.build(TrainingSplit.FULL, 60, null, all).permits(all))
    }
}
