package dev.watchtracker.ui.screens

import dev.watchtracker.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ReloadBannerTest {
    private val previous = Instant.EPOCH
    private val updated = previous.plusSeconds(15)
    private val success = UiState(lastUpdated = updated, reloadMessage = "Health Connect data reloaded")

    @Test fun completedManualReloadUsesTheActualCheckTime() {
        assertEquals(updated, completedReload(previous, success))
        assertEquals(updated, completedReload(Instant.MIN, success))
    }

    @Test fun backgroundAndStaleUpdatesDoNotLeaveSettings() {
        assertNull(completedReload(null, success))
        assertNull(completedReload(updated, success))
        assertNull(completedReload(previous, success.copy(reloadMessage = null)))
        assertNull(completedReload(previous, success.copy(refreshing = true)))
    }

    @Test fun partialAndFailedReadsKeepTheErrorVisible() {
        assertNull(completedReload(previous, success.copy(syncFailed = true, reloadMessage = "Partial")))
        assertNull(completedReload(previous, success.copy(syncFailed = true, lastUpdated = null)))
    }
}
