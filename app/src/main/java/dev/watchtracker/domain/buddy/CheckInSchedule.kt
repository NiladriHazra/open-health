package dev.watchtracker.domain.buddy

import java.time.LocalDateTime
import java.util.Locale

internal data class ScheduledRoutine(val owner: Buddy, val routine: Routine, val next: LocalDateTime?)

internal fun scheduledRoutines(
    buddies: List<Buddy>, now: LocalDateTime, query: String, alphabetical: Boolean,
): List<ScheduledRoutine> {
    val term = query.trim()
    val matches = buddies.flatMap { owner ->
        owner.routines.mapNotNull { routine ->
            if (routine.title.contains(term, true) || routine.task.contains(term, true) || owner.name.contains(term, true))
                ScheduledRoutine(owner, routine, routine.nextRun(now))
            else null
        }
    }
    val byTitle = compareBy<ScheduledRoutine> { it.routine.title.lowercase(Locale.ROOT) }
        .thenBy { it.owner.name.lowercase(Locale.ROOT) }
    return matches.sortedWith(if (alphabetical) byTitle else
        compareBy<ScheduledRoutine> { it.next ?: LocalDateTime.MAX }.then(byTitle))
}

/** Keep the worker's last-run stamp if a check-in fired while the editor was open. */
internal fun Buddy.savingRoutine(item: Routine): Buddy {
    val revised = if (routines.none { it.id == item.id }) routines + item else routines.map {
        if (it.id == item.id) item.copy(lastRun = it.lastRun) else it
    }
    return copy(routines = revised)
}
