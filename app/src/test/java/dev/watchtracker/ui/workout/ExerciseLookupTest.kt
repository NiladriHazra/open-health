package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.RoutineExercise
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class ExerciseLookupTest {
    @Test fun cancellingAndRetryingIgnoreLateFailuresAndResults() = runBlocking {
        for (fail in listOf(false, true)) {
            val old = CompletableDeferred<Unit>()
            val retry = CompletableDeferred<Unit>()
            val lookup = ExerciseLookup()
            val plank = RoutineExercise("plank", 2, 45)
            val events = mutableListOf<String>()
            lookup.start(this, read = {
                withContext(NonCancellable) { old.await() }
                if (fail) error("Late failure")
                listOf(plank)
            }, matches = { events += "old" }, failure = { events += "error" })
            yield()
            assertTrue(lookup.active)
            lookup.cancel()
            assertFalse(lookup.active)
            lookup.start(this, read = { retry.await(); listOf(plank) },
                matches = { events += it.single().exerciseId }, failure = { events += it })
            old.complete(Unit)
            yield()
            assertTrue(lookup.active)
            assertEquals(emptyList<String>(), events)
            retry.complete(Unit)
            yield()
            assertFalse(lookup.active)
            assertEquals(listOf("plank"), events)
        }
    }

    @Test fun aSecondTapDoesNotSubmitTwiceAndNoMatchesAllowsRetry() = runBlocking {
        val lookup = ExerciseLookup()
        var count = 0
        var errors = 0
        repeat(2) {
            lookup.start(this, read = { count++; emptyList() }, matches = { fail() }, failure = { errors++ })
        }
        yield()
        assertEquals(1, count)
        assertEquals(1, errors)
        assertFalse(lookup.active)
    }
}
