package dev.watchtracker.ui.screens

import dev.watchtracker.domain.Scoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartZoneSettingsTest {
    @Test fun everyDisplayedBpmMatchesTheDailyAndWorkoutClassifier() {
        for (maximum in 130..220) {
            val ranges = heartZoneBands(maximum)
            assertEquals(6, ranges.size)
            assertEquals(0, ranges.first().first)
            assertEquals(null, ranges.last().last)
            for (bpm in 0..maximum + 10) {
                val matching = ranges.indices.single {
                    val band = ranges[it]
                    bpm >= band.first && (band.last == null || bpm <= band.last)
                }
                assertEquals((Scoring.hrZone(bpm, maximum) ?: -1) + 1, matching)
            }
        }
    }

    @Test fun noBandsAreInventedIfMaximumIsUnavailable() {
        assertTrue(heartZoneBands(0).isEmpty())
        assertTrue(heartZoneBands(-1).isEmpty())
    }
}
