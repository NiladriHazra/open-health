package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.RoutineMath
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupersetsTest {
    @Test fun createEditAndUnlinkKeepOtherGroupsAndPositions() {
        val original = listOf(null, 1, null, 1, null)
        val linked = supersetLinks(original, 0, setOf(1, 2, 4))
        assertEquals(listOf(2, 1, 2, 1, 2), linked)
        val edited = supersetLinks(linked, 0, setOf(4))
        assertEquals(listOf(2, 1, null, 1, 2), edited)
        assertEquals(original, supersetLinks(edited, 4, emptySet()))
        assertEquals(listOf(1, null, 1, null), normalizedLinks(edited.drop(1)))
    }

    private fun movement(id: String, group: Int?, vararg completed: Boolean) =
        LiveExercise(id, 8, 90, completed.map { LiveSet(10.0, 8, it) }, group)

    private fun live(vararg moves: LiveExercise) = LiveSession("Tests", null, Instant.EPOCH, moves.toList())

    @Test fun exercisePreviewFollowsTheQueueWithoutRepeatingTheActiveCircuit() {
        val session = live(movement("done", null, true), movement("squat", 1, false),
            movement("row", 1, false), movement("press", null, true, false))
        assertEquals(3, session.upcomingExercise(session.nextSet()?.first))
        assertEquals(1, session.upcomingExercise(3))
        assertEquals(1, live(movement("squat", null, false), movement("squat", null, false)).upcomingExercise(0))
        assertNull(live(movement("squat", null, false)).upcomingExercise(0))
        assertNull(session.upcomingExercise(null))
    }

    @Test fun roundsHandleUnequalSetCountsAndNonAdjacentExercises() {
        val first = movement("a", 1, true, false, false)
        val outside = movement("b", null, false)
        val half = live(first, outside, movement("c", 1, false, false))
        assertEquals(2 to 0, half.nextSet())
        assertFalse(half.roundComplete(0, 0))
        val full = live(first, outside, movement("c", 1, true, false))
        assertEquals(0 to 1, full.nextSet())
        assertTrue(full.roundComplete(2, 0))
        val tail = live(movement("a", 1, true, true, false), outside, movement("c", 1, true, true))
        assertEquals(0 to 2, tail.nextSet())
        val complete = live(movement("a", 1, true, true, true), outside, movement("c", 1, true, true))
        assertTrue(complete.roundComplete(0, 2))
        assertEquals(1 to 0, complete.nextSet())
        assertNull(live(movement("a", null, true)).nextSet())
    }

    @Test fun estimatesOneRestPerRound() {
        val pair = listOf(RoutineExercise("a", 3, 8), RoutineExercise("b", 3, 8))
        assertEquals(13, RoutineMath.estimateMinutes(pair))
        assertEquals(10, RoutineMath.estimateMinutes(pair.map { it.copy(supersetId = 1) }))
    }

    @Test fun liveWorkoutRoundTripAndPreSupersetFiles() {
        val file = File.createTempFile("ow-circuit-", ".json")
        try {
            val draft = live(movement("a", 2, true, false), movement("a", 2, false, false))
            LiveSessionCodec.write(file, draft)
            assertEquals(draft, LiveSessionCodec.read(file))
            val old = live(movement("old", null, true))
            LiveSessionCodec.write(file, old)
            assertFalse(file.readText().contains("supersetId"))
            assertEquals(old, LiveSessionCodec.read(file))
        } finally {
            file.delete()
        }
    }
}
