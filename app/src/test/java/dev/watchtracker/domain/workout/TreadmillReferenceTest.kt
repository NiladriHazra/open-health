package dev.watchtracker.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TreadmillReferenceTest {
    @Test fun bothStudyGroupSelectionsAreRequired() {
        assertNull(treadmillReference(null, null))
        assertNull(treadmillReference(null, ReferenceSex.MEN))
        assertNull(treadmillReference(TreadmillAgeBand.THIRTIES, null))
    }

    @Test fun publishedDecadesCoverOnlyAgesTwentyThroughEightyNine() {
        assertEquals((20..89).toList(), TreadmillAgeBand.entries.flatMap { it.years })
        assertEquals(listOf("20–29", "30–39", "40–49", "50–59", "60–69", "70–79", "80–89"),
            TreadmillAgeBand.entries.map { it.label })
    }

    @Test fun percentileRowsMatchTheTreadmillSectionOfFriend2022TableThree() {
        // Check in the paper's orientation: men then women, youngest to oldest in each group.
        val columns = listOf(ReferenceSex.MEN, ReferenceSex.WOMEN).flatMap { sex ->
            TreadmillAgeBand.entries.map { age -> requireNotNull(treadmillReference(age, sex)) }
        }
        assertEquals(listOf(54.5, 50.0, 45.2, 38.3, 32.0, 25.9, 21.4, 44.8, 37.0, 33.0, 28.4, 24.3, 20.8, 18.4),
            columns.map { it.p80 })
        assertEquals(listOf(49.0, 43.4, 37.9, 31.8, 26.5, 22.2, 18.4, 39.0, 31.0, 27.7, 24.6, 20.9, 18.3, 16.0),
            columns.map { it.p60 })
        assertEquals(listOf(43.6, 37.0, 32.4, 26.9, 22.8, 19.1, 16.6, 34.0, 26.4, 23.9, 21.5, 18.3, 16.2, 14.7),
            columns.map { it.p40 })
        assertEquals(listOf(35.2, 29.8, 26.7, 22.2, 18.5, 15.9, 14.8, 27.2, 21.9, 19.7, 18.5, 15.4, 14.0, 12.6),
            columns.map { it.p20 })
    }
}
