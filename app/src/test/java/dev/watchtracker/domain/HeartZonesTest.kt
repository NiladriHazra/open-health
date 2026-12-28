package dev.watchtracker.domain

import dev.watchtracker.domain.workout.CardioFitness
import dev.watchtracker.domain.workout.HrPoint
import dev.watchtracker.ui.screens.heartZoneBands
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class HeartZonesTest {
    private val date = LocalDate.of(2026, 12, 17)
    private val at = date.atTime(10, 0).toInstant(ZoneOffset.UTC)
    private val reserve = ZonePreferences(ZoneMethod.RESERVE, resting = 68)
    private val running = ZonePreferences(ZoneMethod.THRESHOLD, threshold = 160)
    private val manual = ZonePreferences(ZoneMethod.MANUAL, manual = listOf(95, 111, 131, 155, 170))

    @Test fun exactPercentBoundariesAreIncludedOnce() {
        val scale = HeartZones.maximum(200)
        assertEquals(listOf(100, 120, 140, 160, 180), scale.starts)
        scale.starts.forEachIndexed { i, start ->
            assertEquals(i, Scoring.hrZone(start, 200))
            assertEquals((i - 1).takeIf { i > 0 }, Scoring.hrZone(start - 1, 200))
        }
        assertNull(Scoring.hrZone(100, 0))
        assertEquals(4, scale.index(225))
    }

    @Test fun reserveUsesRestPlusFractionOfTheRemainingRange() {
        assertEquals(listOf(129, 142, 154, 166, 178), reserve.resolve(190)?.starts)
        assertNull(reserve.copy(resting = 0).resolve(190))
        assertNull(reserve.copy(resting = 190).resolve(190))
    }

    @Test fun thresholdsUseTheSelectedSportAndFiveZones() {
        assertEquals(listOf(95, 136, 144, 152, 160), running.resolve(190)?.starts)
        assertEquals(listOf(95, 130, 144, 151, 160), running.copy(cycling = true).resolve(190)?.starts)
        for (bpm in listOf(0, 50, 86, 191)) assertNull(running.copy(threshold = bpm).resolve(190))
    }

    @Test fun manualOnlyAcceptsFiveIncreasingStartsWithinTheMaximum() {
        assertEquals(manual.manual, manual.resolve(190)?.starts)
        val invalid = listOf(emptyList(), listOf(90, 105), listOf(105, 105, 120, 130, 150),
            listOf(99, 95, 119, 142, 160), listOf(0, 111, 131, 155, 170), listOf(95, 111, 131, 155, 191))
        for (bad in invalid) assertNull(manual.copy(manual = bad).resolve(190))
        val changed = UserSettings(maxHrOverride = 165, zonePreferences = manual)
        assertEquals(HeartZones.maximum(165), changed.heartZones)
    }

    @Test fun everyLabelMatchesTheClassifierAtAndBetweenTheBoundaries() {
        for (plan in listOf(ZonePreferences(), reserve, running, running.copy(cycling = true), manual)) {
            val scale = requireNotNull(plan.resolve(190))
            val bands = heartZoneBands(scale)
            for (bpm in 0..245) {
                val only = bands.indices.single { bpm >= bands[it].first && bpm <= (bands[it].last ?: 999) }
                assertEquals(only, (scale.index(bpm) ?: -1) + 1)
            }
        }
    }

    private fun day(plan: ZonePreferences): DayMetrics {
        val heart = listOf(90, 100, 131, 150, 169, 189).mapIndexed { i, bpm ->
            HrSample(at.plusSeconds(i * 60L), bpm)
        }
        val raw = RawHealthData(ZoneOffset.UTC, heart, listOf(TimedValue(at, 66.0)), emptyList(), emptyList(),
            listOf(Workout(at, at.plusSeconds(360), "walk", "Walk")), emptyList(), emptyList(), emptyMap())
        return Scoring.buildDays(raw, UserSettings(maxHrOverride = 190, zonePreferences = plan), date, 1).single()
    }

    @Test fun dailyAndWorkoutZoneTimeAgreeWithoutChangingUnderlyingReadingsOrStrain() {
        val original = day(ZonePreferences())
        for (plan in listOf(reserve, running, manual)) {
            val result = day(plan)
            val hr = result.hrSamples.map { HrPoint(it.time, it.bpm) }
            val seconds = CardioFitness.timeInZones(hr, requireNotNull(result.heartZones), at.plusSeconds(360))
            assertEquals(result.zoneMinutes, seconds.map { it / 60 })
            assertEquals(original.strain, result.strain)
            assertEquals(original.hrSamples, result.hrSamples)
            assertNotEquals(original.zoneMinutes, result.zoneMinutes)
            val weighted = result.zoneMinutes.mapIndexed { i, minutes -> minutes * (i + 1) }.sum() / 3.0
            assertEquals(weighted, CardioLoad.workoutLoad(result, result.workouts.single(), 190), .001)
        }
    }

    @Test fun restingSuggestionSkipsEstimatesAndReadingsOutsideTheLastMonth() {
        val d = day(reserve)
        val base = listOf(d.copy(date = date.minusDays(30)), d.copy(date = date.plusDays(1)),
            d.copy(restingHrEstimated = true), d.copy(restingHr = null))
        assertNull(recentRestingRate(base, date))
        assertEquals(68, recentRestingRate(base + d + d.copy(date = date.minusDays(29), restingHr = 70), date))
    }
}
