package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import org.junit.Assert.*
import org.junit.Test

class CustomExercisesTest {
    private val entry = Exercise(
        "custom:123456", "Ava’s plank + reach", Muscle.ABS, listOf(Muscle.OBLIQUES, Muscle.FRONT_DELTS),
        Equipment.BODYWEIGHT, Pattern.COMPOUND, Measure.SECONDS,
    )

    @Test fun duplicateNamesIgnoreSpacingAndCaseButAllowTheSameRecord() {
        val pasted = "  DUMBBELL\t  \u00a0Curl\n "
        val curl = requireNotNull(ExerciseLibrary.findBuiltIn("dumbbell_curl"))
        assertEquals("DUMBBELL Curl", exerciseName(pasted))
        assertTrue(exerciseName(pasted).lowercase() in exerciseNames(listOf(curl), null))
        assertFalse(exerciseName(pasted).lowercase() in exerciseNames(listOf(curl), curl.id))
        assertEquals("", exerciseName(" \n\t"))
    }

    @Test fun copyingAnIsolationLiftKeepsItsPatternUntilMusclesChange() {
        val curl = requireNotNull(ExerciseLibrary.findBuiltIn("dumbbell_curl"))
        assertEquals(Pattern.ISOLATION, customPattern(curl, curl.primary, curl.secondary.toSet()))
        assertEquals(Pattern.COMPOUND, customPattern(curl, Muscle.CHEST, setOf(Muscle.TRICEPS)))
        assertEquals(Pattern.CONDITIONING, customPattern(curl, Muscle.CARDIO, emptySet()))
    }

    @Test fun pairedEquipmentFromAnOlderExerciseCanRemainUnspecified() {
        val curl = requireNotNull(ExerciseLibrary.findBuiltIn("dumbbell_curl"))
        val unknown = EquipmentChoice(Equipment.DUMBBELL)
        assertTrue(unknown in equipmentOptions(curl))
        assertFalse(unknown in equipmentOptions(null))
        assertFalse(unknown in equipmentOptions(curl.copy(equipmentCount = 2)))
        assertEquals(listOf(1, 2), equipmentOptions(null).filter { it.kind == Equipment.DUMBBELL }.map { it.count })
    }

    @Test fun timedAlternateSetsKeepTheirOriginalWeightMode() {
        val machine = entry.copy(equipment = Equipment.MACHINE)
        assertFalse(machine.preservesHistory(Equipment.BAND))
        assertTrue(machine.preservesHistory(Equipment.CABLE))
        assertFalse(entry.preservesHistory(Equipment.DUMBBELL))
        assertTrue(entry.preservesHistory(Equipment.BAND))
        assertTrue(entry.copy(measure = Measure.REPS).preservesHistory(Equipment.MACHINE))
    }

    @Test fun restoresLocalEntryUnderItsExistingIdAfterReopen() {
        val saved = CustomExercises.encode(entry)
        val routine = RoutineExercise(entry.id, 3, 30)
        val previous = ExerciseLibrary.all.filter { it.id.startsWith("custom:") }
        try {
            ExerciseLibrary.restoreCustom(emptyList())
            assertNull(ExerciseLibrary.find(routine.exerciseId))
            ExerciseLibrary.restoreCustom(listOfNotNull(CustomExercises.decode(entry.id, saved)))
            assertEquals(entry, ExerciseLibrary.find(routine.exerciseId))
            assertNull(ExerciseLibrary.findBuiltIn(routine.exerciseId))
            assertTrue(entry in ExerciseFilters(types = setOf(Measure.SECONDS)).search("plank reach"))
        } finally {
            ExerciseLibrary.restoreCustom(previous)
        }
    }

    @Test fun rejectsMalformedDataAndBuiltInKeys() {
        assertNull(CustomExercises.decode(entry.id, "invalid JSON"))
        assertNull(CustomExercises.decode(entry.id, "{}"))
        val builtIn = ExerciseLibrary.builtIns.first()
        assertNull(CustomExercises.decode(builtIn.id, CustomExercises.encode(entry)))
        assertEquals(builtIn, ExerciseLibrary.find(builtIn.id))
    }

    @Test fun preservesWeightedCustomExerciseAndEquipment() {
        val weighted = entry.copy(equipment = Equipment.DUMBBELL, measure = Measure.WEIGHT_REPS)
        assertEquals(weighted, CustomExercises.decode(weighted.id, CustomExercises.encode(weighted)))
        val pair = weighted.copy(equipmentCount = 2)
        assertEquals(pair, CustomExercises.decode(pair.id, CustomExercises.encode(pair)))
        assertEquals("Dumbbell (Double)", pair.equipmentLabel)
        assertEquals(listOf(pair), ExerciseFilters(equipment = setOf(Equipment.DUMBBELL)).search("double", listOf(pair)))
    }
}
