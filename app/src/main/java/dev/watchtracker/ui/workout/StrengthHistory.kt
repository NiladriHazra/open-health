package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal const val StrengthPreviewCount = 5

internal enum class StrengthHistoryPage(val title: String) {
    WORKOUTS("Workout history"), LIFTS("Your lifts"),
}

internal data class LiftSummary(
    val id: String,
    val sets: Int,
    val records: Int,
    val mostReps: Int,
    val dailyMaxKg: List<Double>,
) {
    val bestKg = dailyMaxKg.maxOrNull() ?: 0.0
}

/** One pass for both Personal records and Your lifts. A repeated exercise in a session, a
 * drop set and a second workout that day count separately, but contribute one daily maximum. */
internal fun summarizeLifts(
    sessions: List<StrengthSession>, records: List<PersonalRecord>, zone: ZoneId,
): List<LiftSummary> {
    class Totals {
        var count = 0
        var reps = 0
        val byDay = mutableMapOf<LocalDate, Double>()
    }
    val totals = linkedMapOf<String, Totals>()
    for (session in sessions) {
        val date = session.start.atZone(zone).toLocalDate()
        for (set in session.sets) {
            if (!set.done || !set.type.working) continue
            val lift = totals.getOrPut(set.exerciseId) { Totals() }
            lift.count++
            lift.reps = maxOf(lift.reps, set.reps)
            val max = StrengthMath.epley1Rm(set.weightKg, set.reps)
            lift.byDay[date] = maxOf(lift.byDay[date] ?: 0.0, max)
        }
    }
    val recordCounts = records.groupingBy { it.exerciseId }.eachCount()
    return totals.map { (id, lift) ->
        LiftSummary(id, lift.count, recordCounts[id] ?: 0, lift.reps, lift.byDay.toSortedMap().values.toList())
    }.sortedByDescending { it.sets }
}

internal fun LiftSummary.matchesLift(query: String): Boolean {
    if (query.isBlank()) return true
    // Look up the saved ID directly. Archived custom exercises are absent from the picker.
    val exercise = ExerciseLibrary.find(id) ?: return "Unavailable exercise".contains(query, ignoreCase = true)
    return exercise.name.contains(query, ignoreCase = true) ||
        exercise.primary.label.contains(query, ignoreCase = true) ||
        exercise.group.label.contains(query, ignoreCase = true) ||
        exercise.equipmentLabel.contains(query, ignoreCase = true)
}

/** Room emits sessions newest first. Preserve that order and each session ID within the month. */
internal fun strengthMonths(sessions: List<StrengthSession>, zone: ZoneId): Map<YearMonth, List<StrengthSession>> =
    sessions.groupBy { YearMonth.from(it.start.atZone(zone)) }
