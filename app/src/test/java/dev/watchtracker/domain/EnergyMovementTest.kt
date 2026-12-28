package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class EnergyMovementTest {
    private fun day(date: Int, points: Int, source: EnergySource = EnergySource.ESTIMATE) =
        EnergyScore(LocalDate.of(2026, 12, date), points, emptyList(), source)

    @Test fun comparesConsecutiveReadingsOnlyWithinOneSource() {
        val scores = listOf(day(2, 70), day(1, 60), day(4, 40), day(5, 35),
            day(6, 80, EnergySource.SAMSUNG), day(7, 80, EnergySource.SAMSUNG))
        assertEquals(EnergyMovement(10, 5, 3), energyMovement(scores))
    }

    @Test fun separatesNoChangeFromMissingHistory() {
        assertEquals(EnergyMovement(0, 0, 0), energyMovement(listOf(day(1, 60))))
        assertEquals(EnergyMovement(0, 0, 1), energyMovement(listOf(day(1, 60), day(2, 60))))
    }
}
