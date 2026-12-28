package dev.watchtracker.ui.screens

import dev.watchtracker.data.weather.WeatherForecast
import dev.watchtracker.data.weather.WeatherHour
import dev.watchtracker.domain.Units
import java.text.NumberFormat
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal data class WeatherAdvice(val title: String, val reason: String, val indoors: Boolean)

internal fun WeatherHour.degrees(units: Units): String = if (units == Units.IMPERIAL)
    "${(temperatureC * 1.8 + 32).roundToInt()}°F" else "${temperatureC.roundToInt()}°C"

internal fun WeatherHour.windSpeed(units: Units): String = if (units == Units.IMPERIAL)
    "${(windMps / 0.44704).roundToInt()} mph" else "${(windMps * 3.6).roundToInt()} km/h"

internal fun WeatherHour.precipitation(units: Units): String? {
    val mm = precipitationMm ?: return null
    val imperial = units == Units.IMPERIAL
    val value = if (imperial) mm / 25.4 else mm
    val step = if (imperial) 0.01 else 0.1
    val formatter = NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (imperial) 2 else 1 }
    // MET's 0.1 mm is a trace in inches. Keep it distinct from a forecast of zero rain.
    val amount = if (value > 0 && value < step) "<${formatter.format(step)}" else formatter.format(value)
    return amount + if (imperial) " in" else " mm"
}

private enum class Outlook(val label: String) {
    DRY("Dry"), RAIN("Rain"), SNOW("Snow"), SLEET("Sleet"), THUNDER("Thunder"), FOG("Fog"),
}

private val precipitationCode = Regex("(?:light|heavy)?(rain|snow|sleet)(?:showers)?(andthunder)?")

private fun WeatherHour.outlook(): Outlook? {
    val mm = precipitationMm ?: return null
    if (!mm.isFinite() || mm < 0 || !temperatureC.isFinite() || !windMps.isFinite() || windMps < 0) return null
    // Night, polar twilight and unfamiliar codes deliberately fall through. Neither a missing
    // amount nor a zero alongside the provider's rain symbol establishes a dry hour.
    val code = symbol.removeSuffix("_day")
    return when (code) {
        "clearsky", "fair", "partlycloudy", "cloudy" -> Outlook.DRY.takeIf { mm == 0.0 }
        "fog" -> Outlook.FOG
        else -> {
            val match = precipitationCode.matchEntire(code) ?: return null
            when {
                match.groups[2] != null -> Outlook.THUNDER
                match.groupValues[1] == "snow" -> Outlook.SNOW
                match.groupValues[1] == "sleet" -> Outlook.SLEET
                else -> Outlook.RAIN
            }
        }
    }
}

/** Compare hourly forecasts only. Calendar availability, health status and consent stay with the caller. */
internal fun weatherAdvice(
    forecast: WeatherForecast, now: ZonedDateTime, use24h: Boolean, units: Units = Units.METRIC,
): WeatherAdvice? {
    val instant = now.toInstant()
    // Recheck feed freshness at display time, including when the app wakes from sleep.
    if (now.hour !in 4 until 18 || forecast.source != "MET Norway" ||
        forecast.updatedAt !in instant.minusSeconds(86_400)..instant.plusSeconds(300) ||
        instant >= forecast.expiresAt || forecast.expiresAt <= forecast.updatedAt
    ) return null
    val current = forecast.current(instant) ?: return null
    val outlook = current.outlook() ?: return null
    val index = forecast.hours.indexOf(current)
    val time = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a")
    fun WeatherHour.rain() = if (precipitationMm == 0.0) "Rain" else "${precipitation(units)} of rain"

    // MET uses UTC hour boundaries. Keep the real minutes in half- and quarter-hour zones.
    // Never jump across a missing hour or through a storm to suggest a later walk.
    for (offset in 1..3) {
        val later = forecast.hours.getOrNull(index + offset) ?: break
        if (later.at != current.at.plusSeconds(3_600L * offset)) break
        val local = later.at.atZone(now.zone)
        if (local.toLocalDate() != now.toLocalDate() || local.hour >= 18) break
        val next = later.outlook() ?: break
        val at = local.format(time)
        if (outlook == Outlook.RAIN) {
            if (next == Outlook.RAIN) continue
            if (next == Outlook.DRY) return WeatherAdvice(
                "A dry break at $at", "${current.rain()} forecast this hour. Dry at $at with ${later.degrees(units)}.", false,
            )
            break
        }
        if (outlook != Outlook.DRY) break
        if (next != Outlook.DRY) {
            val change = if (next == Outlook.RAIN) later.rain() else next.label
            return WeatherAdvice("Consider an indoor walk", "Dry this hour. $change forecast for $at.", true)
        }
        val wind = current.windSpeed(units)
        val nextWind = later.windSpeed(units)
        val lighter = later.windMps < current.windMps && wind != nextWind
        val temp = current.degrees(units)
        val nextTemp = later.degrees(units)
        val comparison = if (temp == nextTemp && wind == nextWind)
            "Both hours look dry at $temp with wind at $wind."
        else "Dry this hour at $temp with wind at $wind. At $at, $nextTemp and $nextWind."
        return WeatherAdvice(if (lighter) "Less wind at $at" else "A dry stretch for a walk", comparison, false)
    }
    if (outlook == Outlook.DRY) return null
    val condition = if (outlook == Outlook.RAIN) current.rain() else outlook.label
    return WeatherAdvice("Consider an indoor walk", "$condition forecast this hour at ${current.degrees(units)}.", true)
}
