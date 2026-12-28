package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DataCorrectnessTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 9)
    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = date.atTime(hour, minute).atZone(zone).toInstant()
    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    @Test
    fun `afternoon hrv never stands in for the night`() {
        // Oct 9: slept 6:29 to 10:25, and the watch's only RMSSD readings came that afternoon.
        val night = SleepSession(at(today, 6, 29), at(today, 10, 25), emptyList())
        val afternoon = (0 until 12).map { TimedValue(at(today, 14).plusSeconds(it * 600L), 44.0) }
        val day = Scoring.buildDays(empty().copy(sleep = listOf(night), hrv = afternoon), UserSettings(), today, 1).single()
        assertNull(day.hrv)
    }

    @Test
    fun `overnight hrv is the night's value, and a day without sleep still shows its readings`() {
        val night = SleepSession(at(today, 0), at(today, 7), emptyList())
        val hrv = listOf(TimedValue(at(today, 3), 60.0), TimedValue(at(today, 5), 70.0), TimedValue(at(today, 15), 30.0))
        assertEquals(65.0, Scoring.buildDays(empty().copy(sleep = listOf(night), hrv = hrv), UserSettings(), today, 1).single().hrv!!, 0.001)
        assertEquals(160.0 / 3, Scoring.buildDays(empty().copy(hrv = hrv), UserSettings(), today, 1).single().hrv!!, 0.001)
    }

    @Test
    fun `background scoring uses the profile's sex and age like the app`() {
        // The widget worker used the saved settings alone (sex unknown), so a woman's max heart
        // rate came out by Tanaka (193 at 22) instead of Gulati (187): different strain and zones.
        val profile = UserProfile(sex = Sex.FEMALE, birthDate = LocalDate.of(2004, 1, 1))
        val settings = Personalise.scoringSettings(profile, UserSettings(age = 30), today)
        assertEquals(22, settings.age)
        assertEquals(Personalise.maxHr(profile, UserSettings(age = 30), today), settings.maxHr)
        assertEquals(187, settings.maxHr)
    }
}
