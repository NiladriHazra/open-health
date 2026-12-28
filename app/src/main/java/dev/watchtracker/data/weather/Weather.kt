package dev.watchtracker.data.weather

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject

internal enum class WeatherFailure { SIGN_IN, PERMISSION, LOCATION, SEARCH, NETWORK, UNAVAILABLE, LIMITED }

internal class WeatherException(val reason: WeatherFailure) : Exception(reason.name)

/** No raw coordinates, addresses or location objects escape the lookup. */
internal class WeatherPlace(
    label: String, latitude: Double, longitude: Double,
    internal val sessionPartition: String? = null,
) {
    // Migrate the old one-shot label on read. Nothing tracks movement after the initial fix.
    val label = label.trim().take(96).let { if (it == "Nearby") "Saved area" else it }
        .also { require(it.isNotBlank() && !it.any(Char::isISOControl)) }
    val latitude = weatherCoordinate(latitude, 90)
    val longitude = weatherCoordinate(longitude, 180)
    internal fun scoped(partition: String) = WeatherPlace(label, latitude, longitude, partition)

    internal fun sameArea(other: WeatherPlace?) = other != null && latitude == other.latitude && longitude == other.longitude
    override fun equals(other: Any?) = other is WeatherPlace && sameArea(other) && label == other.label
    override fun hashCode() = 31 * (31 * latitude.hashCode() + longitude.hashCode()) + label.hashCode()

    /** Deliberately omit the local display label, provider and all account identifiers. */
    internal fun request(): JSONObject = JSONObject()
        .put("latitude", latitude)
        .put("longitude", longitude)
}

private fun weatherCoordinate(value: Double, limit: Int): Double {
    require(value.isFinite() && value >= -limit && value <= limit)
    return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).toDouble()
}

internal data class WeatherHour(
    val at: Instant, val temperatureC: Double, val symbol: String, val windMps: Double, val precipitationMm: Double?,
)

internal data class WeatherForecast(
    val source: String, val updatedAt: Instant, val expiresAt: Instant, val hours: List<WeatherHour>,
) {
    /**
     * [expiresAt] is when to ask for a newer forecast, which can take the server up to three hours
     * to supply. Its hours stay true enough to show until then, with the time they were issued.
     */
    val showUntil: Instant get() = minOf(expiresAt.plusSeconds(6 * 3600L), hours.last().at.plusSeconds(3600))

    fun current(now: Instant = Instant.now()): WeatherHour? {
        if (now >= showUntil) return null
        val start = now.truncatedTo(ChronoUnit.HOURS)
        return hours.firstOrNull { it.at == start }
    }
}

internal data class WeatherState(
    val signedIn: Boolean = false, val place: WeatherPlace? = null, val forecast: WeatherForecast? = null,
)

private val symbolCode = Regex("[a-z0-9_]{1,64}")

private fun JSONObject.utc(key: String): Instant {
    val value = opt(key) as? String ?: error("Missing timestamp")
    require(value.endsWith('Z'))
    return Instant.parse(value)
}

private fun JSONObject.number(key: String, range: ClosedFloatingPointRange<Double>): Double {
    val value = (opt(key) as? Number)?.toDouble() ?: error("Missing number")
    require(value.isFinite() && value in range)
    return value
}

/** Validate the Worker contract as a unit. Never silently turn a missing measurement into zero. */
internal fun parseWeather(
    body: JSONObject,
    now: Instant,
    requestedAt: Instant = now,
): WeatherForecast? = runCatching {
    require(body.opt("source") == "MET Norway")
    val update = body.utc("updatedAt")
    val expires = body.utc("expiresAt")
    require(update >= now.minusSeconds(86400) && update <= now.plusSeconds(300))
    require(expires > now && expires > update && expires <= now.plusSeconds(86400))
    val list = body.getJSONArray("hours")
    require(list.length() in 1..25)
    val start = now.truncatedTo(ChronoUnit.HOURS)
    val end = start.plusSeconds(86400)
    // A request made at 13:59:59 can arrive at 14:00:01. Only that first,
    // elapsed hour may be discarded. Validate every row before using the rest.
    val crossedHour = requestedAt < start && requestedAt >= now.minusSeconds(120)
    val hours = ArrayList<WeatherHour>(list.length())
    for (index in 0 until list.length()) {
        val row = list.getJSONObject(index)
        val at = row.utc("at")
        val elapsed = crossedHour && index == 0 && at == start.minusSeconds(3600)
        require((elapsed || at in start..end) && at == at.truncatedTo(ChronoUnit.HOURS))
        require(hours.isEmpty() || hours.last().at < at)
        val code = row.opt("symbol") as? String ?: error("Missing symbol")
        require(symbolCode.matches(code))
        val rain = if (row.get("precipitationMm") === JSONObject.NULL) null else row.number("precipitationMm", 0.0..2000.0)
        val reading = WeatherHour(at, row.number("temperatureC", -100.0..70.0), code, row.number("windMps", 0.0..150.0), rain)
        if (!elapsed) hours.add(reading)
    }
    require(hours.isNotEmpty())
    WeatherForecast("MET Norway", update, expires, hours.toList())
}.getOrNull()

internal fun WeatherForecast.toCache(): JSONObject = JSONObject()
    .put("source", source)
    .put("updatedAt", updatedAt.toString())
    .put("expiresAt", expiresAt.toString())
    .put("hours", JSONArray().also { items ->
        hours.forEach { hour ->
            items.put(JSONObject().put("at", hour.at.toString()).put("temperatureC", hour.temperatureC)
                .put("symbol", hour.symbol).put("windMps", hour.windMps)
                .put("precipitationMm", hour.precipitationMm ?: JSONObject.NULL))
        }
    })
