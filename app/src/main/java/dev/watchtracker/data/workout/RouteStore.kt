package dev.watchtracker.data.workout

import android.content.Context
import dev.watchtracker.domain.workout.Polyline
import dev.watchtracker.domain.workout.RoutePoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/**
 * GPS routes kept on the phone by session id: Health Connect routes the user allowed one by one
 * (Health Connect hands those over once, not on every read) and Strava map lines that came
 * through the online connector. Lets a map that was shown once keep showing.
 */
class RouteStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "cardio_routes.json"))

    @Synchronized
    fun get(id: String): List<RoutePoint>? = read().optString(id).takeIf { it.isNotEmpty() }?.let(::decode)?.takeIf { it.size >= 2 }

    @Synchronized
    fun ids(): Set<String> = read().keys().asSequence().toSet()

    @Synchronized
    fun put(id: String, route: List<RoutePoint>) = putAll(mapOf(id to route))

    @Synchronized
    fun putAll(routes: Map<String, List<RoutePoint>>) {
        if (routes.isEmpty()) return
        val all = read()
        routes.forEach { (id, r) -> if (r.size >= 2) all.put(id, encode(r)) }
        val keys = all.keys().asSequence().toList()
        if (keys.size > MAX) keys.take(keys.size - MAX).forEach(all::remove)
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(all.toString())
            if (!tmp.renameTo(file)) { file.writeText(all.toString()); tmp.delete() }
        }
    }

    private fun read(): JSONObject = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }

    companion object {
        private const val MAX = 400

        /** "epochSec,lat,lon,alt;..." with the altitude left empty when unknown. */
        fun encode(route: List<RoutePoint>): String = route.joinToString(";") { p ->
            "${p.time.epochSecond},${"%.6f".format(java.util.Locale.US, p.lat)},${"%.6f".format(java.util.Locale.US, p.lon)},${p.altitudeM?.let { "%.1f".format(java.util.Locale.US, it) } ?: ""}"
        }

        fun decode(packed: String): List<RoutePoint> = packed.split(';').mapNotNull { row ->
            val f = row.split(',')
            if (f.size < 3) return@mapNotNull null
            val t = f[0].toLongOrNull() ?: return@mapNotNull null
            val lat = f[1].toDoubleOrNull() ?: return@mapNotNull null
            val lon = f[2].toDoubleOrNull() ?: return@mapNotNull null
            RoutePoint(Instant.ofEpochSecond(t), lat, lon, f.getOrNull(3)?.toDoubleOrNull())
        }
    }
}

/**
 * Pulls the map lines out of a Strava "list activities" reply (as the online connector returns
 * it), keyed "strava:<id>". The summary line has no timestamps, so points are spread evenly over
 * the activity's elapsed time.
 */
object StravaRoutes {
    fun parse(json: String): Map<String, List<RoutePoint>> {
        val root: Any = runCatching { JSONObject(json) }.getOrNull() ?: runCatching { JSONArray(json) }.getOrNull() ?: return emptyMap()
        val out = mutableMapOf<String, List<RoutePoint>>()
        visit(root, 0, out)
        return out
    }

    private fun visit(node: Any?, depth: Int, out: MutableMap<String, List<RoutePoint>>) {
        if (depth > 8 || node == null) return
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i), depth + 1, out)
            is JSONObject -> {
                val line = node.optJSONObject("map")?.optString("summary_polyline").orEmpty()
                val id = node.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
                val start = node.optString("start_date").takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it) }.getOrNull() }
                if (line.isNotBlank() && id != null && start != null) {
                    val pts = runCatching { Polyline.decode(line) }.getOrDefault(emptyList())
                    if (pts.size >= 2) {
                        val span = (node.optLong("elapsed_time").takeIf { it > 0 } ?: node.optLong("moving_time")) * 1000
                        out["strava:$id"] = pts.mapIndexed { i, (lat, lon) -> RoutePoint(start.plusMillis(span * i / (pts.size - 1)), lat, lon, null) }
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) visit(node.opt(keys.next()), depth + 1, out)
            }
        }
    }
}
