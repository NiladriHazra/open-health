package dev.watchtracker.data

import android.content.Context
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.JournalEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Journal entries as a small JSON file in app-private storage. */
class JournalStore(context: Context) {
    private val file = File(context.filesDir, "journal.json")

    fun load(): List<JournalEntry> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readText())
            (0 until array.length()).map { i ->
                val obj = array.getJSONObject(i)
                val answers = obj.getJSONObject("answers")
                JournalEntry(
                    date = LocalDate.parse(obj.getString("date")),
                    answers = Behavior.entries
                        .filter { answers.has(it.name) }
                        .associateWith { answers.getBoolean(it.name) },
                    note = obj.optString("note"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(entries: List<JournalEntry>) {
        val array = JSONArray()
        entries.sortedBy { it.date }.forEach { entry ->
            array.put(
                JSONObject()
                    .put("date", entry.date.toString())
                    .put("answers", JSONObject().apply { entry.answers.forEach { (k, v) -> put(k.name, v) } })
                    .put("note", entry.note),
            )
        }
        file.writeText(array.toString())
    }
}
