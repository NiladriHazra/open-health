package dev.watchtracker.domain.workout

import org.junit.Assert.*
import org.junit.Test

class GuidedTemplateTest {
    @Test fun shortHomePlanSpreadsWorkWithoutExtraEquipment() {
        val routine = requireNotNull(GuidedTemplate.draft(TrainingLevel.BEGINNER, TrainingSpace.HOME.equipment,
            TemplateGoal.STRENGTH, 15, emptySet(), TemplateEffort.HIGH))
        val moves = routine.exercises.map { requireNotNull(ExerciseLibrary.findBuiltIn(it.exerciseId)) }
        assertTrue(moves.all { it.equipment == Equipment.BODYWEIGHT })
        assertTrue(moves.map { it.group }.distinct().size >= 3)
        assertTrue(RoutineMath.estimateMinutes(routine.exercises) <= 15)
    }

    @Test fun specificFocusNeverFallsBackToAnUnselectedGroup() {
        assertNull(GuidedTemplate.draft(TrainingLevel.EXPERT, setOf(Equipment.BAND),
            TemplateGoal.MUSCLE, 30, setOf(MuscleGroup.CHEST), TemplateEffort.LIGHT))
        val focus = setOf(MuscleGroup.LEGS, MuscleGroup.ARMS)
        val routine = requireNotNull(GuidedTemplate.draft(TrainingLevel.INTERMEDIATE, setOf(Equipment.DUMBBELL),
            TemplateGoal.MUSCLE, 45, focus, TemplateEffort.MODERATE))
        val moves = routine.exercises.map { requireNotNull(ExerciseLibrary.findBuiltIn(it.exerciseId)) }
        assertEquals(focus, moves.map { it.group }.toSet())
        assertTrue(moves.all { it.equipment == Equipment.DUMBBELL })
        assertEquals(moves.size, moves.distinct().size)
    }

    @Test fun experienceAndEffortChangeSetCounts() {
        fun sets(level: TrainingLevel, effort: TemplateEffort) = requireNotNull(
            GuidedTemplate.draft(level, TrainingSpace.LARGE.equipment, TemplateGoal.ENDURANCE, 60,
                setOf(MuscleGroup.CHEST), effort)
        ).exercises.first().sets
        assertTrue(sets(TrainingLevel.EXPERT, TemplateEffort.MODERATE) > sets(TrainingLevel.BEGINNER, TemplateEffort.MODERATE))
        assertTrue(sets(TrainingLevel.INTERMEDIATE, TemplateEffort.HIGH) > sets(TrainingLevel.INTERMEDIATE, TemplateEffort.LIGHT))
    }

    @Test fun impossibleMultiGroupDurationDoesNotDropChoices() {
        assertNull(GuidedTemplate.draft(TrainingLevel.EXPERT, TrainingSpace.LARGE.equipment, TemplateGoal.STRENGTH,
            15, setOf(MuscleGroup.CHEST, MuscleGroup.BACK), TemplateEffort.HIGH))
        assertNull(GuidedTemplate.draft(TrainingLevel.BEGINNER, emptySet(), TemplateGoal.MUSCLE,
            45, emptySet(), TemplateEffort.MODERATE))
    }

    @Test fun savedSetupRejectsMissingOrUnknownEquipment() {
        val setup = TemplateSetup(TrainingLevel.BEGINNER, TrainingSpace.CUSTOM,
            setOf(Equipment.DUMBBELL, Equipment.BARBELL), TemplateGoal.COMPOSITION)
        assertEquals(setup, TemplateSetup.decode(setup.encode()))
        assertNull(TemplateSetup.decode(null))
        assertNull(TemplateSetup.decode(setup.encode().replace("BARBELL", "UNKNOWN")))
        assertNull(TemplateSetup.decode(setup.copy(equipment = emptySet()).encode()))
    }

    @Test fun singleMuscleRequestsDoNotExpandToAnEntireGroup() {
        val selected = setOf(Muscle.BICEPS, Muscle.FOREARMS)
        val routine = requireNotNull(GuidedTemplate.draft(TrainingLevel.BEGINNER, setOf(Equipment.DUMBBELL),
            TemplateGoal.STRENGTH, 35, emptySet(), TemplateEffort.MODERATE, selected))
        val movements = routine.exercises.map { requireNotNull(ExerciseLibrary.findBuiltIn(it.exerciseId)) }
        assertEquals(selected, movements.map { it.primary }.toSet())
        assertTrue(RoutineMath.estimateMinutes(routine.exercises) <= 35)
        assertNull(GuidedTemplate.draft(TrainingLevel.BEGINNER, TrainingSpace.HOME.equipment,
            TemplateGoal.STRENGTH, 35, emptySet(), TemplateEffort.MODERATE, selected))
    }

    @Test fun unavailableOrOverlongTargetsNeverBecomeFullBody() {
        for (minutes in listOf(0, 17, 125)) {
            assertNull(GuidedTemplate.draft(TrainingLevel.BEGINNER, TrainingSpace.LARGE.equipment,
                TemplateGoal.STRENGTH, minutes, emptySet(), TemplateEffort.LIGHT))
        }
        assertNull(GuidedTemplate.draft(TrainingLevel.EXPERT, TrainingSpace.LARGE.equipment,
            TemplateGoal.STRENGTH, 15, emptySet(), TemplateEffort.MAX, setOf(Muscle.BICEPS, Muscle.TRICEPS)))
    }
}
