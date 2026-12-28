package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.StrengthSession
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Duration
import java.time.Instant

class WorkoutTimingTest {
    private val draft = LiveSession("Leg day", 12L, Instant.EPOCH,
        listOf(LiveExercise("squat", 8, 60, listOf(LiveSet(20.0, 8, done = true), LiveSet(20.0, 8)))),
        restStartMs = 10_000, restEndMs = 70_000)

    @Test fun resumeBarKeepsPausedAndReviewClocksStill() {
        assertEquals("Set 2", draft.resumeLabel())
        assertEquals("Rest 0:01", draft.resumeTime(69_999))
        assertEquals("1:10", draft.resumeTime(70_000))
        val paused = draft.pauseAt(22_000)
        assertEquals("Paused", paused.resumeLabel())
        assertEquals("0:22", paused.resumeTime(155_000))
        val review = draft.reviewAt(26_000)
        assertEquals("Review workout", review.resumeLabel())
        assertEquals("0:26", review.resumeTime(155_000))
    }

    @Test fun resumeBarDistinguishesAnEmptySessionFromAllSetsDone() {
        assertEquals("In progress", draft.copy(exercises = emptyList()).resumeLabel())
        val done = draft.exercises.first().copy(sets = listOf(LiveSet(20.0, 8, done = true)))
        assertEquals("All sets done", draft.copy(exercises = listOf(done)).resumeLabel())
    }

    @Test fun pauseStopsBothTimersAndRepeatedCallsDoNotDoubleCount() {
        val paused = draft.pauseAt(22_000)
        assertEquals(paused, paused.pauseAt(33_000))
        assertEquals(22_000L, paused.elapsed(90_000).toMillis())
        val resumed = paused.resumeAt(92_000)
        assertEquals(22_000L, resumed.elapsed(92_000).toMillis())
        assertEquals(48_000L, requireNotNull(resumed.restEndMs) - 92_000)
        assertEquals(60_000L, requireNotNull(resumed.restEndMs) - requireNotNull(resumed.restStartMs))
        assertEquals(resumed, resumed.resumeAt(99_000))
        val again = resumed.pauseAt(102_000).resumeAt(122_000)
        assertEquals(35_000L, again.elapsed(125_000).toMillis())
        assertNull(again.pauseAt(165_000).restEndMs)
    }

    @Test fun cancellingTheEffortSheetRestoresPausedOrRunningState() {
        val running = draft.reviewAt(26_000).cancelReviewAt(36_000)
        assertFalse(running.paused)
        assertEquals(26_000L, running.elapsed(36_000).toMillis())
        assertEquals(80_000L, requireNotNull(running.restEndMs))
        val paused = draft.pauseAt(20_000).reviewAt(26_000).cancelReviewAt(36_000)
        assertTrue(paused.paused)
        assertEquals(draft.pauseAt(20_000), paused)
    }

    @Test fun finishingAfterReopeningKeepsTheSelectedEffortAndOnlyCompletedSets() {
        val file = File.createTempFile("paused", ".json")
        try {
            val review = draft.pauseAt(22_000).resumeAt(32_000).reviewAt(57_000).copy(effort = 7)
            LiveSessionCodec.write(file, review)
            val restored = requireNotNull(LiveSessionCodec.read(file))
            assertEquals(review, restored)
            val saved = requireNotNull(restored.finishedSession())
            assertEquals(7, requireNotNull(saved.effort))
            assertEquals(1, saved.sets.size)
            assertEquals(Duration.ofSeconds(57), saved.totalDuration)
            assertEquals(Duration.ofSeconds(47), saved.activeDuration)
            assertEquals("0:47", saved.shareCard().values.toMap()["Duration"])
        } finally {
            file.delete()
        }
    }

    @Test fun emptyDraftCannotBeSavedAndRatingIsOptional() {
        assertNull(draft.finishedSession())
        val empty = draft.copy(exercises = emptyList())
        assertEquals(empty, empty.reviewAt(14_000))
        assertNull(empty.reviewAt(14_000).finishedSession())
        val archived = requireNotNull(draft.pauseAt(24_000).reviewAt(40_000).finishedSession())
        assertNull(archived.effort)
        assertEquals(Duration.ofSeconds(24), archived.activeDuration)
        assertEquals(Duration.ofSeconds(40), archived.totalDuration)
    }

    @Test fun olderSessionsUseTotalTimeAndHaveNoEffort() {
        val old = StrengthSession(1L, "Earlier session", Instant.EPOCH, Instant.ofEpochSecond(300), null, emptyList())
        assertEquals(Duration.ofMinutes(5), old.activeDuration)
        assertNull(old.effort)
        assertEquals(Duration.ZERO, old.copy(activeMs = -1).activeDuration)
        assertEquals(old.totalDuration, old.copy(activeMs = Long.MAX_VALUE).activeDuration)
    }

    @Test fun dialMapsLowerLeftThroughTopToLowerRight() {
        assertEquals(1, effortFromPoint(-1f, 1f))
        assertTrue(effortFromPoint(0f, -1f) in 5..6)
        assertEquals(10, effortFromPoint(1f, 1f))
    }

    @Test fun finishConfirmationRequiresAnExplicitChoiceAndCancelRestoresTimers() {
        val request = draft.requestFinishAt(25_000)
        assertTrue(request.confirmingFinish)
        assertNull(request.finishedSession())
        assertEquals(request, request.requestFinishAt(32_000))
        assertEquals(25_000L, request.elapsed(39_000).toMillis())
        val resumed = request.cancelReviewAt(40_000)
        assertFalse(resumed.confirmingFinish)
        assertFalse(resumed.paused)
        assertEquals(25_000L, resumed.elapsed(40_000).toMillis())
        assertEquals(85_000L, requireNotNull(resumed.restEndMs))
        val paused = draft.pauseAt(25_000)
        assertEquals(paused, paused.requestFinishAt(30_000).cancelReviewAt(40_000))
        assertFalse(draft.copy(exercises = emptyList()).requestFinishAt(25_000).confirmingFinish)
    }

    @Test fun inProgressSetSurvivesDraftRestoreAndExcludesConfirmationTime() {
        val running = draft.startNextSetAt(25_000)
        assertNull(running.restEndMs)
        assertEquals(running, running.startNextSetAt(26_000))
        assertEquals(1, running.doneSets)
        val request = running.requestFinishAt(35_000)
        val file = File.createTempFile("confirm", ".json")
        try {
            LiveSessionCodec.write(file, request)
            val restored = requireNotNull(LiveSessionCodec.read(file))
            assertEquals(request, restored)
            val resumed = restored.cancelReviewAt(90_000)
            val since = requireNotNull(resumed.exercises.single().sets.last().startedAtActiveMs)
            assertEquals(10_000L, resumed.elapsed(90_000).toMillis() - since)
            assertNull(resumed.exercises.single().withDuplicateSet(1).sets.last().startedAtActiveMs)
        } finally {
            file.delete()
        }
    }

    @Test fun partialCompletionKeepsOriginalIndexesAndCountsWarmupsWithoutCountingSecondsAsReps() {
        val session = draft.copy(exercises = listOf(
            LiveExercise("leg_press", 8, 90, listOf(
                LiveSet(10.0, 8, done = true, warmup = true),
                LiveSet(15.0, 8), LiveSet(20.0, 8, done = true),
            )),
            LiveExercise("plank", 30, 60, listOf(LiveSet(0.0, 30, done = true))),
            LiveExercise("bodyweight_squat", 10, 30, listOf(LiveSet(0.0, 10))),
        ))
        val logged = requireNotNull(session.reviewAt(60_000).finishedSession())
        val summary = FinishedSummary(logged, emptyList(), session.exercises)
        assertEquals(listOf(0, 2, 0), logged.sets.map { it.setIndex })
        assertEquals(3, summary.completedSets)
        assertEquals(2, summary.skippedSets)
        assertEquals(16, summary.reps)
        assertEquals(160.0, logged.volumeKg, 0.0)
        val template = summary.completedTemplate()
        assertEquals(listOf("leg_press", "plank"), template.exercises.map { it.exerciseId })
        assertEquals(2, template.exercises.first().sets)
        assertEquals(30, template.exercises.last().target(0).reps)
    }
}
