package dev.watchtracker.ui.screens

import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.SleepSummary
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class RecoveryInsightsTest {
    private val end = LocalDate.of(2026, 12, 18)
    private val habit = Behavior.HYDRATED
    private fun entry(ago: Long, yes: Boolean) = JournalEntry(end.minusDays(ago), mapOf(habit to yes))
    private fun reading(ago: Long, recovery: Int?, sleep: Int? = null): DayMetrics {
        val hours = Duration.ofHours(8)
        val night = sleep?.let {
            SleepSummary(Instant.EPOCH, Instant.EPOCH.plus(hours), hours, hours, hours, emptyMap(), emptyList(), 1.0, it)
        }
        return DayMetrics(end.minusDays(ago), recovery, null, null, emptyList(), night, null, false,
            null, null, null, null, null, null, null, emptyList(), emptyList())
    }

    @Test fun onlyScoredAnswersCountAndTabsUseDifferentMeasurements() {
        val entries = listOf(entry(0, true), entry(1, true), entry(2, false), entry(3, false))
        val days = listOf(reading(0, 80, 77), reading(1, 70, 80), reading(2, 60, 90), reading(3, 50))
        val recovery = recoveryHabits(entries, days, end, sleep = false).single()
        assertEquals(20.0, requireNotNull(recovery.impact).difference, .001)
        val sleep = recoveryHabits(entries, days, end, sleep = true).single()
        assertEquals(2, sleep.yes)
        assertEquals(1, sleep.no)
        assertNull(sleep.impact)
    }

    @Test fun selectedDayEndsTheWindowAndRevisionsCannotUnlockAHabit() {
        val entries = listOf(entry(-1, true), entry(0, false), entry(0, true), entry(1, false),
            entry(2, false), entry(89, true), entry(90, false))
        val days = listOf(-1L, 0L, 1L, 89L, 90L).map { reading(it, 80) } + reading(2, null)
        val row = recoveryHabits(entries, days, end, sleep = false).single()
        assertEquals(2, row.yes)
        assertEquals(1, row.no)
        assertNull(row.impact)
        assertTrue(recoveryHabits(emptyList(), days, end, sleep = false).isEmpty())
    }
}
