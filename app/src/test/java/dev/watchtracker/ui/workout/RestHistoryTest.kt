package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.Muscle
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

class RestHistoryTest {
    private val controls = WorkoutControls(confirm = false)
    private val live = LiveSession("Test", null, Instant.EPOCH, listOf(
        LiveExercise("back_squat", 8, 60, List(3) { LiveSet(50.0, 8) }),
    ))
    private val resting = live.toggleDoneAt(0, 0, controls, 10_000)

    private fun LiveSession.timed() = exercises.first().sets.map { it.timedRestSec }

    @Test fun earlyStartExcludesPauseAndDoesNotLeakToNextSet() {
        val active = resting.pauseAt(15_000).resumeAt(35_000).startNextSetAt(46_500)
        assertEquals(listOf(16, null, null), active.timed())
        assertNull(active.restOwner)
        assertEquals(active, active.finishRestAt(48_000))
    }

    @Test fun skippingRestKeepsElapsedSecondsAndUndoClearsThem() {
        val skipped = resting.finishRestAt(13_800)
        assertEquals(3, skipped.timed().first())
        assertEquals(listOf(3, null, null, null), skipped.editSetCount(0, 0, true).timed())
        assertNull(skipped.toggleDoneAt(0, 0, controls, 15_000).timed().first())
        assertEquals(0, resting.finishRestAt(10_000).timed().first())
    }

    @Test fun timerEndIsCappedEvenIfHapticsOrAppReturnAreLate() {
        assertEquals(60, resting.finishRestAt(74_000).timed().first())
        assertEquals(60, resting.pauseAt(174_000).timed().first())
        assertEquals(75, resting.copy(restEndMs = 85_000).finishRestAt(175_000).timed().first())
        assertEquals(4, resting.toggleTimerAt(0, 90, 14_000).timed().first())
    }

    @Test fun savingAndReopeningPreserveTheTimedPartOnly() {
        val session = resting.toggleDoneAt(0, 1, controls, 43_000).reviewAt(49_000)
        val file = File.createTempFile("timed", ".json")
        try {
            LiveSessionCodec.write(file, session)
            val reopened = requireNotNull(LiveSessionCodec.read(file))
            assertEquals(session, reopened)
            assertEquals(listOf(33, 6), requireNotNull(reopened.finishedSession()).sets.map { it.timedRestSec })
            val active = reopened.cancelReviewAt(79_000).startNextSetAt(82_000)
            assertEquals(listOf(33, 9, null), active.timed())
        } finally { file.delete() }
    }

    @Test fun noTimerNoRestAndRemovedOwnersDoNotAttributeRestToOtherRows() {
        val noTimer = live.toggleTimerAt(0, 60).toggleDoneAt(0, 0, controls, 0).reviewAt(30_000)
        assertNull(requireNotNull(noTimer.finishedSession()).sets.single().timedRestSec)
        assertEquals(listOf(null, null), resting.editSetCount(0, 0, false).finishRestAt(29_000).timed())
        assertEquals(listOf(null, null, null), resting.copy(restOwner = 1 to 99).finishRestAt(30_000).timed())
    }

    @Test fun groupingExcludesWarmupsIncompleteSetsAndCooldownsWithoutLosingUnknownExercises() {
        val squat = LoggedSet("back_squat", 0, 20.0, 8)
        val session = StrengthSession(1, "A", Instant.EPOCH, null, null, listOf(squat, squat.copy(setIndex = 1),
            squat.copy(type = SetType.WARM_UP), squat.copy(done = false), squat.copy(type = SetType.COOL_DOWN),
            squat.copy(exerciseId = "deleted_custom_movement")))
        assertEquals(listOf(Muscle.QUADS to 2, null to 1), StrengthMath.primaryMuscles(session))
    }
}
