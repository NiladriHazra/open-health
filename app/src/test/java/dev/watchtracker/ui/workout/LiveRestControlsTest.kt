package dev.watchtracker.ui.workout

import java.io.File
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class LiveRestControlsTest {
    private val automatic = WorkoutControls(confirm = false)
    private val initial = LiveSession("Strength", null, Instant.EPOCH, listOf(
        LiveExercise("leg_press", 8, 180, listOf(LiveSet(40.0, 8, restSec = 90))),
        LiveExercise("dumbbell_bench_press", 8, 60, listOf(LiveSet(10.0, 8))),
    ))

    @Test fun disablingUpcomingExerciseLeavesThePreviousCountdownRunning() {
        val resting = initial.toggleDoneAt(0, 0, automatic, 10_000L)
        assertEquals(1 to 0, resting.nextSet())
        assertEquals(0 to 0, resting.restOwner)
        assertEquals(100_000L, resting.restEndMs)
        val pendingOff = resting.toggleTimerAt(1, 120)
        assertEquals(resting.restEndMs, pendingOff.restEndMs)
        assertEquals(0, pendingOff.exercises[1].restSec)
        val stopped = pendingOff.pauseAt(20_000L).toggleTimerAt(0, 120).resumeAt(30_000L)
        assertNull(stopped.restStartMs)
        assertNull(stopped.restEndMs)
        assertNull(stopped.restOwner)
        assertEquals(0, stopped.exercises[0].restAfter(0))
        val restored = stopped.toggleTimerAt(0, 120)
        assertEquals(180, restored.exercises[0].restSec)
        assertEquals(90, restored.exercises[0].restAfter(0))
        assertNull(restored.restEndMs)
    }

    @Test fun confirmationRequiresActualStartAndStillAllowsUndo() {
        val confirm = WorkoutControls(confirm = true)
        assertSame(initial, initial.toggleDoneAt(1, 0, confirm, 100L))
        val started = initial.startNextSetAt(500L)
        assertSame(started, started.toggleDoneAt(1, 0, confirm, 1_000L))
        val completed = started.toggleDoneAt(0, 0, confirm, 2_000L)
        assertEquals(1, completed.doneSets)
        assertEquals(0, completed.toggleDoneAt(0, 0, confirm, 3_000L).doneSets)
        assertNull(completed.startNextSetAt(3_000L).restOwner)
        assertNull(completed.pauseAt(100_000L).restOwner)
        val paused = completed.pauseAt(3_000L)
        assertSame(paused, paused.toggleDoneAt(1, 0, automatic, 4_000L))
        assertEquals(1 to 0, initial.toggleDoneAt(1, 0, automatic, 1_000L).restOwner)
    }

    @Test fun reorderedOrDuplicatedRowsKeepTheCountdownOnItsOwnSet() {
        val resting = initial.editSetCount(0, 0, duplicate = true)
            .toggleDoneAt(0, 1, automatic, 100L).reordered(listOf(1, 0))
        assertEquals(1 to 1, resting.restOwner)
        val duplicated = resting.editSetCount(1, 0, duplicate = true)
        assertEquals(1 to 2, duplicated.restOwner)
        assertEquals(1 to 1, duplicated.editSetCount(1, 0, duplicate = false).restOwner)
        assertNull(duplicated.editSetCount(1, 2, duplicate = false).restEndMs)
    }

    @Test fun disabledDurationAndOwnerSurviveDraftRestore() {
        val file = File.createTempFile("rest-options", ".json")
        try {
            val draft = initial.toggleDoneAt(0, 0, automatic, 3_000L).toggleTimerAt(1, 120)
            LiveSessionCodec.write(file, draft)
            val restored = requireNotNull(LiveSessionCodec.read(file))
            assertEquals(draft, restored)
            assertEquals(60, restored.toggleTimerAt(1, 120).exercises[1].restSec)
            assertNull(restored.toggleTimerAt(0, 120).restEndMs)
        } finally {
            file.delete()
        }
    }

    @Test fun restUsesTwoMinuteDigitsWithoutChangingTheDurationKeypad() {
        assertEquals("00:30", restDuration(30))
        assertEquals("02:10", restDuration(130))
        assertEquals("120:00", restDuration(7200))
        assertEquals("0:30", setDuration(30))
    }
}
