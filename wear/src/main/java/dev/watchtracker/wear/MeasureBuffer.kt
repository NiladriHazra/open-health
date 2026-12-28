package dev.watchtracker.wear

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * On-demand measurements waiting for the phone, one JSON object each, kept in a small file so a
 * reading taken away from the phone is delivered later. Capped at the 30 newest.
 */
object MeasureBuffer {
    private const val FILE = "pending_measures.json"
    private const val MAX_ENTRIES = 30

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    @Synchronized
    fun load(context: Context): List<String> = runCatching {
        val f = file(context)
        if (!f.exists()) return emptyList()
        val array = JSONArray(f.readText())
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.toString() }
    }.getOrDefault(emptyList())

    @Synchronized
    fun append(context: Context, measurement: JSONObject) {
        save(context, (load(context) + measurement.toString()).takeLast(MAX_ENTRIES))
    }

    @Synchronized
    fun remove(context: Context, sent: String) {
        save(context, load(context).filterNot { it == sent })
    }

    private fun save(context: Context, entries: List<String>) {
        val array = JSONArray()
        entries.forEach { array.put(JSONObject(it)) }
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(f)
    }
}
