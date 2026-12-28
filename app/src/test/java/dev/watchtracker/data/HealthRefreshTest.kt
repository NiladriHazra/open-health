package dev.watchtracker.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthRefreshTest {
    private val clock = HealthRefresh()
    private val today = LocalDate.of(2026, 10, 10)
    private val zone = ZoneOffset.UTC

    @Test fun automaticSharingRequiresMatchingGrantsAndACompletePass() {
        fun usable(scope: String?, token: String? = "token", finished: Long? = 1L, sharing: Boolean = true) =
            HealthSync.SyncRules.canUseCache("steps", scope, sharing, token, finished)
        assertTrue(usable("steps"))
        assertFalse(usable(null))
        assertFalse(usable("sleep,steps"))
        assertFalse(usable("history,steps"))
        assertFalse(usable("steps", token = ""))
        assertFalse(usable("steps", finished = null))
        assertTrue(usable("steps", token = "", finished = null, sharing = false))
        assertFalse(usable("sleep,steps", sharing = false))
    }

    @Test fun unavailableProviderCanRecoverWithoutReopeningOrAnotherPermissionRequest() {
        clock.success(1_000, today, zone)
        clock.failed(2_000, HealthRefresh.Request(explicit = false, fullRead = false))
        assertFalse(clock.blocked)
        assertEquals(0L, clock.delayMs(32_000, today, zone))
        clock.granted()
        clock.success(33_000, today, zone)
        assertEquals(120_000L, clock.delayMs(33_000, today, zone))
    }

    @Test fun visiblePollingResumeAndWatchUseOneDeadline() {
        assertEquals(0L, clock.delayMs(1_000, today, zone))
        clock.success(1_000, today, zone)
        assertEquals(115_000L, clock.delayMs(6_000, today, zone))
        assertEquals(15_000L, clock.delayMs(6_000, today, zone, resume = true))
        clock.watchPending = true
        assertEquals(55_000L, clock.delayMs(6_000, today, zone))
        assertEquals(0L, clock.delayMs(61_000, today, zone))
        assertEquals(0L, clock.delayMs(6_000, today.plusDays(1), zone))
        assertEquals(0L, clock.delayMs(6_000, today, ZoneId.of("Asia/Kolkata")))
    }

    @Test fun permissionDenialSleepsUntilAccessIsRechecked() {
        clock.success(1_000, today, zone)
        clock.denied()
        clock.watchPending = true
        assertEquals(Long.MAX_VALUE, clock.delayMs(9_000, today.plusDays(1), zone, resume = true))
        clock.granted()
        assertEquals(0L, clock.delayMs(9_000, today, zone))
        clock.success(10_000, today, zone)
        clock.granted(scopeChanged = true)
        assertEquals(0L, clock.delayMs(10_001, today, zone))
    }

    @Test fun failureBackoffOutlastsWatchBurstsAndResumeThenResetsAfterSuccess() {
        var now = 1_000L
        for (delay in listOf(30_000L, 60_000L, 120_000L, 240_000L, 300_000L, 300_000L)) {
            clock.failed(now, clock.takeRequest())
            clock.watchPending = true
            assertEquals(delay, clock.delayMs(now, today, zone, resume = true))
            now += delay
            assertEquals(0L, clock.delayMs(now, today, zone))
        }
        clock.success(now, today, zone)
        clock.failed(now, clock.takeRequest())
        assertEquals(30_000L, clock.delayMs(now, today, zone))
        assertTrue(HealthRefresh.retryWorker(0))
        assertTrue(HealthRefresh.retryWorker(1))
        assertFalse(HealthRefresh.retryWorker(2))
    }

    @Test fun aQueuedWiderWindowSurvivesBothFailureAndSuccess() {
        val first = clock.takeRequest()
        clock.request() // While Health Connect was suspended the selected date moved back a year.
        clock.failed(1_000, first)
        assertEquals(0L, clock.delayMs(1_000, today, zone))
        assertTrue(clock.takeRequest().explicit)
        clock.request()
        clock.request(fullRead = true)
        clock.request()
        clock.success(2_000, today, zone)
        assertEquals(0L, clock.delayMs(2_000, today, zone))
        assertEquals(HealthRefresh.Request(true, true), clock.takeRequest())
        assertEquals(120_000L, clock.delayMs(2_000, today, zone))
    }

    @Test fun interruptedAndIncompleteRebuildsKeepTheirIntent() {
        clock.request(fullRead = true)
        clock.interrupted(clock.takeRequest())
        val resumed = clock.takeRequest()
        assertEquals(HealthRefresh.Request(true, true), resumed)
        clock.failed(1_000, resumed)
        clock.defer(clock.takeRequest()) // A permission probe during the retry delay.
        assertEquals(30_000L, clock.delayMs(1_000, today, zone))
        assertEquals(HealthRefresh.Request(false, true), clock.takeRequest())
    }

    @Test fun onlyAFreshMatchingBackgroundPassCanReplaceAForegroundRead() {
        val at = Instant.parse("2026-10-10T12:00:00Z").toEpochMilli()
        val pass = HealthSync.CompletedPass("steps", zone, 60, DataSource.FITBIT, true, today, at)
        assertTrue(pass.coversForeground("steps", zone, 60, DataSource.FITBIT, at + 20_000))
        assertFalse(pass.coversForeground("steps", zone, 365, DataSource.FITBIT, at))
        assertFalse(pass.coversForeground("hr", zone, 60, DataSource.FITBIT, at))
        assertFalse(pass.coversForeground("steps", zone, 60, DataSource.SAMSUNG_HEALTH, at))
        // The activity could stop after its database write but before publishing to widgets.
        assertFalse(pass.copy(background = false).coversForeground("steps", zone, 60, DataSource.FITBIT, at))
        assertFalse(pass.coversForeground("steps", zone, 60, DataSource.FITBIT, at + 60_000))
        assertFalse(pass.coversForeground("steps", zone, 60, DataSource.FITBIT, at - 1))
        val midnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        assertFalse(pass.copy(at = midnight - 1).coversForeground("steps", zone, 60, DataSource.FITBIT, midnight))
    }

    @Test fun noHistoryStartsWithWholeDaysAndKeepsTheEarliestSuccessfulBoundary() {
        val now = Instant.parse("2026-10-10T12:00:00Z")
        val initial = Instant.parse("2026-09-11T00:00:00Z")
        assertEquals(initial, HealthSync.SyncRules.ordinaryFrom(now, zone, null))
        assertEquals(initial, HealthSync.SyncRules.ordinaryFrom(now.plusSeconds(86_400), zone, initial))
    }
}
