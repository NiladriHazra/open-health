package dev.watchtracker.ui.screens

import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstNightSyncTest {
    private val date = LocalDate.of(2026, 12, 15)
    private val opened = Instant.parse("2026-12-15T08:30:00Z")
    private val day = DayMetrics(date, null, null, null, emptyList(), null, null, false, null, null, null,
        350L, null, null, null, emptyList(), emptyList())
    private val home = UiState(phase = Phase.Ready, days = listOf(day), selectedDate = date, lastUpdated = opened)

    @Test fun refreshingOverridesAnEarlierFailureAndSuccessNeedsARealRead() {
        val active = home.copy(refreshing = true, syncFailed = true, lastUpdated = null, days = emptyList())
        assertEquals(NightSync.READING, firstNightSync(active, date, opened))
        assertEquals(NightSync.COMPLETE, firstNightSync(home.copy(lastUpdated = opened.plusSeconds(2)), date, opened))
        assertNull(firstNightSync(home.copy(syncFailed = true), date, opened))
        assertNull(firstNightSync(home.copy(phase = Phase.NeedsPermission), date, opened))
        assertNull(firstNightSync(home.copy(lastUpdated = null), date, opened))
        assertNull(firstNightSync(home.copy(lastUpdated = opened.minusSeconds(30)), date, opened))
    }

    @Test fun aBlankWakeDayOrReadingsFromAnotherDayStayQuiet() {
        val noReadings = home.copy(days = listOf(day.copy(steps = null), day.copy(date = date.minusDays(1))))
        assertNull(firstNightSync(noReadings, date, opened))
        assertNull(firstNightSync(home, date.plusDays(1), opened))
    }
}
