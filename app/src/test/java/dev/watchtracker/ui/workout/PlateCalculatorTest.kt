package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.SetTarget
import dev.watchtracker.domain.workout.SetType
import org.junit.Assert.*
import org.junit.Test

class PlateCalculatorTest {
    @Test fun enteringWeightReplacesTheOldLoadAndRespectsDecimalPrecision() {
        assertEquals("3", updateLoadEntry("50", true, '3'))
        assertEquals("0.", updateLoadEntry("50", true, '.'))
        assertEquals("2", updateLoadEntry("0", false, '2'))
        assertEquals("0.25", updateLoadEntry("0.2", false, '5'))
        assertEquals("0.25", updateLoadEntry("0.25", false, '5'))
        assertEquals("0.2", updateLoadEntry("0.2", false, '.'))
        assertEquals("", updateLoadEntry("50", false, 'C'))
        assertEquals("5", updateLoadEntry("50", true, '⌫'))
    }

    @Test fun stepButtonsUseTheSelectedLoadAndRespectBounds() {
        assertEquals("31.25", updateLoadEntry("30", true, '+'))
        assertEquals("0", updateLoadEntry("0.1", true, '−'))
        assertEquals("5000", updateLoadEntry("5000", false, '+'))
        assertEquals("500", updateLoadEntry("500", false, '1'))
    }

    @Test fun machineCanRebalanceForTwoSides() {
        assertEquals(listOf(25.0, 25.0), platesFor(50.0, 0.0, 1))
        assertEquals(listOf(25.0, 5.0), platesFor(30.0, 0.0, 1))
        assertEquals(listOf(15.0), platesFor(30.0, 0.0, 2))
        assertEquals(listOf(15.0), platesFor(50.0, 20.0))
    }

    @Test fun plateInventoryUsesExactLoadEvenWhenGreedyWouldFail() {
        assertEquals(listOf(15.0, 15.0), platesFor(30.0, 0.0, 1, listOf(25.0, 15.0)))
        assertEquals(listOf(20.0), platesFor(41.0, 0.0, 2, listOf(20.0)))
        assertEquals("1.25", kg(1.25))
    }

    @Test fun addingPlatesRespectsBothLimitsAndCountsBothSides() {
        assertTrue(canLoadPlate(4800.0, 2, 100.0, 24))
        assertFalse(canLoadPlate(4801.0, 2, 100.0, 24))
        assertTrue(canLoadPlate(4801.0, 1, 100.0, 39))
        assertFalse(canLoadPlate(400.0, 1, 1.25, 40))
        assertFalse(canLoadPlate(20.0, 1, Double.NaN, 0))
    }

    @Test fun unsupportedInputsAreBounded() {
        assertTrue(platesFor(Double.POSITIVE_INFINITY, 0.0).isEmpty())
        assertTrue(platesFor(15.0, 20.0).isEmpty())
        assertTrue(platesFor(100.0, 20.0, available = emptyList()).isEmpty())
        assertTrue(platesFor(20.0, 0.0, 0).isEmpty())
    }

    @Test fun updatingTemplatePreservesSkippedTargetsAndOnlyAppendsCompletedRows() {
        val item = RoutineExercise("leg_press", 2, 10, weightKg = 40.0, supersetId = 2)
        val routine = Routine(4, "Strength", listOf(item, RoutineExercise("plank", 3, 30)))
        val logged = LiveExercise("leg_press", 10, 90, listOf(
            LiveSet(50.0, 12), LiveSet(55.0, 8, true), LiveSet(35.0, 6, true, type = SetType.DROP),
            LiveSet(30.0, 5),
        ))
        val updated = routine.withCompletedSets(listOf(logged))
        assertEquals(listOf(SetTarget(40.0, 10), SetTarget(55.0, 8), SetTarget(35.0, 6, SetType.DROP)),
            updated.exercises.first().targets)
        assertEquals(item.supersetId, updated.exercises.first().supersetId)
        assertEquals(routine.exercises.last(), updated.exercises.last())
        assertEquals(routine, routine.withCompletedSets(listOf(logged, logged)))
    }

    @Test fun customBarsAndPlatesRespectBothSidesAndConversion() {
        assertEquals(6.0, requireNotNull(enteredWeight("6", false)), .001)
        assertEquals(9.07, requireNotNull(enteredWeight("20", true)), .001)
        assertEquals(2.5, requireNotNull(enteredWeight("2,5", false)), .001)
        assertNull(enteredWeight("NaN", false))
        assertNull(enteredWeight("0", false))
        assertNull(enteredWeight("101", false))
        val stock = WeightInventory(listOf(6.0, 7.0, 11.0), listOf(.5, 2.5, 10.0),
            disabledBars = setOf(7.0), disabledPlates = setOf(2.5))
        assertTrue(stock.valid)
        assertEquals(listOf(6.0, 11.0), stock.enabledBars)
        assertEquals(listOf(10.0, .5), platesFor(27.0, stock.enabledBars.first(), 2, stock.enabledPlates))
        assertFalse(stock.copy(disabledBars = stock.bars.toSet()).valid)
        assertFalse(stock.copy(disabledPlates = stock.plates.toSet()).valid)
    }

    @Test fun autoFillRespectsExistingHistoryAndDifferentSetTypes() {
        val exercise = LiveExercise("leg_press", 8, 120, listOf(
            LiveSet(55.0, 10), LiveSet(45.0, 8), LiveSet(40.0, 6, done = true),
            LiveSet(20.0, 6, type = SetType.DROP), LiveSet(60.0, 8, startedAtActiveMs = 1234L),
        ))
        val updated = exercise.toggleSetAt(0, autofill = true)
        assertTrue(updated.sets.first().done)
        assertEquals(LiveSet(55.0, 10), updated.sets[1])
        assertEquals(exercise.sets.drop(2), updated.sets.drop(2))
        assertEquals(exercise.sets.drop(1), exercise.toggleSetAt(0, false).sets.drop(1))
        assertEquals(updated.sets.drop(1), updated.toggleSetAt(0, true).sets.drop(1))
    }
}
