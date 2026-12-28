package dev.watchtracker.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PressureReadingsTest {
    private val now = Instant.parse("2026-12-15T05:15:00Z")
    private val sample = BloodPressure(now.minusSeconds(120), 120.0, 80.0)
    private val cuff = sample.copy(time = now.minusSeconds(40))
    private val history = PressureReadings.history(listOf(cuff), listOf(sample))

    @Test fun showsNewestFirstAndKeepsSource() {
        assertEquals(listOf(PressureEntry(cuff, false), PressureEntry(sample, true)), history)
    }

    @Test fun allowsEditingYourOwnReadingButNeverOverwritingAnImport() {
        assertNull(PressureReadings.issue(sample.copy(systolic = 124.0), history, sample, now))
        assertNotNull(PressureReadings.issue(sample, history, null, now))
        assertNotNull(PressureReadings.issue(cuff.copy(time = now.minusSeconds(60)), history, sample, now))
    }

    @Test fun rejectsReversedOrMissingValuesAndFutureTimes() {
        for (bad in listOf(sample.copy(systolic = 60.0), sample.copy(diastolic = 0.0),
            sample.copy(time = now.plusSeconds(60)))) {
            assertNotNull(PressureReadings.issue(bad, emptyList(), null, now))
        }
    }
}
