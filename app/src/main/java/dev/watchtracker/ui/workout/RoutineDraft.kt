package dev.watchtracker.ui.workout

import dev.watchtracker.data.workout.decodeTargets
import dev.watchtracker.data.workout.encodeTargets
import dev.watchtracker.domain.workout.RoutineExercise
import kotlinx.coroutines.CancellationException
import org.json.JSONArray

/** Keep row identities across recreation, including repeated exercises and reordered supersets. */
internal data class EditItem(val uid: Long, val ex: RoutineExercise)

internal fun encodeRoutineDraft(items: List<EditItem>): String = JSONArray().apply {
    items.forEach { (uid, ex) ->
        put(JSONArray().put(uid).put(ex.exerciseId).put(ex.sets).put(ex.reps).put(ex.restSec)
            .put(ex.weightKg).put(ex.supersetId).put(encodeTargets(ex.targets)))
    }
}.toString()

internal fun decodeRoutineDraft(raw: String): List<EditItem> {
    val rows = JSONArray(raw)
    return List(rows.length()) { index ->
        val row = rows.getJSONArray(index)
        EditItem(row.getLong(0), RoutineExercise(row.getString(1), row.getInt(2), row.getInt(3),
            row.getInt(4), row.getDouble(5), if (row.isNull(6)) null else row.getInt(6),
            if (row.isNull(7)) emptyList() else decodeTargets(row.getString(7))))
    }
}

/** A cancelled editor must never navigate away or show an error in the next editor. */
internal suspend fun commitRoutine(write: suspend () -> Unit): Boolean = try {
    write()
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}
