package dev.watchtracker.data.connectors

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** An activity from a connected service, normalised so it can be merged with watch data. */
data class ExternalActivity(
    /** Service slug, e.g. "strava" or "fitbit". */
    val source: String,
    val id: String,
    val start: Instant,
    val durationMin: Double,
    val distanceM: Double? = null,
    val avgHr: Int? = null,
    val kcal: Double? = null,
    val type: String,
    val title: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("source", source).put("id", id).put("start", start.toEpochMilli()).put("durationMin", durationMin)
        .put("distanceM", distanceM ?: JSONObject.NULL).put("avgHr", avgHr ?: JSONObject.NULL)
        .put("kcal", kcal ?: JSONObject.NULL).put("type", type).put("title", title)

    companion object {
        fun fromJson(o: JSONObject) = ExternalActivity(
            source = o.getString("source"),
            id = o.getString("id"),
            start = Instant.ofEpochMilli(o.getLong("start")),
            durationMin = o.getDouble("durationMin"),
            distanceM = if (o.isNull("distanceM")) null else o.optDouble("distanceM").takeIf { !it.isNaN() },
            avgHr = if (o.isNull("avgHr")) null else o.optInt("avgHr"),
            kcal = if (o.isNull("kcal")) null else o.optDouble("kcal").takeIf { !it.isNaN() },
            type = o.optString("type"),
            title = o.optString("title"),
        )
    }
}

/**
 * Turns whatever JSON a service's "list activities" tool returns into [ExternalActivity] rows.
 * Services name fields differently (Strava: start_date, elapsed_time in seconds, metres;
 * Fitbit: startTime, duration in ms, distance with distanceUnit), so this finds the first array
 * of activity-like objects and reads the common spellings.
 */
object ActivityNormalizer {
    private val START_KEYS = listOf("start_date", "start_date_local", "startTime", "start_time", "startDate", "start", "originalStartTime")
    private val ID_KEYS = listOf("id", "logId", "activity_id", "activityId", "uuid")

    fun normalize(source: String, json: String, zone: ZoneId = ZoneId.systemDefault()): List<ExternalActivity> {
        val root: Any = runCatching { JSONObject(json) }.getOrNull() ?: runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val array = findActivityArray(root, 0) ?: return emptyList()
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { parse(source, it, zone) } }
            .sortedByDescending { it.start }
    }

    /** Depth-first search for the first array whose objects carry a start time. */
    private fun findActivityArray(node: Any?, depth: Int): JSONArray? {
        if (depth > 6 || node == null) return null
        when (node) {
            is JSONArray -> {
                val first = node.optJSONObject(0)
                if (first != null && START_KEYS.any { first.has(it) }) return node
                for (i in 0 until minOf(node.length(), 5)) findActivityArray(node.opt(i), depth + 1)?.let { return it }
            }
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) findActivityArray(node.opt(keys.next()), depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun parse(source: String, o: JSONObject, zone: ZoneId): ExternalActivity? {
        val start = START_KEYS.firstNotNullOfOrNull { k -> o.opt(k)?.let { parseTime(it, zone) } } ?: return null
        val durationMin = when {
            o.has("elapsed_time") -> o.optDouble("elapsed_time") / 60.0
            o.has("moving_time") -> o.optDouble("moving_time") / 60.0
            o.has("activeDuration") -> o.optDouble("activeDuration") / 60_000.0
            // Fitbit reports milliseconds; anything this large can't be seconds of one workout.
            o.has("duration") -> o.optDouble("duration").let { if (it > 100_000) it / 60_000.0 else it / 60.0 }
            o.has("durationMin") -> o.optDouble("durationMin")
            else -> 0.0
        }.takeIf { !it.isNaN() } ?: 0.0
        val distanceM = o.optDouble("distance").takeIf { !it.isNaN() }?.let { d ->
            when (o.optString("distanceUnit").lowercase()) {
                "kilometer", "kilometers", "km" -> d * 1000
                "mile", "miles", "mi" -> d * 1609.344
                else -> d
            }
        }
        val avgHr = listOf("average_heartrate", "averageHeartRate", "avg_hr", "avgHeartRate")
            .firstNotNullOfOrNull { k -> o.optDouble(k).takeIf { !it.isNaN() } }?.toInt()
        val kcal = o.optDouble("calories").takeIf { !it.isNaN() }
            ?: o.optDouble("kilojoules").takeIf { !it.isNaN() }?.times(0.239)
        val type = listOf("sport_type", "type", "activityName", "activity_type", "activityTypeName")
            .firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() } } ?: "Workout"
        val title = listOf("name", "title", "activityName").firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() } } ?: type
        val id = ID_KEYS.firstNotNullOfOrNull { k -> o.opt(k)?.toString()?.takeIf { it.isNotBlank() && it != "null" } }
            ?: "${source}_${start.toEpochMilli()}"
        return ExternalActivity(source, id, start, durationMin, distanceM, avgHr, kcal, type, title)
    }

    private fun parseTime(value: Any, zone: ZoneId): Instant? = when (value) {
        is Number -> value.toLong().let { if (it < 10_000_000_000L) Instant.ofEpochSecond(it) else Instant.ofEpochMilli(it) }
        is String -> {
            val s = value.trim()
            try {
                Instant.parse(s)
            } catch (_: DateTimeParseException) {
                try {
                    OffsetDateTime.parse(s).toInstant()
                } catch (_: DateTimeParseException) {
                    runCatching { LocalDateTime.parse(s.removeSuffix("Z")).atZone(zone).toInstant() }.getOrNull()
                }
            }
        }
        else -> null
    }
}
