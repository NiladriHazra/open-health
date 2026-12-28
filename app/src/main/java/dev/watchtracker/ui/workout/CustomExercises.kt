package dev.watchtracker.ui.workout

import android.content.Context
import dev.watchtracker.domain.workout.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Each custom movement gets an immutable key independent of its display name. */
internal object CustomExercises {
    private fun preferences(context: Context) =
        context.getSharedPreferences("custom_exercises_v1", Context.MODE_PRIVATE)

    fun restore(context: Context) {
        val prefs = preferences(context)
        val entries = prefs.all.mapNotNull { (id, raw) ->
            decode(id, raw as? String ?: return@mapNotNull null)
        }
        ExerciseLibrary.restoreCustom(entries, prefs.getStringSet("archived", emptySet()).orEmpty())
    }

    fun archive(context: Context, entry: Exercise) {
        val prefs = preferences(context)
        require(entry.id.startsWith("custom:") && prefs.contains(entry.id))
        val archived = prefs.getStringSet("archived", emptySet()).orEmpty() + entry.id
        prefs.edit().putStringSet("archived", archived).apply()
        restore(context)
    }

    fun update(context: Context, entry: Exercise) {
        require(entry.id.startsWith("custom:") && preferences(context).contains(entry.id))
        preferences(context).edit().putString(entry.id, encode(entry)).apply()
        restore(context)
    }

    fun create(context: Context, draft: Exercise): Exercise {
        val entry = draft.copy(id = "custom:${UUID.randomUUID()}", name = draft.name.trim())
        preferences(context).edit().putString(entry.id, encode(entry)).apply()
        restore(context)
        return entry
    }

    fun encode(ex: Exercise) = JSONObject()
        .put("name", ex.name)
        .put("primary", ex.primary.name)
        .put("secondary", JSONArray(ex.secondary.map { it.name }))
        .put("equipment", ex.equipment.name)
        .put("equipmentCount", ex.equipmentCount ?: 0)
        .put("pattern", ex.pattern.name)
        .put("measure", ex.measure.name).toString()

    // A malformed preference must not hide the rest of the user's catalog.
    fun decode(id: String, raw: String): Exercise? = runCatching {
        require(id.startsWith("custom:") && id.length > 7)
        val json = JSONObject(raw)
        val name = json.getString("name").trim()
        require(name.isNotEmpty())
        val primary = Muscle.valueOf(json.getString("primary"))
        val muscles = json.getJSONArray("secondary")
        Exercise(
            id, name, primary,
            List(muscles.length()) { Muscle.valueOf(muscles.getString(it)) }.distinct() - primary,
            Equipment.valueOf(json.getString("equipment")),
            Pattern.valueOf(json.getString("pattern")),
            Measure.valueOf(json.getString("measure")),
            json.optInt("equipmentCount").takeIf { it in 1..2 },
        )
    }.getOrNull()
}
