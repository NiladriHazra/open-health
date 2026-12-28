package dev.watchtracker.ui.screens

import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.Workout
import dev.watchtracker.ui.components.MetricSpecs
import dev.watchtracker.ui.components.axisLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class PrimarySleepTest {
    private val start = Instant.parse("2026-12-17T23:00:00Z")
    private val end = start.plusSeconds(3600)
    private val night = SleepSummary(start, end, Duration.ofHours(2), Duration.ofMinutes(110),
        Duration.ofHours(8), emptyMap(), emptyList(), .91, 23)

    @Test fun splitNightUsesTheSelectedSessionsStagesWhileKeepingTheNightScore() {
        val result = night.copy(stages = listOf(
            StageSpan(start.plusSeconds(600), end.plusSeconds(120), SleepStage.LIGHT),
            StageSpan(start.minusSeconds(60), start.plusSeconds(600), SleepStage.AWAKE),
        )).primarySession()
        assertEquals(Duration.ofHours(1), result.inBed)
        assertEquals(Duration.ofMinutes(50), result.asleep)
        assertEquals(Duration.ofMinutes(10), result.stageTotals[SleepStage.AWAKE])
        assertEquals(23, result.performance)
        assertEquals(Duration.ofMinutes(10), latency(result))
    }

    @Test fun unstagedNightDoesNotInventSleepStages() {
        val result = night.primarySession()
        assertEquals(mapOf(SleepStage.SLEEPING to Duration.ofHours(1)), result.stageTotals)
        assertEquals(null, latency(result))
        val rows = sleepComparisons(result, emptyList(), null, ZoneOffset.UTC)
        assertEquals(listOf(SleepFactor.ASLEEP), rows.map { it.factor })
        assertTrue(sleepScoreNote(night, result).contains("Across all sessions, you slept 1h 50m"))
    }

    @Test fun partialStageCoverageCannotImplyEfficiencyOrAnAbsentStage() {
        val partial = night.copy(stages = listOf(StageSpan(start, start.plusSeconds(600), SleepStage.DEEP))).primarySession()
        val rows = sleepComparisons(partial, listOf(night), null, ZoneOffset.UTC)
        assertEquals(listOf(SleepFactor.ASLEEP, SleepFactor.DEEP), rows.map { it.factor })
        assertEquals(10.0, rows.last().value, 0.0)
        assertTrue(rows.all { it.history.isEmpty() })
    }

    @Test fun heartRateDipUsesTheExistingSampleMinimumAndBothSidesOfMidnight() {
        val awake = List(20) { HrSample(start.minusSeconds(60L * (it + 1)), 80) }
        val asleep = List(20) { HrSample(start.plusSeconds(60L * it), 60) }
        val zone = ZoneOffset.ofHours(1)
        val raw = RawHealthData(zone, awake + asleep, emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), emptyList(), emptyMap())
        val primary = night.copy(stages = listOf(StageSpan(start, end, SleepStage.REM))).primarySession()
        fun readings(data: RawHealthData) = sleepComparisons(primary, emptyList(), data, zone)
            .associate { it.factor to it.value }
        assertEquals(25.0, readings(raw).getValue(SleepFactor.DIP), 0.0)
        assertEquals(100.0, readings(raw).getValue(SleepFactor.EFFICIENCY), 0.0)
        assertTrue(SleepFactor.DIP !in readings(raw.copy(heartRate = awake.drop(1) + asleep)))
    }

    @Test fun dipHistoryKeepsRisesAndLeavesSparseOrExerciseOnlyNightsBlank() {
        val zone = ZoneOffset.UTC
        val primary = night.primarySession()
        val next = primary.copy(start = start.plusSeconds(86_400), end = end.plusSeconds(86_400))
        val pulse = List(20) { HrSample(start.minusSeconds((it + 1) * 60L), 80) } +
            List(20) { HrSample(start.plusSeconds(it * 60L), 88) } +
            List(24) { HrSample(next.start.plusSeconds(it * 60L), 55) }
        val raw = RawHealthData(zone, pulse.reversed(), emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), emptyList(), emptyMap())
        val dips = sleepDips(listOf(next, primary), raw, zone)
        assertEquals(setOf(start), dips.keys)
        assertEquals(-10.0, dips.getValue(start), 0.0)
        val exercise = Workout(start.minusSeconds(1800), start.minusSeconds(1500), "Walking", null)
        assertTrue(sleepDips(listOf(primary), raw.copy(workouts = listOf(exercise)), zone).isEmpty())
        assertTrue(sleepDips(listOf(primary), null, zone).isEmpty())
    }

    @Test fun sleepAxisAndTypicalRangeKeepWholeMinutesInDisplayUnits() {
        val specs = nightTrends(ZoneOffset.UTC, emptyMap()).associate { it.spec.label to it.spec }
        assertEquals("6h 30m", specs.getValue("Time asleep").axisLabel(390.0))
        assertEquals("1h 10m", specs.getValue("REM sleep").axisLabel(70.0, grouped = false))
        assertEquals("−1h 4m", specs.getValue("Sleep balance").axisLabel(-64.0))
        assertEquals("11:59 PM", specs.getValue("Sleep start").axisLabel(-1.0))
        assertEquals("12:00 AM", specs.getValue("Sleep start").axisLabel(0.0))
        assertEquals("7:30 AM", specs.getValue("Wake time").axisLabel(450.0))
        assertEquals("6m", specs.getValue("Time to fall asleep").axisLabel(6.0))
        assertEquals("1,500", MetricSpecs.steps.axisLabel(1500.0))
    }

    @Test fun comparisonsSkipUnstagedNightsAndOnlyIncludeEarlierSessions() {
        val primary = night.copy(stages = listOf(StageSpan(start, end, SleepStage.REM))).primarySession()
        val prior = (1L..32L).map { ago ->
            val a = start.minus(Duration.ofDays(ago))
            val b = end.minus(Duration.ofDays(ago))
            night.copy(start = a, end = b, stages = if (ago == 1L) emptyList() else listOf(StageSpan(a, b, SleepStage.REM)))
        }
        val rows = sleepComparisons(primary, prior + night, null, ZoneOffset.UTC).associateBy { it.factor }
        assertEquals(30, rows.getValue(SleepFactor.ASLEEP).history.size)
        assertEquals(List(29) { 60.0 }, rows.getValue(SleepFactor.REM).history)
    }

    @Test fun overnightSeriesExcludesNextSessionAndInvalidSamplesAndOrdersByTime() {
        val points = sleepReadings(listOf(TimedValue(end, 4.0), TimedValue(end.minusSeconds(60), 3.0),
            TimedValue(start, 1.0), TimedValue(start.plusSeconds(10), Double.NaN),
            TimedValue(start.minusSeconds(1), 7.0)), night)
        assertEquals(listOf(start to 1.0, end.minusSeconds(60) to 3.0), points)
    }

    @Test fun scrubbingUsesActualTimeWithSparseReadings() {
        val points = listOf(start to 60.0, start.plusSeconds(60) to 63.0, end to 57.0)
        assertEquals(-1, nearestNightSample(emptyList(), .8f))
        assertEquals(0, nearestNightSample(points.take(1), .8f))
        assertEquals(1, nearestNightSample(points, .1f))
        assertEquals(2, nearestNightSample(points, .6f))
        assertEquals(2, nearestNightSample(points, 2f))
    }
}
