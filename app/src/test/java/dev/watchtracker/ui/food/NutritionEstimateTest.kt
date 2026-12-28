package dev.watchtracker.ui.food

import dev.watchtracker.domain.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NutritionEstimateTest {
    @Test fun adultEquationsUseMetricValuesAndRoundOnlyAtTheEnd() {
        fun estimates(sex: Sex) = EnergyActivity.entries.map {
            adultEnergyEstimate(36, 175.0, 76.0, sex, it, true)
        }
        assertEquals(listOf(2572, 2780, 2965, 3276), estimates(Sex.MALE))
        assertEquals(listOf(2224, 2401, 2540, 2801), estimates(Sex.FEMALE))
    }

    @Test fun neverInferConsentOrMissingMeasurements() {
        val active = EnergyActivity.ACTIVE
        assertNull(adultEnergyEstimate(36, 175.0, 76.0, Sex.FEMALE, active, false))
        assertNull(adultEnergyEstimate(36, 175.0, 76.0, Sex.FEMALE, null, true))
        for (age in listOf(null, -1, 18, 121)) {
            assertNull(adultEnergyEstimate(age, 175.0, 76.0, Sex.MALE, active, true))
        }
        for (sex in listOf(null, Sex.UNSPECIFIED, Sex.OTHER)) {
            assertNull(adultEnergyEstimate(36, 175.0, 76.0, sex, active, true))
        }
        for (value in listOf(null, 0.0, Double.NaN, Double.POSITIVE_INFINITY, 500.0)) {
            assertNull(adultEnergyEstimate(36, value, 76.0, Sex.MALE, active, true))
            assertNull(adultEnergyEstimate(36, 175.0, value, Sex.FEMALE, active, true))
        }
    }
}
