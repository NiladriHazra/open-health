package dev.watchtracker.ui.screens

import dev.watchtracker.data.weather.WeatherFailure
import dev.watchtracker.data.weather.WeatherForecast
import dev.watchtracker.data.weather.WeatherHour
import dev.watchtracker.data.weather.WeatherPlace
import dev.watchtracker.data.weather.WeatherState
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Fictional forecasts and public city centres only. No account, location or cache lookups. */
internal fun weatherReviewData(route: String, now: Instant): WeatherReview {
    val london = WeatherPlace("London, England, United Kingdom", 51.5, -0.1)
    val empty = WeatherState(signedIn = true)
    when (route) {
        "homeweatherguest" -> return WeatherReview(WeatherState(), now, open = true)
        "homeweatherempty" -> return WeatherReview(empty, now, open = true)
        "homeweathererror" -> return WeatherReview(empty.copy(place = london), now, open = true,
            failure = WeatherFailure.NETWORK)
        "homeweathercity" -> return WeatherReview(empty, now, open = true, search = true)
        "homeweatherpick" -> return WeatherReview(empty, now, open = true, search = true,
            candidates = listOf(
                london,
                WeatherPlace("London, Ontario, Canada", 43.0, -81.2),
                WeatherPlace("London, Kentucky, United States", 37.1, -84.1),
            ))
    }

    // Polar night keeps the same 13:00 Home clock while exercising the dark sky artwork.
    val night = route == "homeweathernight"
    val snow = route == "homeweathersnow"
    val place = when {
        night -> WeatherPlace("Longyearbyen, Norway", 78.2, 15.6)
        snow -> WeatherPlace("Oslo, Norway", 59.9, 10.8)
        else -> london
    }
    val start = now.truncatedTo(ChronoUnit.HOURS)
    val temperatures = listOf(14, 15, 16, 17, 17, 16, 15, 14, 13, 13, 12, 12, 11,
        11, 10, 10, 10, 11, 11, 12, 13, 14, 16, 17, 18)
    val hours = temperatures.mapIndexed { i, degrees ->
        val period = if (night || i in 5..16) "night" else "day"
        val symbol = when {
            night -> when (i) {
                in 3..6 -> "fair_night"
                in 7..11 -> "partlycloudy_night"
                else -> "clearsky_night"
            }
            snow && i == 0 -> "heavysnow"
            snow && i in 1..2 -> "snow"
            snow && i == 3 -> "lightsnow"
            snow && i in 4..7 -> "cloudy"
            i == 0 -> "rain"
            i == 1 -> "lightrain"
            i in 2..3 || i in 13..18 -> "partlycloudy_$period"
            i in 4..6 || i in 19..21 -> "fair_$period"
            else -> "clearsky_$period"
        }
        val precipitation = when (symbol) {
            "heavysnow" -> 2.3
            "snow" -> 0.9
            "rain" -> 1.4
            "lightsnow", "lightrain" -> 0.3
            else -> 0.0
        }
        val temperature = when {
            night -> -9.0 + (degrees - 14) * 0.5
            snow -> degrees - 18.0
            else -> degrees.toDouble()
        }
        WeatherHour(start.plus(i.toLong(), ChronoUnit.HOURS), temperature, symbol,
            windMps = if (precipitation > 0) 4.8 else 2.6, precipitationMm = precipitation)
    }
    val forecast = WeatherForecast("MET Norway", now.minusSeconds(600), now.plusSeconds(3600),
        if (route == "homeweathergap") hours.drop(1) else hours)
    return WeatherReview(empty.copy(place = place, forecast = forecast), now, open = route != "homeweather")
}
