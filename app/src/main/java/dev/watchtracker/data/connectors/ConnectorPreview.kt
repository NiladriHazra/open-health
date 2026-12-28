package dev.watchtracker.data.connectors

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Only these projected fields reach the preview. Never print a raw response, error or arbitrary provider text. */
internal fun connectorPreview(
    slug: String, json: String, activities: List<ExternalActivity>, zone: ZoneId,
    now: Instant = Instant.now(),
): String {
    val date = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(zone)
    val data = JSONObject(json)
    return when (slug) {
        "dexcom" -> {
            val start = now.minusSeconds(86_400)
            val latest = data.optJSONArray("records").objects().mapNotNull { record ->
                val raw = record.optString("systemTime")
                val time = runCatching { Instant.parse(raw) }.getOrNull()
                    ?: runCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC) }.getOrNull()
                    ?: return@mapNotNull null
                if (time < start || time > now) return@mapNotNull null
                val value = (record.opt("value") as? Number)?.takeIf { it.toDouble().isFinite() && it.toDouble() > 0 }
                    ?: return@mapNotNull null
                val unit = when (record.optString("unit").lowercase()) {
                    "mg/dl" -> "mg/dL"
                    "mmol/l" -> "mmol/L"
                    else -> return@mapNotNull null
                }
                val caption = when {
                    record.optString("status").equals("high", true) -> "High"
                    record.optString("status").equals("low", true) -> "Low"
                    unit == "mg/dL" && value.toDouble() == 39.0 -> "Low"
                    unit == "mg/dL" && value.toDouble() == 401.0 -> "High"
                    else -> "$value $unit"
                }
                time to caption
            }.maxByOrNull { it.first }
            latest?.let { "${it.second} · ${date.format(it.first)}\nDexcom preview · May be delayed" }
                ?: "No readings to preview in the last 24 hours."
        }
        "exist" -> {
            val latest = data.optJSONArray("results").objects().mapNotNull { metric ->
                val label = metric.optString("name").takeIf { it.matches(Regex("[A-Za-z_0-9 ]{1,48}")) }
                    ?.replace('_', ' ') ?: return@mapNotNull null
                val entry = metric.optJSONArray("values").objects().mapNotNull point@{ point ->
                    val day = runCatching { LocalDate.parse(point.optString("date")) }.getOrNull() ?: return@point null
                    val value = (point.opt("value") as? Number)?.takeIf { it.toDouble().isFinite() } ?: return@point null
                    day to value
                }.maxByOrNull { it.first } ?: return@mapNotNull null
                "${label.replaceFirstChar { it.uppercase() }} · ${entry.second} · ${entry.first}"
            }
            latest.take(3).joinToString("\n").ifBlank { "No recent activity to preview." }
        }
        "strava", "google_health" -> activities.take(3).joinToString("\n") { activity ->
            val length = if (activity.durationMin > 0) " · ${activity.durationMin.toInt()} min" else ""
            "${activity.type.take(36)}$length · ${date.format(activity.start)}"
        }.ifBlank { "No recent workouts found." }
        else -> "No recent data to preview."
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
