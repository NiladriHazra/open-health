package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class SleepDedupeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(h: Int, m: Int) = LocalDateTime.of(2026, 10, 10, h, m).atZone(zone).toInstant()
    private fun session(a: Pair<Int, Int>, b: Pair<Int, Int>) =
        SleepSession(at(a.first, a.second), at(b.first, b.second), listOf(StageSpan(at(a.first, a.second), at(b.first, b.second), SleepStage.LIGHT)))

    @Test
    fun `a night written whole and in pieces counts once`() {
        // What Samsung Health wrote for Oct 10: 2:51 to 7:37, 7:37 to 11:03, and 2:51 to 11:03.
        val whole = session(2 to 51, 11 to 3)
        val kept = Scoring.distinctSleep(listOf(session(7 to 37, 11 to 3), session(2 to 51, 7 to 37), whole))
        assertEquals(listOf(whole), kept)
    }

    @Test
    fun `separate sleeps both stay`() {
        val night = session(1 to 0, 7 to 0)
        val nap = session(14 to 0, 15 to 0)
        assertEquals(listOf(night, nap), Scoring.distinctSleep(listOf(nap, night)))
    }
}
