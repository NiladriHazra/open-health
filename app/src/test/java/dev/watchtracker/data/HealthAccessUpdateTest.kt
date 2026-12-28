package dev.watchtracker.data

import dev.watchtracker.domain.FocusArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthAccessUpdateTest {
    private val supported = mapOf("sleep" to "Sleep", "temperature" to "Skin temperature",
        "power" to "Power", "glucose" to "Blood glucose")
    private val sleep = setOf(FocusArea.SLEEP)
    private val connected = setOf("sleep")

    @Test fun firstRunAndPreviouslyDeclinedPermissionsStayQuiet() {
        val initial = healthAccessUpdate(null, supported, connected, sleep)
        assertTrue(initial.offered.isEmpty())
        assertEquals(supported.keys, initial.known)
        val reduced = healthAccessUpdate(initial.known, supported - "temperature", connected, sleep)
        assertEquals(initial.known, reduced.known)
        assertTrue(healthAccessUpdate(reduced.known, supported, connected, sleep).offered.isEmpty())
    }

    @Test fun onlyNewUngrantedReadingsForAnEnabledGoalAreOfferedOnce() {
        val offer = healthAccessUpdate(connected, supported, connected, sleep)
        assertEquals(mapOf("temperature" to "Skin temperature"), offer.offered)
        assertTrue(healthAccessUpdate(offer.known, supported, connected, sleep).offered.isEmpty())
        assertTrue(healthAccessUpdate(connected, supported, connected + "temperature", sleep).offered.isEmpty())
        assertTrue(healthAccessUpdate(connected, supported, connected, emptySet()).offered.isEmpty())
        assertTrue(healthAccessUpdate(connected, supported, setOf("history"), sleep).offered.isEmpty())
        assertTrue(healthAccessUpdate(connected, supported, emptySet(), sleep).offered.isEmpty())
    }
}
