package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.SetTarget
import dev.watchtracker.domain.workout.SetType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RoutineDraftTest {
    @Test fun recreationKeepsRepeatedRowsOrderAndSetOverrides() {
        val lift = RoutineExercise("back_squat", 2, 8, 120, 40.5, 3, listOf(
            SetTarget(20.25, 10, SetType.WARM_UP, 90), SetTarget(40.5, 8, SetType.NORMAL)))
        val items = listOf(EditItem(11, lift), EditItem(3, lift.copy(restSec = 0)),
            EditItem(20, RoutineExercise("plank", 1, 60, 0)))
        assertEquals(items, decodeRoutineDraft(encodeRoutineDraft(items)))
        assertTrue(decodeRoutineDraft(encodeRoutineDraft(emptyList())).isEmpty())
    }

    @Test fun failedWritesCanRetryAndCancellationPropagates() = runBlocking {
        assertFalse(commitRoutine { error("Write failed") })
        assertTrue(commitRoutine { })
        try {
            commitRoutine { throw CancellationException("Editor closed") }
            fail("Cancellation was swallowed")
        } catch (_: CancellationException) {
            // Cancelled editors must not issue a new navigation event.
        }
    }

    @Test fun onlyWorkingSetsInheritPreviousWeightWhenNoLoadWasEntered() {
        val targets = listOf(SetTarget(0.0, 8, SetType.WARM_UP), SetTarget(0.0, 8, SetType.NORMAL),
            SetTarget(0.0, 8, SetType.DROP), SetTarget(12.5, 8, SetType.DROP), SetTarget(0.0, 5, SetType.COOL_DOWN))
        val item = RoutineExercise("bench", targets.size, 8, targets = targets)
        val live = LiveExercise("bench", item.reps, 60, List(item.sets) { LiveSet(45.0, 7) }).withTargets(item)
        assertEquals(listOf(0.0, 45.0, 0.0, 12.5, 0.0), live.sets.map { it.weightKg })
    }
}
