package dev.watchtracker.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HistoryWindowTest {
    private val today = LocalDate.of(2026, 12, 18)

    @Test fun normalWindowsKeepTheExistingCacheAndUnknownSettingsFallBack() {
        assertEquals(HistoryWindow.RECENT, HistoryWindow.fromDays(-1))
        assertEquals(HistoryWindow.RECENT, HistoryWindow.fromDays(0))
        for (window in HistoryWindow.entries) {
            assertEquals(window, HistoryWindow.fromDays(window.days))
            if (window.days <= 365) {
                assertEquals(today.minusDays(400), retentionStart(today, window.days + SCORING_BASELINE, null))
            }
        }
    }

    @Test fun shortWidgetRequestsPreserveExtendedHistoryIncludingScoringBaseline() {
        val extended = retentionStart(today, HistoryWindow.TWO_YEARS.days + SCORING_BASELINE, null)
        assertEquals(today.minusDays(760), extended)
        assertEquals(extended, retentionStart(today, 30, extended))
        assertEquals(extended.plusDays(1), retentionStart(today.plusDays(1), 30, extended))
        assertEquals(extended, retentionStart(today, 60, today.minusYears(8)))
    }
}
