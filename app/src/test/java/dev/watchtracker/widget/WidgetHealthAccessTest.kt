package dev.watchtracker.widget

import dev.watchtracker.data.HealthSync
import dev.watchtracker.domain.BioAgeReport
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetHealthAccessTest {
    private val access = WidgetHealthAccess()
    private val steps = HealthSync.SyncRules.scope(listOf("StepsRecord"), false)
    private val both = HealthSync.SyncRules.scope(listOf("StepsRecord", "SleepSessionRecord"), false)

    @Test fun onlyKnownScopesCoveredByCurrentReadsCanStayVisible() {
        access.observe(both)
        assertTrue(access.covers(steps))
        assertTrue(access.covers(both))
        assertFalse(access.covers(null))
        assertFalse(access.covers(""))
        assertFalse(access.covers("Steps"))
        assertFalse(access.covers(HealthSync.SyncRules.scope(listOf("StepsRecord"), true)))
        access.observe(steps)
        assertFalse(access.covers(both))
        access.observe(null)
        assertFalse(access.covers(steps))
    }

    @Test fun identicalReadsKeepTheSnapshotEvenIfBackgroundAccessChanges() {
        val first = requireNotNull(access.observe(steps))
        // Background permission is checked separately and never enters the read signature.
        assertSame(first, access.observe(steps))
        assertTrue(access.accepts(first))
        assertTrue(access.covers(steps))
    }

    @Test fun latePublicationCannotRestoreARevokedReadingEvenAfterRegrant() {
        val old = requireNotNull(access.observe(both))
        access.observe(steps)
        assertFalse(access.accepts(old))
        val reduced = requireNotNull(access.observe(steps))
        access.observe(null)
        val current = requireNotNull(access.observe(both))
        assertFalse(access.accepts(old))
        assertFalse(access.accepts(reduced))
        assertTrue(access.accepts(current))
    }

    @Test fun missingOrInvalidAgeClearsThePriorWidgetScore() {
        val report = BioAgeReport(35, 34.2, emptyList(), null, 80, LocalDate.of(2026, 4, 2))
        val json = JSONObject(requireNotNull(widgetBioJson(report)))
        assertEquals(34.2, json.getDouble("b"), 0.001)
        assertEquals("2026-04-02", json.getString("asOf"))
        assertFalse(json.has("w"))
        assertNull(widgetBioJson(null))
        assertNull(widgetBioJson(report.copy(biological = Double.NaN)))
        assertNull(widgetBioJson(report.copy(weekAgo = Double.POSITIVE_INFINITY)))
    }
}
