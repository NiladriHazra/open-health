package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReadinessTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 9)

    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    private fun nightOn(date: LocalDate) = SleepSession(
        start = date.minusDays(1).atTime(23, 0).atZone(zone).toInstant(),
        end = date.atTime(7, 0).atZone(zone).toInstant(),
        stages = emptyList(),
    )

    @Test
    fun `no nights reads zero of three`() {
        val days = Scoring.buildDays(empty(), UserSettings(), today, 7)
        assertEquals(0, Readiness.nightsTracked(days))
        assertEquals("Ready after 3 nights (0/3)", Readiness.nightsToGo(days))
    }

    @Test
    fun `nights count up and cap at three`() {
        val one = Scoring.buildDays(empty().copy(sleep = listOf(nightOn(today))), UserSettings(), today, 7)
        assertEquals("Ready after 3 nights (1/3)", Readiness.nightsToGo(one))
        val five = Scoring.buildDays(empty().copy(sleep = (0L until 5L).map { nightOn(today.minusDays(it)) }), UserSettings(), today, 7)
        assertEquals(5, Readiness.nightsTracked(five))
        assertEquals("Ready after 3 nights (3/3)", Readiness.nightsToGo(five))
    }

    @Test
    fun `strain shows from any heart rate and is absent with none`() {
        // A handful of resting readings (the "every 10 minutes" case) still yields a real strain.
        val sparse = (0 until 6).map { HrSample(today.atTime(9, it * 10).atZone(zone).toInstant(), 72) }
        val withHr = Scoring.buildDays(empty().copy(heartRate = sparse), UserSettings(age = 23), today, 1).single()
        assertNotNull(withHr.strain)
        val without = Scoring.buildDays(empty(), UserSettings(age = 23), today, 1).single()
        assertNull(without.strain)
    }
}
