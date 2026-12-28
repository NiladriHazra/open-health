package dev.watchtracker.ui.screens

import dev.watchtracker.UiState
import dev.watchtracker.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BiologyReviewTest {
    private val date = LocalDate.of(2025, 8, 31)
    private val report = BioAgeReport(35, 35.1, emptyList(), null, 30, date)
    private fun marker(key: String, years: Double, group: AgeGroup = AgeGroup.SLEEP) =
        AgeMarker(key, group, key, 6.0, "6 h", 5.0, 10.0, "5", "10", 7.0, 9.0, years, true,
            emptyList(), "")

    @Test fun explicitZeroAndNoAnswerAreDifferent() {
        assertNull(AgeHabits().encode())
        listOf(AgeHabits(true, null), AgeHabits(false, 0), AgeHabits(null, 3)).forEach {
            assertEquals(it, AgeHabits.decode(it.encode()))
        }
        assertEquals(AgeHabits(), AgeHabits.decode("unexpected|-1"))
        assertEquals(AgeHabits(), AgeHabits.decode("bad"))
    }

    @Test fun emptyGroupsRetainTheirPlaceWithoutInventedValues() {
        assertEquals(AgeGroup.entries.toList(), report.completeGroups().map { it.group })
        assertTrue(report.completeGroups().all { it.markers.isEmpty() })
        assertTrue(report.groups.isEmpty())
        assertEquals(listOf("Sleep consistency"), AgeGroup.SLEEP.unavailable(listOf(marker("asleep", 0.0))))
    }

    @Test fun missingHistoryDoesNotRepeatTheCurrentEstimate() {
        val history = weeklyAgeReports(report, UiState(), emptyList())
        assertEquals(date.minusWeeks(1) to null, history.first())
        assertEquals(date to report, history.last())
    }

    private val profile = UserProfile(birthDate = date.minusYears(35))
    private val measured = report.copy(biological = 31.64, groups = listOf(
        AgeGroupResult(AgeGroup.SLEEP, listOf(marker("asleep", -3.36)))))

    @Test fun illustrationUsesTheSameDisplayedGapRegardlessOfPastTrend() {
        for (years in listOf(5, 10, 20)) {
            val example = requireNotNull(ageIllustration(measured, profile, years, date))
            assertEquals(-34, example.gapTenths)
            assertEquals(31.6 + years, example.estimate + years, .0001)
            assertEquals(example, ageIllustration(measured.copy(weekAgo = 44.0), profile, years, date))
            assertEquals(0, example.yearAt(-.5f))
            assertEquals(years, example.yearAt(1.4f))
            assertEquals(1, example.yearAt(1f / years))
            assertTrue(example.low <= example.estimate && example.high >= example.age + years)
        }
    }

    @Test fun overlappingLinesAndHigherEstimatesKeepAReadableScale() {
        val same = requireNotNull(ageIllustration(measured.copy(biological = 34.96), profile, 5, date))
        assertEquals(0, same.gapTenths)
        assertTrue(same.step > 0)
        val higher = requireNotNull(ageIllustration(measured.copy(biological = 50.0), profile, 20, date))
        assertTrue(higher.high >= 70)
        assertEquals(150, higher.gapTenths)
    }

    @Test fun missingOrInconsistentSourcesCannotProducePersonalAges() {
        assertNull(ageIllustration(null, profile, 5, date))
        assertNull(ageIllustration(report, profile, 5, date))
        assertNull(ageIllustration(measured, UserProfile(), 5, date))
        assertNull(ageIllustration(measured, profile.copy(birthDate = date.minusYears(34)), 5, date))
        assertNull(ageIllustration(measured, profile, 7, date))
        assertNull(ageIllustration(measured, profile, 10, date.minusDays(1)))
        assertNull(ageIllustration(measured.copy(biological = Double.NaN), profile, 5, date))
        assertNull(ageIllustration(measured.copy(biological = 51.0), profile, 5, date))
    }

    @Test fun changesMatchTheSameMarkerAndOnlyThePreviousWeek() {
        fun withMarkers(day: LocalDate, value: Double) = report.copy(asOf = day, groups = listOf(
            AgeGroupResult(AgeGroup.SLEEP, listOf(marker("asleep", value), marker("consistency", .1))),
            AgeGroupResult(AgeGroup.BLOOD, listOf(marker("blood", value, AgeGroup.BLOOD)))))
        val now = withMarkers(date, .2)
        val week = withMarkers(date.minusWeeks(1), .6)
        assertTrue(now.movements(week.copy(asOf = date.minusWeeks(2))).isEmpty())
        assertTrue(now.movements(null).isEmpty())
        val changes = now.movements(week)
        assertEquals(listOf("asleep", "consistency"), changes.map { it.current.key })
        assertEquals(-.4, changes.first().difference, 1e-8)
    }
}
