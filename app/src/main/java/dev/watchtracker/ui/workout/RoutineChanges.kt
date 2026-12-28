package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*

internal fun Routine.copyName(routines: List<Routine>): String {
    val names = routines.mapTo(mutableSetOf()) { it.name.lowercase() }
    var index = 1
    while (true) {
        val suffix = if (index == 1) " copy" else " copy $index"
        val candidate = name.trim().ifEmpty { "Routine" }.take(40 - suffix.length).trimEnd() + suffix
        if (candidate.lowercase() !in names) return candidate
        index++
    }
}

internal fun Exercise.defaultTarget() = when {
    measure == Measure.SECONDS -> 30
    pattern == Pattern.COMPOUND -> 8
    else -> 12
}

/** Keep the set structure but never assume two movements take the same load. */
internal fun RoutineExercise.replacingWith(exercise: Exercise): RoutineExercise {
    if (exerciseId == exercise.id) return this
    val source = ExerciseLibrary.find(exerciseId)
    val sameUnits = source != null && (source.measure == Measure.SECONDS) == (exercise.measure == Measure.SECONDS)
    val fallback = exercise.defaultTarget()
    return copy(
        exerciseId = exercise.id, weightKg = 0.0, reps = if (sameUnits) reps else fallback,
        targets = targets.map { it.copy(weightKg = 0.0, reps = if (sameUnits) it.reps else fallback) },
    )
}

internal fun <T> List<T>.moveExercise(from: Int, to: Int): List<T> {
    if (from == to || from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
