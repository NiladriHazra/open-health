package dev.watchtracker.data.workout

import android.content.Context
import dev.watchtracker.domain.workout.PlannedExercise
import dev.watchtracker.domain.workout.WorkoutPlan
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A plan Atom (or the quick library builder) wrote, as kept on disk. */
data class SavedPlan(
    val key: String,
    val request: String,
    val minutes: Int,
    /** Recovery the plan was written for, shown so the user can judge whether to redo it. */
    val recovery: Int?,
    val createdAt: Long,
    val plan: WorkoutPlan,
)

/**
 * Plans already written, kept on disk for good. Once a plan exists for a request and session
 * length it is the plan: tapping the same split again opens it straight away, across app
 * restarts and recovery changes. It only changes when the user deletes it or asks for a new one.
 */
class PlanCache(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "plan_cache.json"))

    @Synchronized
    fun get(request: String, minutes: Int): SavedPlan? {
        val all = read()
        val k = key(request, minutes)
        val o = all.optJSONObject(k) ?: legacy(all, k)?.second ?: return null
        return decodeEntry(k, o)
    }

    @Synchronized
    fun put(request: String, minutes: Int, recovery: Int?, plan: WorkoutPlan, now: Long = System.currentTimeMillis()): SavedPlan {
        val all = read()
        val k = key(request, minutes)
        legacy(all, k)?.let { all.remove(it.first) }
        val entry = JSONObject()
            .put("at", now)
            .put("request", request)
            .put("minutes", minutes)
            .put("plan", encode(plan))
        recovery?.let { entry.put("recovery", it) }
        all.put(k, entry)
        // Keep the newest few dozen only.
        val keys = all.keys().asSequence().toList()
        if (keys.size > MAX_ENTRIES) keys.sortedBy { all.optJSONObject(it)?.optLong("at") ?: 0 }.take(keys.size - MAX_ENTRIES).forEach(all::remove)
        write(all)
        return SavedPlan(k, request, minutes, recovery, now, plan)
    }

    @Synchronized
    fun delete(request: String, minutes: Int) {
        val all = read()
        val k = key(request, minutes)
        all.remove(k)
        legacy(all, k)?.let { all.remove(it.first) }
        write(all)
    }

    /** Every saved plan, newest first. */
    @Synchronized
    fun all(): List<SavedPlan> {
        val all = read()
        return all.keys().asSequence().toList()
            .mapNotNull { k -> all.optJSONObject(k)?.let { decodeEntry(k, it) } }
            .sortedByDescending { it.createdAt }
            .distinctBy { it.key }
    }

    private fun decodeEntry(k: String, o: JSONObject): SavedPlan? {
        val plan = runCatching { decode(o.getJSONObject("plan")) }.getOrNull()?.takeIf { it.exercises.isNotEmpty() } ?: return null
        val request = o.optString("request").ifBlank { k.substringBefore('|') }
        val minutes = if (o.has("minutes")) o.optInt("minutes") else k.split('|').getOrNull(1)?.toIntOrNull() ?: 60
        // Old entries carried a recovery band as a third part; the plan's identity is the first two.
        return SavedPlan(k.split('|').take(2).joinToString("|"), request, minutes, if (o.has("recovery")) o.optInt("recovery") else null, o.optLong("at"), plan)
    }

    /** Plans written before the key dropped the recovery band ("ask|60|mid") still count. */
    private fun legacy(all: JSONObject, k: String): Pair<String, JSONObject>? =
        all.keys().asSequence().firstOrNull { it.startsWith("$k|") }?.let { old -> all.optJSONObject(old)?.let { old to it } }

    private fun read(): JSONObject = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }

    private fun write(all: JSONObject) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(all.toString())
            if (!tmp.renameTo(file)) { file.writeText(all.toString()); tmp.delete() }
        }
    }

    companion object {
        private const val MAX_ENTRIES = 40

        fun key(request: String, minutes: Int) =
            request.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() + "|" + minutes

        fun encode(plan: WorkoutPlan): JSONObject = JSONObject()
            .put("name", plan.name)
            .put("summary", plan.summary)
            .put(
                "exercises",
                JSONArray().apply {
                    plan.exercises.forEach {
                        put(JSONObject().put("id", it.exerciseId).put("sets", it.sets).put("reps", it.reps).put("rest", it.restSec).put("cue", it.cue))
                    }
                },
            )

        fun decode(o: JSONObject): WorkoutPlan {
            val list = o.optJSONArray("exercises") ?: JSONArray()
            return WorkoutPlan(
                o.optString("name"),
                o.optString("summary"),
                (0 until list.length()).map { i ->
                    val e = list.getJSONObject(i)
                    PlannedExercise(e.getString("id"), e.optInt("sets", 3), e.optInt("reps", 10), e.optInt("rest", 90), e.optString("cue"))
                },
            )
        }
    }
}
