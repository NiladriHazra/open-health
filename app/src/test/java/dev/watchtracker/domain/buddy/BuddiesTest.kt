package dev.watchtracker.domain.buddy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class BuddiesTest {
    private val nine = Routine("r", LocalTime.of(9, 0), task = "Morning check-in")
    private val friday = LocalDate.of(2026, 10, 9)

    @Test
    fun `a routine is due once, from its time, for three hours`() {
        assertFalse(nine.isDue(friday.atTime(8, 59)))
        assertTrue(nine.isDue(friday.atTime(9, 0)))
        assertTrue(nine.isDue(friday.atTime(11, 30)))
        assertFalse(nine.isDue(friday.atTime(23, 0)))
        assertFalse(nine.copy(lastRun = friday).isDue(friday.atTime(9, 30)))
        assertFalse(nine.copy(enabled = false).isDue(friday.atTime(9, 30)))
    }

    @Test
    fun `a weekday routine skips the weekend`() {
        val weekdays = nine.copy(days = DayOfWeek.entries.filter { it.value <= 5 }.toSet())
        assertTrue(weekdays.isDue(LocalDateTime.of(friday, LocalTime.of(9, 5))))
        assertFalse(weekdays.isDue(LocalDateTime.of(friday.plusDays(1), LocalTime.of(9, 5))))
        assertEquals("Weekdays at 09:00", weekdays.describe())
    }

    @Test
    fun `the selector keeps known members in order, three at most, and falls back to the first`() {
        val members = listOf("atom", "sleep", "diet", "mind")
        assertEquals(listOf("diet", "sleep"), Buddies.parseSpeakers("""{"speakers":["diet","nobody","sleep","diet"]}""", members))
        assertEquals(listOf("atom", "sleep", "diet"), Buddies.parseSpeakers("""{"speakers":["atom","sleep","diet","mind"]}""", members))
        assertEquals(listOf("atom"), Buddies.parseSpeakers("not json", members))
    }

    @Test
    fun `built-in buddies only get the tools of their groups`() {
        val sleep = Buddies.builtIns.first { it.id == "sleep" }
        assertTrue("set_alarm" in sleep.allowedTools())
        assertFalse("add_medicine" in sleep.allowedTools())
        assertTrue(Buddies.builtIns.first { it.id == Buddies.ATOM }.allowedTools().containsAll(ToolGroup.entries.flatMap { it.tools }))
    }
}
