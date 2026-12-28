package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.StrengthSession
import java.time.Duration
import java.time.Instant

internal enum class WorkoutSaveState {
    IDLE, SAVING, SAVED_ON_PHONE, FAILED;
    val busy get() = this == SAVING || this == SAVED_ON_PHONE
}

internal fun LiveSession.elapsed(nowMs: Long) =
    Duration.ofMillis(((pausedAtMs ?: nowMs) - start.toEpochMilli() - pausedMs).coerceAtLeast(0L))

/** Only count the active countdown, excluding pauses and time waiting for the end haptic. */
internal fun LiveSession.countedRestSec(nowMs: Long): Int? {
    val start = restStartMs ?: return null
    val end = restEndMs ?: return null
    val elapsed = (minOf(pausedAtMs ?: nowMs, end) - start).coerceAtLeast(0L)
    return (elapsed / 1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

internal fun LiveSession.finishRestAt(nowMs: Long): LiveSession {
    val (index, row) = restOwner ?: return if (restStartMs == null && restEndMs == null) this else endRest()
    val seconds = countedRestSec(nowMs) ?: return endRest()
    val exercise = exercises.getOrNull(index) ?: return endRest()
    val set = exercise.sets.getOrNull(row)?.takeIf { it.done } ?: return endRest()
    val sets = exercise.sets.toMutableList().apply { this[row] = set.copy(timedRestSec = seconds) }
    return endRest().copy(exercises = exercises.toMutableList().apply { this[index] = exercise.copy(sets = sets) })
}

internal fun LiveSession.pauseAt(nowMs: Long): LiveSession {
    if (paused) return this
    val time = maxOf(nowMs, start.toEpochMilli())
    val resting = restEndMs != null && restEndMs > time
    return (if (resting) this else finishRestAt(time)).copy(pausedAtMs = time)
}

internal fun LiveSession.resumeAt(nowMs: Long): LiveSession {
    val since = pausedAtMs ?: return this
    if (reviewAtMs != null) return this
    val delay = (nowMs - since).coerceAtLeast(0)
    return copy(pausedAtMs = null, pausedMs = pausedMs + delay, restStartMs = restStartMs?.plus(delay), restEndMs = restEndMs?.plus(delay))
}

/** Set timing uses the running workout clock so pauses never count as time spent lifting. */
internal fun LiveSession.startNextSetAt(nowMs: Long): LiveSession {
    if (paused) return this
    val next = nextSet() ?: return this
    if (exercises[next.first].sets[next.second].startedAtActiveMs != null) return this
    val since = elapsed(nowMs).toMillis()
    val settled = finishRestAt(nowMs)
    return settled.copy(exercises = settled.exercises.mapIndexed { i, exercise ->
        exercise.copy(sets = exercise.sets.mapIndexed { j, set ->
            set.copy(startedAtActiveMs = since.takeIf { i == next.first && j == next.second })
        })
    })
}

internal fun LiveSession.requestFinishAt(nowMs: Long): LiveSession {
    if (doneSets == 0 || reviewAtMs != null) return this
    return reviewAt(nowMs).copy(confirmingFinish = true)
}

/** Review freezes the clock immediately. Cancel restores the state from before Finish. */
internal fun LiveSession.reviewAt(nowMs: Long): LiveSession {
    if (reviewAtMs != null || doneSets == 0) return this
    return pauseAt(nowMs).copy(reviewAtMs = maxOf(nowMs, start.toEpochMilli()), resumeOnCancel = !paused)
}

internal fun LiveSession.cancelReviewAt(nowMs: Long): LiveSession {
    if (reviewAtMs == null) return this
    val restored = copy(reviewAtMs = null, resumeOnCancel = false, confirmingFinish = false)
    return if (resumeOnCancel) restored.resumeAt(nowMs) else restored
}

internal fun LiveSession.finishedSession(): StrengthSession? {
    if (confirmingFinish) return null
    val end = reviewAtMs ?: return null
    val completed = finishRestAt(end).exercises.filter { exercise -> exercise.sets.any { it.done } }
    if (completed.isEmpty()) return null
    val links = normalizedLinks(completed.map { it.supersetId })
    val sets = completed.flatMapIndexed { position, e ->
        e.sets.mapIndexedNotNull { i, set ->
            if (!set.done) return@mapIndexedNotNull null
            LoggedSet(e.exerciseId, i, set.weightKg, set.reps, null, set.warmup, true, links[position], position, set.type, set.timedRestSec)
        }
    }
    return StrengthSession(0, name.trim().ifBlank { "Workout" }, start, Instant.ofEpochMilli(end), routineId, sets,
        activeMs = elapsed(end).toMillis(), effort = effort?.takeIf { it in 1..10 })
}
