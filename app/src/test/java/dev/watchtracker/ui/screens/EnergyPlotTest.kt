package dev.watchtracker.ui.screens

import dev.watchtracker.domain.*
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.*
import org.junit.Test

class EnergyPlotTest {
    private val date = LocalDate.of(2026, 3, 8)
    private val zone = ZoneId.of("America/New_York")

    @Test fun timelineUsesOnlyRecordedSamplesAndBreaksAtGaps() {
        val start = date.atStartOfDay(zone).toInstant()
        val axis = energyAxis(date, zone, start, 6)
        val first = HrSample(start.plusSeconds(300), 64)
        val next = HrSample(start.plusSeconds(900), 68)
        val last = HrSample(start.plusSeconds(1560), 70)
        val segments = axis.pulseSegments(listOf(last, HrSample(axis.end, 99), HrSample(start, 0),
            first, HrSample(start.minusSeconds(1), 72), next))
        assertEquals(listOf(listOf(first, next), listOf(last)), segments)
        val ordered = segments.flatten()
        assertEquals(-1, axis.closestPulse(emptyList(), .5f))
        assertEquals(0, axis.closestPulse(ordered, 0f))
        assertEquals(1, axis.closestPulse(ordered, axis.position(next.time.plusSeconds(60))))
        assertEquals(2, axis.closestPulse(ordered, 1f))
    }

    @Test fun eventsKeepDistinctSleepAndOnlyRecordedWorkoutDetails() {
        fun at(hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()
        val night = SleepSession(at(0), at(7), listOf(
            StageSpan(at(0), at(4), SleepStage.LIGHT), StageSpan(at(4), at(5), SleepStage.AWAKE),
            StageSpan(at(5), at(7), SleepStage.REM)))
        val nap = SleepSession(at(13), at(13).plusSeconds(1200), emptyList(), ManualSleepKind.NAP)
        val run = Workout(at(10), at(11), "Running", null, distanceM = 5250.0, totalKcal = 347.0)
        val walk = Workout(at(17), at(18), "Walking", "Evening walk", distanceM = Double.NaN)
        val raw = RawHealthData(zone, emptyList(), emptyList(), emptyList(), listOf(night, night.copy(), nap),
            listOf(run, walk), emptyList(), emptyList(), emptyMap())
        val day = Scoring.buildDays(raw, UserSettings(), date, 1).single()
        val events = energyEvents(day, raw.sleep, zone)
        assertEquals(listOf("Evening walk", "Nap", "Running", "Primary sleep"), events.map { it.label })
        assertNull(events.first().kcal)
        assertNull(events.first().distance)
        assertEquals(Duration.ofMinutes(20), events[1].duration)
        assertEquals(347.0, events[2].kcal!!, 0.0)
        assertEquals(5250.0, events[2].distance!!, 0.0)
        // Spring-forward removes an hour of elapsed time and one recorded hour was awake.
        assertEquals(Duration.ofHours(5), events.last().duration)
        assertEquals(Duration.ofHours(5), energyEvents(day, emptyList(), zone).last().duration)
    }

    @Test fun weekNeverJoinsMissingDaysOrDifferentSources() {
        fun score(back: Long, source: EnergySource = EnergySource.ESTIMATE) =
            EnergyScore(date.minusDays(back), 75, emptyList(), source)
        val week = energyWeek(date, listOf(score(0), score(1), score(2, EnergySource.SAMSUNG), score(4), score(8)))
        assertEquals(7, week.size)
        assertEquals(date.minusDays(6), week.first().date)
        assertEquals(date, week.last().date)
        assertNull(week[3].score)
        assertEquals(listOf(false, false, false, false, false, false, true), week.map { it.joinsPrevious })
        assertTrue(energyWeek(date, emptyList()).all { it.score == null })
    }

    @Test fun overnightWindowUsesElapsedTimeAndLocalClockTicks() {
        val night = date.minusDays(1).atTime(23, 30).atZone(zone).toInstant()
        val axis = energyAxis(date, zone, night, 6)
        assertEquals(night, axis.start)
        assertEquals(23 * 60L + 30, Duration.between(axis.start, axis.end).toMinutes())
        assertEquals(listOf(23, 6, 12, 18, 0), axis.ticks.map { it.atZone(zone).hour })
        assertEquals(5.5f / 23.5f, axis.position(axis.ticks[1]), .0001f)
        assertEquals(0f, axis.position(night.minusSeconds(60)), 0f)
        assertEquals(1f, axis.position(axis.end.plusSeconds(60)), 0f)
    }

    @Test fun autumnClockChangeAndCompactTicksKeepFullDay() {
        val day = LocalDate.of(2026, 11, 1)
        val axis = energyAxis(day, zone, day.atTime(10, 30).atZone(zone).toInstant(), 24)
        assertEquals(25L, Duration.between(axis.start, axis.end).toHours())
        assertEquals(listOf(axis.start, axis.end), axis.ticks)
    }

    @Test fun checkInsAndPulseUseTheDeviceClockAndIdentifyOvernightReadings() {
        val night = date.minusDays(1).atTime(23, 15).atZone(zone).toInstant()
        val midday = date.atTime(12, 0).atZone(zone).toInstant()
        val boundary = date.plusDays(1).atStartOfDay(zone).toInstant()
        val previous = date.minusDays(1).format(DateTimeFormatter.ofPattern("EEE"))
        val clock = EnergyClock(date, zone, use24 = false)
        assertEquals("11:15pm", clock.time(night))
        assertEquals("$previous 11:15pm", clock.reading(night))
        assertEquals("$previous 11:15pm", clock.reading(night, tick = true))
        assertEquals("12:00pm", clock.reading(midday))
        assertEquals("12pm", clock.reading(midday, tick = true))
        assertEquals("12am", clock.reading(boundary, tick = true))

        val military = EnergyClock(date, zone, use24 = true)
        assertEquals("$previous 23:15", military.reading(night))
        assertEquals("12:00", military.reading(midday, tick = true))
        assertEquals("00:00", military.reading(boundary, tick = true))
        assertEquals(military.time(night), military.time(night.atZone(zone).toLocalTime()))
    }
}
