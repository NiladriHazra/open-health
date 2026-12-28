package dev.watchtracker.wear

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Window summaries waiting for the phone, as a small JSON file so they survive restarts. Capped
 * at about a week of windows; the oldest go first if the phone stays out of reach that long.
 */
object VitalsBuffer {
    private const val FILE = "pending_vitals.json"
    private const val MAX_ENTRIES = 7 * 24 * 12

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    @Synchronized
    fun load(context: Context): List<VitalSummary> = runCatching {
        val f = file(context)
        if (!f.exists()) return emptyList()
        decode(JSONArray(f.readText()))
    }.getOrDefault(emptyList())

    fun size(context: Context): Int = load(context).size

    @Synchronized
    fun append(context: Context, summary: VitalSummary) {
        save(context, (load(context) + summary).takeLast(MAX_ENTRIES))
    }

    /** Drops what the phone has received, matched by window start. */
    @Synchronized
    fun remove(context: Context, sent: List<VitalSummary>) {
        val times = sent.mapTo(HashSet()) { it.t }
        save(context, load(context).filterNot { it.t in times })
    }

    private fun save(context: Context, entries: List<VitalSummary>) {
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.tmp")
        tmp.writeText(encode(entries))
        tmp.renameTo(f)
    }

    /**
     * Compact wire and file format: [{t, n, hr?, rmssd?, skin?, br?, sdnn?, pnn50?, nn?, mv?, still?, am?}],
     * numbers rounded to 0.1. Every key past t and n is optional, so older phone apps just ignore the new ones.
     */
    fun encode(entries: List<VitalSummary>): String {
        val array = JSONArray()
        entries.forEach { s ->
            val o = JSONObject().put("t", s.t).put("n", s.n)
            s.hr?.let { o.put("hr", round1(it)) }
            s.rmssd?.let { o.put("rmssd", round1(it)) }
            s.skin?.let { o.put("skin", Math.round(it * 100) / 100.0) }
            s.br?.let { o.put("br", round1(it)) }
            s.sdnn?.let { o.put("sdnn", round1(it)) }
            s.pnn50?.let { o.put("pnn50", round1(it)) }
            s.nn?.let { o.put("nn", Math.round(it)) }
            s.mv?.let { o.put("mv", round1(it)) }
            s.still?.let { o.put("still", it) }
            s.am?.let { o.put("am", it) }
            array.put(o)
        }
        return array.toString()
    }

    /** Reads [encode]'s output back; entries from older app versions simply lack the newer keys. */
    fun decode(text: String): List<VitalSummary> = runCatching { decode(JSONArray(text)) }.getOrDefault(emptyList())

    private fun decode(array: JSONArray): List<VitalSummary> = (0 until array.length()).mapNotNull { i ->
        val o = array.optJSONObject(i) ?: return@mapNotNull null
        VitalSummary(
            t = o.optLong("t").takeIf { it > 0 } ?: return@mapNotNull null,
            hr = o.optDoubleOrNull("hr"),
            rmssd = o.optDoubleOrNull("rmssd"),
            skin = o.optDoubleOrNull("skin"),
            n = o.optInt("n"),
            br = o.optDoubleOrNull("br"),
            sdnn = o.optDoubleOrNull("sdnn"),
            pnn50 = o.optDoubleOrNull("pnn50"),
            nn = o.optDoubleOrNull("nn"),
            mv = o.optDoubleOrNull("mv"),
            still = if (o.has("still")) o.optInt("still") else null,
            am = if (o.has("am")) o.optInt("am") else null,
        )
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeUnless { it.isNaN() } else null

    private fun round1(v: Double) = Math.round(v * 10) / 10.0
}
