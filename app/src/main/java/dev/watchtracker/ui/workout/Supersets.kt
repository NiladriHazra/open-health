package dev.watchtracker.ui.workout

/** Membership is local to the workout and addressed by position, even for repeated exercises. */
internal fun normalizedLinks(groups: List<Int?>): List<Int?> {
    val counts = groups.groupingBy { it }.eachCount()
    return groups.map { id -> id?.takeIf { counts.getValue(it) >= 2 } }
}

internal fun supersetLinks(groups: List<Int?>, anchor: Int, peers: Set<Int>): List<Int?> {
    if (anchor !in groups.indices) return groups
    val old = groups[anchor]
    val members = peers.filterTo(mutableSetOf()) { i ->
        i in groups.indices && i != anchor && (groups[i] == null || groups[i] == old)
    }
    val group = old ?: ((groups.filterNotNull().maxOrNull() ?: 0) + 1)
    return normalizedLinks(groups.mapIndexed { index, id ->
        when {
            index == anchor || index in members -> group
            id == old -> null
            else -> id
        }
    })
}

/** Round-robin within a superset. Shorter movements sit out the remaining rounds. */
internal fun LiveSession.nextSet(): Pair<Int, Int>? {
    // Reordering changes the pending queue, never the set whose clock is already running.
    for ((i, exercise) in exercises.withIndex()) {
        val active = exercise.sets.indexOfFirst { !it.done && it.startedAtActiveMs != null }
        if (active >= 0) return i to active
    }
    val visited = mutableSetOf<Int>()
    for ((i, exercise) in exercises.withIndex()) {
        val id = exercise.supersetId
        if (id == null) {
            val index = exercise.sets.indexOfFirst { !it.done }
            if (index >= 0) return i to index
        } else if (visited.add(id)) {
            val members = exercises.indices.filter { exercises[it].supersetId == id }
            for (round in 0 until members.maxOf { exercises[it].sets.size }) {
                for (index in members) if (exercises[index].sets.getOrNull(round)?.done == false) return index to round
            }
        }
    }
    return null
}

/** Match the queue after the current movement or circuit, including reordered sessions. */
internal fun LiveSession.upcomingExercise(current: Int?): Int? {
    val active = exercises.getOrNull(current ?: return null) ?: return null
    return exercises.indices.firstOrNull { index ->
        val exercise = exercises[index]
        index != current && (active.supersetId == null || exercise.supersetId != active.supersetId) &&
            exercise.sets.any { !it.done }
    }
}

internal fun LiveSession.roundComplete(exercise: Int, round: Int): Boolean {
    val group = exercises[exercise].supersetId ?: return true
    return exercises.none { it.supersetId == group && it.sets.getOrNull(round)?.done == false }
}
