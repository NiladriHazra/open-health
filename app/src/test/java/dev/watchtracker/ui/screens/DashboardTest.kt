package dev.watchtracker.ui.screens

import dev.watchtracker.domain.CaloriesDisplay
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.TemperatureSource
import dev.watchtracker.ui.components.MetricSpecs
import dev.watchtracker.ui.components.historyBounds
import dev.watchtracker.ui.components.historyDaysNeeded
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardTest {
    private val date = LocalDate.of(2026, 12, 12)
    private val day = DayMetrics(
        date, 73, null, 10.5, emptyList(), null, 52, false, 73.5, 14.6, 98.0,
        12487L, 301.0, 77, 141, emptyList(), emptyList(), skinTempDeltaC = -1.2,
    )

    @Test fun dailyEnergyUsesOneSeriesAndNeverSubstitutesAnotherMeasure() {
        val both = day.copy(totalKcal = 1950.0)
        val active = MetricSpecs.dailyEnergy(CaloriesDisplay.ACTIVE, preferTotal = true)
        val total = strainReadings(CaloriesDisplay.TOTAL).single { it.unit == "kcal" }
        assertEquals("Active energy", active.label)
        assertEquals("Total energy", total.label)
        assertEquals(301.0, active.pick(both)!!, .001)
        assertEquals(1950.0, total.pick(both)!!, .001)
        assertEquals(active, MetricSpecs.dailyEnergy(CaloriesDisplay.AUTOMATIC))
        assertEquals(total, MetricSpecs.dailyEnergy(CaloriesDisplay.AUTOMATIC, preferTotal = true))
        assertNull(total.pick(day))
        assertNull(total.pick(day.copy(totalKcal = Double.NaN)))
        assertNull(total.pick(day.copy(totalKcal = 0.0)))
        assertNull(active.pick(both.copy(activeKcal = null)))
        assertEquals(0.0, active.pick(both.copy(activeKcal = 0.0))!!, .001)
    }

    @Test fun dailyEnergyPinSurvivesDisplayChanges() {
        val available = listOf("Steps", "Total energy", "Recovery")
        val pins = BiomarkerPins.restore("Recovery|Active energy|Steps", available)
        assertEquals(listOf("Recovery", "Total energy", "Steps"), pins.labels)
    }

    @Test fun noReadingsLeavesOnlyAutomaticAvailable() {
        val readings = CalculationReadings(null)
        assertEquals(setOf(CaloriesDisplay.AUTOMATIC), readings.calories)
        assertEquals(setOf(TemperatureSource.AUTOMATIC), readings.temperature)
    }

    @Test fun categoryMetricsUseTheirOwnValuesAndUnits() {
        val rows = categoryReadings.values.flatten()
        assertEquals(15, rows.size)
        assertEquals(rows.size, rows.map { it.label }.distinct().size)
        fun reading(label: String) = rows.single { it.label == label }
        fun value(label: String): String {
            val spec = reading(label)
            return spec.format(requireNotNull(spec.pick(day))) + spec.unit
        }
        assertEquals("12,487", value("Steps"))
        assertEquals("74ms", value("Heart rate variability (HRV)"))
        assertEquals("52bpm", value("Resting heart rate"))
        assertEquals("14.6/min", value("Respiratory rate"))
        assertEquals("-1.2°C", value("Skin temperature change"))
        assertEquals("50%", value("Strain score"))
        assertNull(reading("Steps").pick(day.copy(steps = null)))
        assertNull(reading("Time asleep").pick(day))
        assertNull(reading("Exercise duration").pick(day))
    }

    @Test fun noHistoryAndRealZeroAreDistinct() {
        assertEquals("First reading", dashboardComparison(20.0, emptyList(), "Pending"))
        assertEquals("Pending", dashboardComparison(null, listOf(5.0), "Pending"))
        assertEquals("Above your avg", dashboardComparison(20.0, listOf(0.0), "Pending"))
        assertEquals("+25% vs avg", dashboardComparison(25.0, listOf(20.0), "Pending"))
    }

    @Test fun historicalPagingIncludesTimeBetweenViewedDayAndToday() {
        assertEquals(30, historyDaysNeeded(date.minusDays(29), date))
        assertEquals(65, historyDaysNeeded(date.minusDays(35).minusDays(29), date))
        assertEquals(365, historyDaysNeeded(date.minusDays(729), date))
        assertEquals(1, historyDaysNeeded(date.plusDays(1), date))
    }

    @Test fun negativeAndConstantTemperatureChangesHaveValidScale() {
        for ((min, max) in listOf(-3.5 to -2.8, -1.2 to -1.2, -.6 to .7, 0.0 to 0.0)) {
            val (low, high) = historyBounds(min, max)
            assertTrue(low <= min && high >= max && low < high)
        }
    }
}
