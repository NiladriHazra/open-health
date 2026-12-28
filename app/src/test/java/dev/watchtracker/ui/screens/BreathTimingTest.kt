package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class BreathTimingTest {
    @Test fun boxHoldsAfterBothHalfCycles() {
        val mode = BreathingMode.BOX
        assertEquals(16, mode.cycleSeconds)
        assertEquals(
            listOf(BreathPhase.IN, BreathPhase.FULL, BreathPhase.OUT, BreathPhase.EMPTY, BreathPhase.IN),
            listOf(0, 4, 8, 12, 16).map { mode.phaseAt(it) },
        )
    }

    @Test fun continuousPacesHaveNoHoldAndAllPacesEndOnABoundary() {
        for (mode in BreathingMode.entries) {
            assertEquals(0, mode.durationSeconds % mode.cycleSeconds)
            if (mode != BreathingMode.BOX) {
                assertEquals(BreathPhase.OUT, mode.phaseAt(mode.inhaleSeconds))
                assertEquals(BreathPhase.OUT, mode.phaseAt(mode.cycleSeconds - 1))
                assertEquals(BreathPhase.IN, mode.phaseAt(mode.cycleSeconds))
            }
        }
    }
}
