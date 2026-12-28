package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Pattern
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession

internal data class WorkSetShare(val label: String, val count: Int, val percent: Int)
internal data class WorkSetBreakdown(
    val total: Int,
    val types: List<WorkSetShare>,
    val targets: List<WorkSetShare>,
)

/** Round shares together. The chart uses the unrounded counts and a displayed zero means no sets. */
private fun shares(groups: List<Pair<String, Int>>): List<WorkSetShare> {
    val total = groups.sumOf { it.second.toLong() }
    val whole = groups.map { (it.second * 100L / total).toInt() }.toMutableList()
    val largestRemainders = groups.indices.sortedByDescending { groups[it].second * 100L % total }
    for (index in largestRemainders.take(100 - whole.sum())) whole[index]++
    return groups.mapIndexed { index, (label, count) -> WorkSetShare(label, count, whole[index]) }
}

/** Exercise type and primary target answer separate questions. A conditioning exercise can
 * train a named muscle, and an unknown exercise belongs in both denominators. */
internal fun workSetBreakdown(session: StrengthSession): WorkSetBreakdown? {
    val targets = StrengthMath.primaryMuscles(session)
    if (targets.none { it.first != null }) return null
    var strength = 0
    var conditioning = 0
    var unknown = 0
    for (set in session.workSets) {
        when (ExerciseLibrary.find(set.exerciseId)?.pattern) {
            Pattern.COMPOUND, Pattern.ISOLATION -> strength++
            Pattern.CONDITIONING -> conditioning++
            null -> unknown++
        }
    }
    val types = buildList {
        add("Strength" to strength)
        add("Conditioning" to conditioning)
        if (unknown > 0) add("Unknown" to unknown)
    }
    return WorkSetBreakdown(
        strength + conditioning + unknown, shares(types),
        shares(targets.map { (muscle, count) -> (muscle?.label ?: "Unknown") to count }),
    )
}
