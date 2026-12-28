package dev.watchtracker.domain.workout

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class FitnessHistoryTest {
    private val zone = ZoneId.of("UTC")
    private val start = Instant.parse("2026-06-01T08:00:00Z")
    private val squat = LoggedSet("back_squat", 0, 50.0, 8, null, false, true)
    private val first = StrengthSession(1L, "Workout", start, start.plusSeconds(1800), null,
        listOf(squat, squat.copy(setIndex = 1), squat.copy(setIndex = 2, done = false),
            squat.copy(setIndex = 3, type = SetType.WARM_UP), squat.copy(exerciseId = "plank", weightKg = 0.0, reps = 30)))

    @Test fun strengthMetricsCountWorkWithoutDoubleCountingSessionFrequency() {
        val sessions = listOf(first)
        assertEquals(800.0, strengthGroups(sessions, StrengthMeasure.VOLUME).getValue(MuscleGroup.LEGS), 0.0)
        assertEquals(1.0, strengthGroups(sessions, StrengthMeasure.FREQUENCY).getValue(MuscleGroup.LEGS), 0.0)
        assertEquals(StrengthMath.setsByGroup(sessions), strengthGroups(sessions, StrengthMeasure.LOAD))
    }

    @Test fun progressionAggregatesDaysAndUsesTheCorrectUnits() {
        val second = first.copy(id = 2, start = start.plusSeconds(3600))
        val third = first.copy(id = 3, start = start.plusSeconds(86400))
        val all = listOf(third, first, second)
        assertEquals(listOf(1600.0, 2400.0), strengthSeries(all, null, zone).map { it.second })
        assertEquals(listOf(60.0, 90.0), strengthSeries(all, "plank", zone).map { it.second })
        assertSame(second, previousWorkout(all, "back_squat", third.start))
        assertNull(previousWorkout(all, "back_squat", start))
    }

    @Test fun oxygenRangeUsesRecordedDaysAndTheActualPositionOfTheLatestReading() {
        val readings = dailyReadings(listOf(start.plusSeconds(86400) to 48.0, start to 40.0,
            start.plusSeconds(3 * 86400L) to 42.0, start.plusSeconds(2 * 86400L) to -1.0), zone)
        val range = OxygenDistribution(readings)
        assertEquals(40.0, range.low.second, 0.0)
        assertEquals(48.0, range.high.second, 0.0)
        assertEquals(130.0 / 3, range.average, .0001)
        assertEquals(.25f, range.position(range.latest.second)!!, .0001f)
        assertEquals(listOf(0f, 1f, .25f), readings.map { range.position(it.second) })
    }

    @Test fun repeatedAndSingleReadingsHaveNoSpread() {
        val readings = dailyReadings(listOf(start to 42.0, start.plusSeconds(86400) to 42.0), zone)
        assertNull(OxygenDistribution(readings).position(42.0))
        assertNull(OxygenDistribution(readings.take(1)).position(42.0))
    }

    @Test fun aSingleReadingIsRetainedAndDuplicateDatesUseTheirLastValue() {
        val values = listOf(start.plusSeconds(20) to 38.1, start to 41.2, start.plusSeconds(60) to Double.NaN)
        assertEquals(listOf(start.atZone(zone).toLocalDate() to 38.1), dailyReadings(values, zone))
    }

    @Test fun filteredActivitiesUseExistingZoneDurationsAndSkipMissingSamples() {
        val walk = CardioSession("one", CardioSource.HEALTH_CONNECT, CardioType.WALK, "Walk", start,
            start.plusSeconds(120), null, null, emptyList(), listOf(HrPoint(start, 120), HrPoint(start.plusSeconds(60), 122)))
        val history = zoneHistory(listOf(walk, walk.copy(id = "two", type = CardioType.RUN), walk.copy(id = "three", heartRate = emptyList())), 190, zone)
        assertEquals(2, history.size)
        assertArrayEquals(CardioFitness.timeInZones(walk.heartRate, 190, walk.end),
            history.filter { it.type == CardioType.WALK }.zoneTotals(), 0.0)
    }
}
