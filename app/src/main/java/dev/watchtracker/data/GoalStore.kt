package dev.watchtracker.data

import android.content.Context
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Goals as a small JSON file in app-private storage. */
class GoalStore(context: Context) {
    private val file = File(context.filesDir, "goals.json")

    fun load(): List<Goal> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            val metric = GoalMetric.parse(o.getString("metric")) ?: return@mapNotNull null
            Goal(o.getString("id"), o.getString("title"), metric, o.getDouble("target"), o.optString("why"), LocalDate.parse(o.getString("createdOn")))
        }
    }.getOrDefault(emptyList())

    fun save(goals: List<Goal>) {
        val array = JSONArray()
        goals.forEach { g ->
            array.put(
                JSONObject()
                    .put("id", g.id).put("title", g.title).put("metric", g.metric.name)
                    .put("target", g.target).put("why", g.why).put("createdOn", g.createdOn.toString()),
            )
        }
        file.writeText(array.toString())
    }
}
