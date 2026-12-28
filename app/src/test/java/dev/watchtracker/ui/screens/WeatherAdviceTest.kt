package dev.watchtracker.ui.screens

import dev.watchtracker.data.weather.WeatherFailure
import dev.watchtracker.data.weather.WeatherForecast
import dev.watchtracker.data.weather.WeatherHour
import dev.watchtracker.data.weather.WeatherRetry
import dev.watchtracker.domain.Units
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import org.junit.Assert.*
import org.junit.Test

class WeatherAdviceTest {
    private val start = Instant.parse("2026-06-17T08:00:00Z")
    private val now = start.plusSeconds(1_260).atZone(ZoneId.of("Asia/Kathmandu"))
    private fun hour(offset: Int, symbol: String = "partlycloudy_day", mm: Double? = 0.0,
        temp: Double = 18.0, wind: Double = 3.0) =
        WeatherHour(start.plusSeconds(3_600L * offset), temp, symbol, wind, mm)
    private fun forecast(vararg hours: WeatherHour) = WeatherForecast(
        "MET Norway", start.minusSeconds(600), now.toInstant().plusSeconds(900), hours.toList(),
    )
    private val rain = hour(0, "rainshowers_day", 1.2)

    @Test fun aDryBreakUsesTheRealLocalStartOfTheHourlyForecast() {
        val later = hour(2)
        val data = forecast(rain, hour(1, "lightrain", 0.3), later)
        val local = later.at.atZone(now.zone)
        for (use24h in listOf(true, false)) {
            val advice = requireNotNull(weatherAdvice(data, now, use24h))
            assertFalse(advice.indoors)
            val time = local.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a"))
            assertTrue(advice.title.contains(time))
            assertTrue(advice.reason.contains(NumberFormat.getNumberInstance().format(1.2) + " mm"))
        }
    }

    @Test fun noDryBreakAcrossGapsStormsUnknownOrNightHours() {
        for (data in listOf(
            forecast(rain, hour(2)),
            forecast(rain, hour(1, mm = null), hour(2)),
            forecast(rain, hour(1, "unknown_day"), hour(2)),
            forecast(rain, hour(1, "rainandthunder", 1.0), hour(2)),
            forecast(rain, hour(1, "clearsky_night"), hour(2)),
            forecast(rain, hour(1, "clearsky_polartwilight")),
            forecast(rain, hour(1, "cloudy", 0.8)),
            forecast(rain, hour(1, "rain", 2.0), hour(2, "rain", 1.0), hour(3, "rain", 0.1), hour(4)),
        )) {
            val advice = requireNotNull(weatherAdvice(data, now, true))
            assertTrue(advice.indoors)
            assertFalse(advice.title.contains(":"))
        }
        val late = now.withZoneSameInstant(ZoneOffset.ofHours(9))
        assertTrue(requireNotNull(weatherAdvice(forecast(rain, hour(1)), late, true)).indoors)
        assertNull(weatherAdvice(forecast(rain, hour(1)), now.withZoneSameInstant(ZoneOffset.ofHours(10)), true))
        assertNull(weatherAdvice(forecast(rain, hour(1)), now.withZoneSameInstant(ZoneOffset.ofHours(-5)), true))
    }

    @Test fun anUnusableCurrentHourCannotProduceAdvice() {
        val valid = forecast(rain, hour(1))
        for (data in listOf(
            valid.copy(expiresAt = now.toInstant()),
            valid.copy(updatedAt = now.toInstant().minusSeconds(86_401)),
            valid.copy(updatedAt = now.toInstant().plusSeconds(301)),
            valid.copy(source = "Unknown"),
            forecast(hour(1)),
            forecast(hour(0, mm = null), hour(1)),
            forecast(hour(0, "clearsky_night"), hour(1)),
            forecast(hour(0, "unknown"), hour(1)),
            forecast(hour(0, wind = Double.NaN), hour(1)),
            forecast(hour(0), hour(2)),
        )) assertNull(weatherAdvice(data, now, true))
    }

    @Test fun comparesForecastsWithoutInventingActivityThresholds() {
        val calmer = forecast(hour(0, wind = 5.0), hour(1, wind = 2.0, temp = 16.0))
        val advice = requireNotNull(weatherAdvice(calmer, now, true))
        assertFalse(advice.indoors)
        assertTrue(advice.title.contains("14:45"))
        for (reading in listOf("18°C", "16°C", "18 km/h", "7 km/h")) assertTrue(advice.reason.contains(reading))
        val imperial = requireNotNull(weatherAdvice(calmer, now, true, Units.IMPERIAL))
        for (reading in listOf("64°F", "61°F", "11 mph", "4 mph")) assertTrue(imperial.reason.contains(reading))
        assertFalse(imperial.reason.contains("m/s"))
        assertFalse(imperial.reason.contains("°C"))
        val wet = forecast(hour(0), hour(1, "rain", 1.0))
        val indoors = requireNotNull(weatherAdvice(wet, now, true))
        assertTrue(indoors.indoors)
        assertTrue(indoors.reason.contains("14:45"))
    }

    @Test fun absentCurrentHourKeepsActualUpcomingHoursAndSuppressesAdvice() {
        val later = hour(2)
        val next = hour(4)
        val future = forecast(later, next)
        assertNull(future.current(now.toInstant()))
        assertNull(weatherAdvice(future, now, true))
        assertEquals(listOf(later, next), future.visibleHours(now.toInstant()))
        assertEquals(listOf(later, next), forecast(hour(-1), later, next).visibleHours(now.toInstant()))
        assertTrue(forecast(hour(-1)).visibleHours(now.toInstant()).isEmpty())
        assertTrue(future.visibleHours(future.showUntil).isEmpty())
        val full = forecast(*(0..15).map { hour(it) }.toTypedArray())
        assertEquals(full.hours.take(12), full.visibleHours(now.toInstant()))
    }

    @Test fun timestampsUseThePhoneZoneAndDistinguishTheNextDay() {
        val local = start.atZone(ZoneId.of("Asia/Kathmandu"))
        val clock = WeatherClock(local, true)
        assertEquals("14:45", clock.label(hour(1).at))
        val afterMidnight = hour(11).at
        val expected = afterMidnight.atZone(local.zone).format(DateTimeFormatter.ofPattern("EEE HH:mm"))
        assertEquals(expected, clock.label(afterMidnight))
        assertEquals(local.plusHours(1).format(DateTimeFormatter.ofPattern("h:mm a")),
            WeatherClock(local, false).label(hour(1).at))
    }

    @Test fun fallBackHoursAreDistinguishedByTheirActualOffsets() {
        val zone = ZoneId.of("America/New_York")
        val clock = WeatherClock(Instant.parse("2026-11-01T04:15:00Z").atZone(zone), true)
        assertEquals("01:00 -04:00", clock.label(Instant.parse("2026-11-01T05:00:00Z")))
        assertEquals("01:00 -05:00", clock.label(Instant.parse("2026-11-01T06:00:00Z")))
        assertEquals("02:00", clock.label(Instant.parse("2026-11-01T07:00:00Z")))
    }

    @Test fun precipitationDistinguishesAbsentZeroAndTraceInBothUnitSystems() {
        val number = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
        val trace = hour(0, "lightrain", 0.1)
        assertEquals("<${number.format(0.01)} in", trace.precipitation(Units.IMPERIAL))
        assertEquals("${number.format(0.1)} mm", trace.precipitation(Units.METRIC))
        assertEquals("${number.format(1)} in", hour(0, mm = 25.4).precipitation(Units.IMPERIAL))
        assertEquals("${number.format(0)} in", hour(0).precipitation(Units.IMPERIAL))
        assertNull(hour(0, mm = null).precipitation(Units.METRIC))
        val advice = requireNotNull(weatherAdvice(forecast(trace, hour(1)), now, true, Units.IMPERIAL))
        assertTrue(advice.reason.contains(requireNotNull(trace.precipitation(Units.IMPERIAL))))
        assertFalse(advice.reason.contains("mm"))
    }

    @Test fun aPausedHomeKeepsTheOriginalRetryDeadline() {
        val retry = WeatherRetry()
        assertEquals(0L, retry.remaining(12_000))
        retry.failed(WeatherFailure.NETWORK, 12_000)
        assertEquals(270_000L, retry.remaining(42_000))
        assertEquals(0L, retry.remaining(312_000))
        retry.failed(WeatherFailure.LIMITED, 312_000)
        assertEquals(897_000L, retry.remaining(315_000))
        assertEquals(WeatherFailure.LIMITED, retry.reason)
        retry.reset()
        assertNull(retry.reason)
        assertEquals(0L, retry.remaining(315_000))
    }

    @Test fun aThunderOrSnowHourDoesNotInviteAnOutdoorWalk() {
        for (symbol in listOf("rainshowersandthunder_day", "snow", "heavysleet", "fog")) {
            val advice = requireNotNull(weatherAdvice(forecast(hour(0, symbol, 0.2), hour(1)), now, true))
            assertTrue(advice.indoors)
        }
    }
}
