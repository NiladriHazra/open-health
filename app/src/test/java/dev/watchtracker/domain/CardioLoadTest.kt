package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

class CardioLoadTest {
    private val start = LocalDate.of(2026, 9, 1)

    /** A day with [zones] minutes in zones 1..5 and enough heart rate to count; [hr] overrides the samples. */
    private fun day(date: LocalDate, zones: List<Double> = listOf(30.0, 20.0, 10.0, 0.0, 0.0), hr: List<HrSample>? = null, workouts: List<WorkoutSummary> = emptyList()) = DayMetrics(
        date = date, recovery = null, recoveryDetail = null, strain = null, zoneMinutes = zones,
        sleep = null, restingHr = null, restingHrEstimated = false, hrv = null, respiratoryRate = null, spo2 = null,
        steps = null, activeKcal = null, avgHr = null, peakHr = null,
        hrSamples = hr ?: List(40) { HrSample(date.atTime(8, 0).toInstant(ZoneOffset.UTC).plusSeconds(it * 60L), 70) },
        workouts = workouts,
    )

    @Test
    fun dayLoadWeightsZones() {
        // 30x1 + 20x2 + 10x3 = 100, over 3.
        assertEquals(100.0 / 3, CardioLoad.dayLoad(day(start))!!, 1e-9)
        assertNull(CardioLoad.dayLoad(day(start, hr = emptyList())))
    }

    @Test
    fun seriesStartsAfterAWeekAndCarriesRatio() {
        val days = (0 until 30).map { day(start.plusDays(it.toLong())) }
        val s = CardioLoad.series(days)
        assertEquals(24, s.size)
        assertEquals(start.plusDays(6), s.first().date)
        s.forEach { p ->
            assertEquals(CardioLoad.statusOf(p.ratio), p.status)
            assertEquals((p.chronic * 0.8).roundToInt(), p.low)
            assertEquals(100.0 / 3, p.day, 1e-9)
        }
        // Steady training: acute catches up with itself faster than chronic, so it reads above usual.
        assertTrue(s.last().ratio > 1.0)
    }

    @Test
    fun aBigJumpReadsAsOverreaching() {
        val easy = (0 until 28).map { day(start.plusDays(it.toLong()), zones = listOf(20.0, 5.0, 0.0, 0.0, 0.0)) }
        val hard = (28 until 32).map { day(start.plusDays(it.toLong()), zones = listOf(20.0, 30.0, 40.0, 30.0, 10.0)) }
        val last = CardioLoad.series(easy + hard).last()
        assertEquals(LoadStatus.OVERREACHING, last.status)
        assertTrue(last.load > last.high)
    }

    @Test
    fun daysTrackedCountsOnlyRealDaysAndCaps() {
        val days = (0 until 3).map { day(start.plusDays(it.toLong())) } + day(start.plusDays(3), hr = emptyList())
        assertEquals(3, CardioLoad.daysTracked(days))
        assertEquals(7, CardioLoad.daysTracked((0 until 12).map { day(start.plusDays(it.toLong())) }))
    }

    @Test
    fun statusBoundsMatchStatusOf() {
        LoadStatus.entries.forEach { s ->
            val (from, until) = CardioLoad.bounds(s)
            val probe = when {
                from == null -> until!! - 0.05
                until == null -> from + 0.05
                else -> (from + until) / 2
            }
            assertEquals(s, CardioLoad.statusOf(probe))
        }
    }

    @Test
    fun weekChangeComparesWithSevenDaysBefore() {
        val s = CardioLoad.series((0 until 20).map { day(start.plusDays(it.toLong())) })
        val last = s.last()
        val before = s.first { it.date == last.date.minusDays(7) }
        assertEquals(last.load - before.load, CardioLoad.weekChange(s))
        assertNull(CardioLoad.weekChange(s, s.first()))
    }

    @Test
    fun workoutLoadCountsOnlySamplesInsideTheWorkout() {
        val date = start
        val t0: Instant = date.atTime(7, 0).toInstant(ZoneOffset.UTC)
        // 30 calm minutes, then 30 minutes at 150 bpm (zone 3 of 200 max, x3), then calm again.
        val hr = (0 until 90).map { m -> HrSample(t0.plusSeconds(m * 60L), if (m in 30 until 60) 150 else 70) }
        val run = WorkoutSummary(t0.plus(Duration.ofMinutes(30)), t0.plus(Duration.ofMinutes(60)), "RUNNING", "Run", 150, 155, 8.0)
        val d = day(date, zones = listOf(0.0, 0.0, 30.0, 0.0, 0.0), hr = hr, workouts = listOf(run))
        assertEquals(30.0, CardioLoad.workoutLoad(d, run, 200), 1e-9)
    }

    @Test
    fun contributionsSplitWorkoutsFromTheRestAndShareTheWeek() {
        val t0: Instant = start.plusDays(6).atTime(7, 0).toInstant(ZoneOffset.UTC)
        val hr = (0 until 90).map { m -> HrSample(t0.plusSeconds(m * 60L), if (m in 30 until 60) 150 else 110) }
        val run = WorkoutSummary(t0.plus(Duration.ofMinutes(30)), t0.plus(Duration.ofMinutes(60)), "RUNNING", "Run", 150, 155, 8.0)
        // 110 bpm is zone 1 (55% of 200): 60 minutes x1; the run is 30 minutes in zone 3.
        val runDay = day(start.plusDays(6), zones = listOf(60.0, 0.0, 30.0, 0.0, 0.0), hr = hr, workouts = listOf(run))
        val quiet = (0 until 6).map { day(start.plusDays(it.toLong()), zones = listOf(15.0, 0.0, 0.0, 0.0, 0.0)) }
        val old = day(start.minusDays(3), zones = listOf(0.0, 0.0, 0.0, 0.0, 90.0))

        val c = CardioLoad.contributions(quiet + runDay + old, start.plusDays(6), maxHr = 200)
        assertEquals(7, c.size)
        val top = c.first()
        assertEquals(start.plusDays(6), top.date)
        assertEquals(50.0, top.load, 1e-9)
        assertEquals(30.0, top.workouts.single().load, 1e-9)
        assertEquals(20.0, top.rest, 1e-9)
        assertEquals(1.0, c.sumOf { it.share }, 1e-9)
        assertEquals(50.0 / (50.0 + 6 * 5.0), top.share, 1e-9)

        // Without max heart rate the day stays whole.
        val whole = CardioLoad.contributions(quiet + runDay, start.plusDays(6), maxHr = null).first()
        assertTrue(whole.workouts.isEmpty())
        assertEquals(50.0, whole.rest, 1e-9)
    }

    @Test
    fun contributionsAreEmptyWithoutLoad() {
        val none = (0 until 7).map { day(start.plusDays(it.toLong()), zones = List(5) { 0.0 }) }
        assertTrue(CardioLoad.contributions(none, start.plusDays(6), 190).isEmpty())
    }
}
