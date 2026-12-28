package dev.watchtracker.ui.workout

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LiveReorderTest {
    private val working = LiveExercise(
        "leg_press", 8, 180,
        listOf(LiveSet(40.0, 8, done = true), LiveSet(45.0, 8), LiveSet(50.0, 8)),
    )
    private val next = LiveExercise("plank", 30, 60, listOf(LiveSet(0.0, 30)))
    private val repeat = LiveExercise("leg_press", 12, 120, listOf(LiveSet(30.0, 12)))
    private val initial = LiveSession("Strength", 7, Instant.EPOCH, listOf(working, next, repeat))

    @Test fun movingTheActiveSetKeepsItsClockUntilComplete() {
        val active = initial.startNextSetAt(20_000)
        val moved = active.reordered(listOf(1, 2, 0))
        assertEquals(2 to 1, moved.nextSet())
        assertSame(active.exercises[0], moved.exercises[2])
        assertSame(moved, moved.startNextSetAt(45_000))
        assertEquals(20_000L, requireNotNull(moved.exercises[2].sets[1].startedAtActiveMs))
        val completed = moved.copy(exercises = moved.exercises.mapIndexed { i, ex ->
            if (i == 2) ex.toggleSetAt(1, autofill = false) else ex
        })
        assertEquals(0 to 0, completed.nextSet())
        assertEquals(2, completed.doneSets)
        assertEquals(680.0, completed.volumeKg, 0.0)
    }

    @Test fun pausedRestAndRepeatedExerciseTargetsSurviveReorder() {
        val paused = initial.copy(restStartMs = 10_000, restEndMs = 70_000).pauseAt(24_000)
        val moved = paused.reordered(listOf(2, 1, 0))
        assertEquals(paused.copy(exercises = listOf(repeat, next, working)), moved)
        assertEquals(0 to 0, moved.nextSet())
        assertEquals(46_000L, requireNotNull(moved.resumeAt(50_000).restEndMs) - 50_000)
        assertEquals(paused, moved.reordered(listOf(2, 1, 0)))
    }

    @Test fun reorderedSupersetsFollowRoundOrderAndKeepLoggedPositions() {
        val group = initial.copy(exercises = listOf(working.copy(supersetId = 2), next.copy(supersetId = 2), repeat))
        val moved = group.reordered(listOf(1, 2, 0))
        assertEquals(0 to 0, moved.nextSet())
        val complete = moved.copy(exercises = listOf(moved.exercises[0].toggleSetAt(0, false), repeat, moved.exercises[2]))
        assertEquals(2 to 1, complete.nextSet())
        val saved = requireNotNull(complete.reviewAt(60_000).finishedSession())
        assertEquals(listOf("plank", "leg_press"), saved.sets.map { it.exerciseId })
        assertEquals(listOf(0, 1), saved.sets.map { it.position })
        assertEquals(listOf(2, 2), saved.sets.map { it.supersetId })
    }

    @Test fun malformedOrdersAndFrozenWorkoutsCannotLoseSets() {
        for (order in listOf(listOf(1, 0), listOf(2, 0, 2), listOf(-1, 0, 1), listOf(0, 2, 3), listOf(0, 1, 2))) {
            assertSame(initial, initial.reordered(order))
        }
        val frozen = initial.requestFinishAt(80_000)
        assertSame(frozen, frozen.reordered(listOf(1, 2, 0)))
    }
}
