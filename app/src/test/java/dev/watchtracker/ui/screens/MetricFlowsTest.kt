package dev.watchtracker.ui.screens

import dev.watchtracker.ui.food.netDays
import dev.watchtracker.ui.food.netForPeriod
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MetricFlowsTest {
    private val end = LocalDate.of(2024,3,1)

    @Test fun netEnergyRequiresAnActualTotalOnTheSameDate() {
        val data = netDays(end, mapOf(end to 1900.0, end.minusDays(1) to 2200.0, end.minusDays(2) to 1300.0,
            end.minusDays(90) to 2000.0, end.plusDays(1) to 1700.0)) {
            if (it == end.minusDays(1)) null else 2000.0
        }
        assertEquals(2,data.size)
        assertEquals(-400.0, netForPeriod(data,end,3,false)!!,.01)
        assertEquals(-800.0, netForPeriod(data,end,3,true)!!,.01)
        assertNull(netForPeriod(data,end.minusDays(1),1,false))
    }

    @Test fun incompleteOrInvalidEnergyIsNeverFilledWithZero() {
        assertTrue(netDays(end,mapOf(end to Double.NaN)) { 2100.0 }.isEmpty())
        assertTrue(netDays(end,mapOf(end to 900.0)) { 0.0 }.isEmpty())
        assertTrue(netDays(end,mapOf(end to 900.0)) { Double.POSITIVE_INFINITY }.isEmpty())
    }

    @Test fun comparesCompleteWeeksOnly() {
        val readings = (0L..13L).associate { end.minusDays(it) to if (it < 7) 6.0 else 8.0 }
        assertEquals(-25.0,strainChange(readings,end,7)!!,.01)
        assertNull(strainChange(readings-end.minusDays(8),end,7))
        assertNull(strainChange(readings.mapValues { 0.0 },end,7))
    }
}
