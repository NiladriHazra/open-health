package dev.watchtracker.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class SyncRulesTest {
    private val rules = HealthSync.SyncRules
    private val today = LocalDate.of(2026, 10, 10)
    private val windowStart = today.minusDays(60)

    @Test
    fun `a full read never narrows what was cached`() {
        // The widget worker asks for less than the app had synced (a year, after a Trends 1Y view).
        val window = Instant.parse("2026-08-10T18:30:00Z")
        val cachedFrom = Instant.parse("2025-09-08T18:30:00Z")
        assertEquals(cachedFrom, rules.fullReadFrom(window, cachedFrom))
        assertEquals(window, rules.fullReadFrom(window, null))
        assertEquals(window, rules.fullReadFrom(window, Instant.parse("2026-09-01T00:00:00Z")))
    }

    @Test
    fun `recent days are always re-totalled`() {
        assertEquals(today.minusDays(2), rules.activityFrom(today, windowStart, extended = false, backlog = null, totalsDeleted = false))
    }

    @Test
    fun `a backlog re-totals every day it touched`() {
        val backlog = today.minusDays(9)
        assertEquals(backlog, rules.activityFrom(today, windowStart, extended = false, backlog = backlog, totalsDeleted = false))
        assertEquals(windowStart, rules.activityFrom(today, windowStart, false, today.minusDays(400), false))
    }

    @Test
    fun `deleting steps from an older day re-totals the whole window`() {
        // A deletion has no time, so the day it belonged to is unknown: steps deleted in Samsung
        // Health for last week must not keep counting on that day.
        assertEquals(windowStart, rules.activityFrom(today, windowStart, extended = false, backlog = null, totalsDeleted = true))
    }

    @Test
    fun `an extended window is totalled from its new start`() {
        assertEquals(windowStart, rules.activityFrom(today, windowStart, extended = true, backlog = null, totalsDeleted = false))
    }

    @Test fun selectedHistoricalDayRefreshesEvenWithoutAChangeTokenEvent() {
        val chosen = today.minusDays(19)
        assertEquals(chosen, rules.activityFrom(today, windowStart, false, null, false, chosen))
        assertEquals(windowStart, rules.activityFrom(today, windowStart, false, null, false, today.minusYears(1)))
        assertEquals(today.minusDays(25), rules.activityFrom(today, windowStart, false, today.minusDays(25), false, chosen))
    }

    @Test fun onlyCompleteReadsCountIncludingLegitimateEmptyDays() {
        assertEquals(true, rules.complete(true, emptySet(), false))
        assertEquals(false, rules.complete(false, emptySet(), false))
        assertEquals(false, rules.complete(true, setOf("watch"), false))
        assertEquals(false, rules.complete(true, emptySet(), true))
    }

    @Test fun changesToTotalsOrHistoryAccessInvalidateCachedScope() {
        val initial = rules.scope(listOf("HeartRateRecord"), false)
        val withSteps = rules.scope(listOf("HeartRateRecord", "StepsRecord"), false)
        assertEquals(false, withSteps == initial)
        assertEquals(false, withSteps == rules.scope(listOf("HeartRateRecord", "StepsRecord"), true))
        assertEquals(withSteps, rules.scope(listOf("StepsRecord", "HeartRateRecord"), false))
    }
}
