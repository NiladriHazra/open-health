package dev.watchtracker.data.weather

import dev.watchtracker.data.cloud.ConnectorScope
import java.time.Instant
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WeatherTest {
    private val now = Instant.parse("2026-12-19T17:28:00Z")
    private val hour = now.truncatedTo(ChronoUnit.HOURS)
    private fun row(offset: Long = 0) = JSONObject()
        .put("at", hour.plus(offset, ChronoUnit.HOURS).toString())
        .put("symbol", "partlycloudy_day")
        .put("temperatureC", 16.2)
        .put("windMps", 3)
        .put("precipitationMm", JSONObject.NULL)

    private fun response(vararg offsets: Long) = JSONObject()
        .put("source", "MET Norway")
        .put("updatedAt", now.minusSeconds(600).toString())
        .put("expiresAt", now.plusSeconds(7200).toString())
        .put("hours", JSONArray().also { result -> offsets.forEach { result.put(row(it)) } })

    @Test fun roundsBeforeReturningASearchResultAndSendsNoNameOrSession() {
        val place = WeatherPlace("Somewhere", -24.25, 116.3942, "private")
        assertEquals(-24.3, place.latitude, 0.0)
        assertEquals(116.4, place.longitude, 0.0)
        assertEquals(setOf("latitude", "longitude"), place.request().keys().asSequence().toSet())
        assertEquals(-24.3, place.request().getDouble("latitude"), 0.0)
        assertEquals(116.4, place.request().getDouble("longitude"), 0.0)
        assertEquals(WeatherPlace("Somewhere", -24.3, 116.4), place)
        assertTrue(place.sameArea(WeatherPlace("Nearby", -24.31, 116.41)))
        assertFalse(place.sameArea(WeatherPlace("Somewhere", -24.4, 116.4)))
        assertFalse(place.sameArea(null))
        assertFalse(place.toString().contains("Somewhere"))
        assertThrows(IllegalArgumentException::class.java) { WeatherPlace("A", 90.01, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { WeatherPlace("A", 0.0, -180.01) }
        assertThrows(IllegalArgumentException::class.java) { WeatherPlace("A", Double.NaN, 0.0) }
    }

    @Test fun currentHourNeverFillsAGapOrInventsRain() {
        val forecast = parseWeather(response(0, 2, 24), now)!!
        assertEquals(now.minusSeconds(600), forecast.updatedAt)
        assertEquals(16.2, forecast.current(now)!!.temperatureC, 0.0)
        assertNull(forecast.current(now)!!.precipitationMm)
        assertNull(forecast.current(hour.plusSeconds(3600)))
        assertNull(forecast.current(forecast.showUntil))
        assertNull(parseWeather(response(1, 2), now)!!.current(now))
        assertEquals(forecast, parseWeather(forecast.toCache(), now))
    }

    @Test fun acceptsOnlyASingleElapsedOpeningHourWhenTheNetworkCrossesAnHour() {
        val sentAt = hour.plusSeconds(3599)
        val receivedAt = hour.plusSeconds(3602)
        val forecast = parseWeather(response(0, 1, 2), receivedAt, sentAt)!!
        assertEquals(listOf(hour.plusSeconds(3600), hour.plusSeconds(7200)), forecast.hours.map { it.at })
        assertEquals(forecast.hours.first(), forecast.current(receivedAt))
        assertEquals(forecast, parseWeather(forecast.toCache(), receivedAt))
        assertNull(parseWeather(response(0, 1), receivedAt))
        assertNull(parseWeather(response(0, 1), receivedAt, sentAt.minusSeconds(180)))
        assertNull(parseWeather(response(0, 0, 1), receivedAt, sentAt))
        assertNull(parseWeather(response(0), receivedAt, sentAt))
        assertNull(parseWeather(response(-1, 1), receivedAt, sentAt))
        val invalid = response(0, 1)
        invalid.getJSONArray("hours").getJSONObject(0).put("windMps", -1)
        assertNull(parseWeather(invalid, receivedAt, sentAt))
    }

    @Test fun rejectsWrongSourceInvalidValuesDuplicateHoursAndStaleForecasts() {
        assertNull(parseWeather(response(), now))
        assertNull(parseWeather(response(0, 0), now))
        assertNull(parseWeather(response(2, 1), now))
        assertNull(parseWeather(response(-1), now))
        assertNull(parseWeather(response(25), now))
        assertNull(parseWeather(response(0).put("source", "Unknown"), now))
        assertNull(parseWeather(response(0).put("expiresAt", now.toString()), now))
        assertNull(parseWeather(response(0).put("updatedAt", now.plusSeconds(301).toString()), now))
        for ((field, bad) in listOf("temperatureC" to "4", "temperatureC" to 71, "windMps" to -1,
            "symbol" to "rain day", "precipitationMm" to -0.1, "at" to now.toString())) {
            val invalid = response(0)
            invalid.getJSONArray("hours").getJSONObject(0).put(field, bad)
            assertNull(field, parseWeather(invalid, now))
        }
        val missingRain = response(0)
        missingRain.getJSONArray("hours").getJSONObject(0).remove("precipitationMm")
        assertNull(parseWeather(missingRain, now))
    }

    @Test fun anOptInSurvivesRestartButNeverCrossesSessionsOrDisplaysAnExpiredHour() {
        val place = WeatherPlace("Nearby", 12.3789, -53.1234)
        val owner = ConnectorScope("A", true)
        val forecast = parseWeather(response(0, 1, 2), now)!!
        val raw = encodeWeatherPreference(owner.partition, place, forecast, now)
        assertFalse(raw.contains("12.3789"))
        assertFalse(raw.contains("-53.1234"))
        val same = restoreWeatherPreference(owner, raw, now.plusSeconds(3600))
        assertEquals(WeatherState(true, place, forecast), same)
        assertEquals("Saved area", same.place?.label)
        assertEquals(hour.plusSeconds(3600), same.forecast!!.current(now.plusSeconds(3600))!!.at)
        assertEquals(WeatherState(true, place), restoreWeatherPreference(owner, raw, forecast.showUntil))
        assertEquals(WeatherState(true), restoreWeatherPreference(ConnectorScope("B", true), raw, now))
        assertEquals(WeatherState(), restoreWeatherPreference(ConnectorScope("A", false), raw, now))
        assertEquals(WeatherState(true), restoreWeatherPreference(owner, "invalid", now))
        val cleared = encodeWeatherPreference(owner.partition, place, null, now)
        assertFalse(JSONObject(cleared).has("forecast"))
    }

    @Test fun aDueForecastStaysOnScreenUntilTheServerCanRefreshIt() {
        // The provider's expiry is often minutes away, while the server waits three hours between fetches.
        val brief = parseWeather(response(*LongArray(24) { it.toLong() }).put("expiresAt", now.plusSeconds(240).toString()), now)!!
        val later = now.plusSeconds(3 * 3600)
        assertTrue(later > brief.expiresAt)
        assertEquals(hour.plusSeconds(3 * 3600), brief.current(later)!!.at)
        assertEquals(brief.expiresAt.plusSeconds(6 * 3600), brief.showUntil)
        assertNull(brief.current(brief.showUntil))
        // It never outlives its own hours.
        val short = parseWeather(response(0, 1).put("expiresAt", now.plusSeconds(240).toString()), now)!!
        assertEquals(hour.plusSeconds(2 * 3600), short.showUntil)
    }
}
