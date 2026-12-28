package dev.watchtracker

import dev.watchtracker.domain.DayMetrics
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Instant

class UiStateRefreshTest {
    // A deterministic regression check for StateFlow equality, independent of CPU speed.
    private fun unreadHistory() = object : AbstractList<DayMetrics>() {
        override val size = 365
        override fun get(index: Int): DayMetrics = error("Refresh metadata should resolve equality before reading history")
    }

    @Test fun finishingSyncDoesNotWalkEveryDay() {
        val cached = UiState(phase = Phase.Ready, refreshing = true, days = unreadHistory())
        val synced = cached.copy(refreshing = false, days = unreadHistory())
        assertNotEquals(cached, synced)
    }

    @Test fun changedSyncTimestampDoesNotWalkEveryDay() {
        val previous = UiState(phase = Phase.Ready, days = unreadHistory())
        assertNotEquals(previous, previous.copy(lastUpdated = Instant.EPOCH, days = unreadHistory()))
    }
}
