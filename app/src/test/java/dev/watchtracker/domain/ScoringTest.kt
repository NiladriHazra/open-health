package dev.watchtracker.domain

import dev.watchtracker.data.FakeWatchData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ScoringTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 8)
    private val now = today.atTime(21, 0).atZone(zone).toInstant()

    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = date.atTime(hour, minute).atZone(zone).toInstant()

    @Test
    fun `no data gives no scores`() {
        val days = Scoring.buildDays(empty(), UserSettings(), today, 7)
        assertEquals(7, days.size)
        assertTrue(days.all { it.recovery == null && it.strain == null && it.sleep == null })
    }

    @Test
    fun `hr zones follow percent of max`() {
        assertNull(Scoring.hrZone(90, 200))
        assertEquals(0, Scoring.hrZone(100, 200))
        assertEquals(2, Scoring.hrZone(150, 200))
        assertEquals(4, Scoring.hrZone(210, 200))
    }

    @Test
    fun `an hour in zone 4 gives a hard but bounded strain`() {
        val samples = (0 until 60).map { HrSample(at(today, 7).plusSeconds(it * 60L), 165) }
        val day = Scoring.buildDays(empty().copy(heartRate = samples), UserSettings(age = 25), today, 1).single()
        // 165 / 190 = 87% -> zone 4; heart-rate reserve (165 - 60) / 130 = 0.81 for ~60 min -> TRIMP ~146.
        assertEquals(4, day.zoneMinutes.indexOfFirst { it > 0 } + 1)
        val strain = day.strain!!
        assertTrue("strain was $strain", strain in 14.0..16.5)
    }

    @Test
    fun `sleep excludes awake time and is scored against need`() {
        val start = at(today.minusDays(1), 23)
        val stages = listOf(
            StageSpan(start, start.plusSeconds(1800), SleepStage.AWAKE),
            StageSpan(start.plusSeconds(1800), start.plusSeconds(1800 + 6 * 3600), SleepStage.LIGHT),
        )
        val session = SleepSession(start, start.plusSeconds(1800 + 6 * 3600), stages)
        val day = Scoring.buildDays(empty().copy(sleep = listOf(session)), UserSettings(sleepNeedHours = 8.0), today, 1).single()
        val sleep = day.sleep!!
        assertEquals(360, sleep.asleep.toMinutes())
        assertEquals(75, sleep.performance)
    }

    @Test
    fun `lower resting hr than baseline raises recovery`() {
        fun nightHr(date: LocalDate, bpm: Int) = (0 until 40).map { HrSample(at(date.minusDays(1), 23).plusSeconds(it * 600L), bpm) }
        fun night(date: LocalDate) = SleepSession(at(date.minusDays(1), 23), at(date, 7), emptyList())
        val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }

        fun recoveryWithTonight(bpm: Int): Int {
            val hr = dates.flatMap { d -> nightHr(d, if (d == today) bpm else 58 + (d.dayOfMonth % 3)) }
            val raw = empty().copy(heartRate = hr, sleep = dates.map(::night))
            return Scoring.buildDays(raw, UserSettings(), today, 7).last().recovery!!
        }
        assertTrue(recoveryWithTonight(52) > recoveryWithTonight(66))
    }

    @Test
    fun `a month of realistic data produces a full month of scores`() {
        val days = Scoring.buildDays(FakeWatchData.load(30, zone, now), UserSettings(), today, 30)
        assertEquals(30, days.size)
        val scored = days.count { it.recovery != null }
        assertTrue("only $scored days scored", scored >= 28)
        days.mapNotNull { it.recovery }.forEach { assertTrue(it in 1..99) }
        days.mapNotNull { it.strain }.forEach { assertTrue(it in 0.0..21.0) }
        assertNotNull(days.last().sleep)
    }
}
