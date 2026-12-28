package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HomeDayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 9)
    private val yesterday = today.minusDays(1)

    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    /** Steps yesterday, nothing yet today: before noon Home's automatic day is yesterday. */
    private val days = Scoring.buildDays(
        empty().copy(activity = mapOf(yesterday to DailyActivity(steps = 3994, activeKcal = null, totalKcal = null))),
        UserSettings(),
        today,
        30,
    )

    @Test
    fun `before noon with no sleep today the automatic day is yesterday`() {
        assertEquals(yesterday, HomeDay.auto(days, today, hour = 2))
        assertEquals(today, HomeDay.auto(days, today, hour = 13))
    }

    @Test
    fun `a picked date keeps showing while its older window is still loading`() {
        // The user taps a date before the loaded window; until it loads it isn't in days.
        val old = today.minusDays(80)
        assertEquals(old, HomeDay.select(old, picked = true, settled = true, days = days, today = today, hour = 2))
    }

    @Test
    fun `once settled the automatic day never jumps back to yesterday on a refresh`() {
        // Opened after noon on today; a later refresh at 11:00 the next morning must not
        // yank the screen back a day while the user is looking at it.
        assertEquals(today, HomeDay.select(today, picked = false, settled = true, days = days, today = today, hour = 2))
    }

    @Test
    fun `the cached and synced passes of one load agree when the data agrees`() {
        val first = HomeDay.select(today, picked = false, settled = false, days = days, today = today, hour = 2)
        val second = HomeDay.select(first, picked = false, settled = true, days = days, today = today, hour = 2)
        assertEquals(first, second)
    }

    @Test
    fun `once settled it still moves forward to today when you're up`() {
        assertEquals(today, HomeDay.select(yesterday, picked = false, settled = true, days = days, today = today, hour = 12))
    }
}
