package dev.watchtracker.ui.screens

import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.data.betaDismissalKey
import dev.watchtracker.domain.DayMetrics
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class HomeBetaEntryTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val blank = DayMetrics(today, null, null, null, emptyList(), null, null, false,
        null, null, null, null, null, null, null, emptyList(), emptyList())
    private val state = UiState(phase = Phase.Ready, days = listOf(blank), selectedDate = today, lastUpdated = Instant.EPOCH)

    @Test fun onlyOfferOnAnEmptyDashboardAfterASuccessfulRead() {
        assertTrue(homeBetaEligible(state, emptyOverview = true))
        assertFalse(homeBetaEligible(state, emptyOverview = false))
        assertFalse(homeBetaEligible(state.copy(profileDone = false), true))
        assertFalse(homeBetaEligible(state.copy(watchSetup = true), true))
        assertFalse(homeBetaEligible(state.copy(lastUpdated = null, refreshing = true), true))
        assertFalse(homeBetaEligible(state.copy(syncFailed = true), true))
        assertFalse(homeBetaEligible(state.copy(phase = Phase.NeedsPermission), true))
    }

    @Test fun secondaryReadingsAcrossTheWholeWindowKeepTheCardHidden() {
        assertFalse(emptyBetaOverview(emptyList()))
        assertTrue(emptyBetaOverview(listOf(blank)))
        val yesterday = blank.copy(date = today.minusDays(1))
        for (day in listOf(yesterday.copy(hrv = 38.0), yesterday.copy(activeKcal = 220.0),
                yesterday.copy(distanceM = 3200.0), yesterday.copy(spo2 = 98.0))) {
            assertFalse(emptyBetaOverview(listOf(day, blank)))
        }
    }

    @Test fun dismissalStaysWithTheSameAccountOrLocalProfile() {
        val previous = betaDismissalKey("first-profile")
        assertEquals(previous, betaDismissalKey("first-profile"))
        assertNotEquals(previous, betaDismissalKey("other-profile"))
        assertNotEquals(previous, betaDismissalKey(null))
        assertFalse("first-profile" in previous)
    }
}
