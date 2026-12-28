package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class HealthAlertsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 10, 7) // a Wednesday
    private val now: Instant = today.atTime(15, 0).toInstant(zone)

    private fun day(
        date: LocalDate,
        rhr: Int? = 58,
        hrv: Double? = 60.0,
        resp: Double? = 14.0,
        hr: List<HrSample> = emptyList(),
        steps: Long? = 4000,
        workouts: List<WorkoutSummary> = emptyList(),
    ) = DayMetrics(
        date = date, recovery = null, recoveryDetail = null, strain = null, zoneMinutes = List(5) { 0.0 },
        sleep = null, restingHr = rhr, restingHrEstimated = false, hrv = hrv, respiratoryRate = resp, spo2 = null,
        steps = steps, activeKcal = null, avgHr = null, peakHr = null, hrSamples = hr, workouts = workouts,
    )

    private fun history() = (14 downTo 1).map { day(today.minusDays(it.toLong())) }

    private fun input(todayDay: DayMetrics, stillSince: HealthAlerts.StepMark? = null) =
        HealthAlerts.Input(history() + todayDay, now, zone, UserSettings(), stillSince = stillSince)

    private fun samples(bpm: Int, minutes: Int, endAgoMin: Long = 2) =
        (0..minutes step 3).map { HrSample(now.minus(Duration.ofMinutes(endAgoMin + minutes - it)), bpm) }

    @Test
    fun highHeartRateAtRestAlerts() {
        val alerts = HealthAlerts.evaluate(input(day(today, hr = samples(125, 15))))
        val heart = alerts.firstOrNull { it.category == HealthAlerts.Category.HEART }
        assertNotNull(heart)
        assertTrue(heart!!.body.startsWith("125 bpm"))
    }

    @Test
    fun highHeartRateDuringWorkoutIsIgnored() {
        val w = WorkoutSummary(now.minus(Duration.ofMinutes(30)), now, "RUNNING", "Run", 150, 170, 9.0)
        val alerts = HealthAlerts.evaluate(input(day(today, hr = samples(150, 20), workouts = listOf(w))))
        assertNull(alerts.firstOrNull { it.category == HealthAlerts.Category.HEART })
    }

    @Test
    fun shortSpikeIsIgnored() {
        val alerts = HealthAlerts.evaluate(input(day(today, hr = samples(130, 5))))
        assertNull(alerts.firstOrNull { it.category == HealthAlerts.Category.HEART })
    }

    @Test
    fun severalSignalsBecomeOneBodyAlert() {
        val alerts = HealthAlerts.evaluate(input(day(today, rhr = 67, hrv = 40.0, resp = 16.5)))
        val body = alerts.filter { it.category == HealthAlerts.Category.BODY }
        assertEquals(1, body.size)
        assertEquals("Your body may be fighting something", body.single().title)
    }

    @Test
    fun stillForTwoHoursNudges() {
        val mark = HealthAlerts.StepMark(4000, now.minus(Duration.ofHours(2).plusMinutes(5)))
        val alerts = HealthAlerts.evaluate(input(day(today), stillSince = mark))
        assertTrue(alerts.any { it.title == "Time to move" })
    }

    @Test
    fun idsAreStableAcrossChecks() {
        val a = HealthAlerts.evaluate(input(day(today, hr = samples(125, 15)))).map { it.id }
        val b = HealthAlerts.evaluate(input(day(today, hr = samples(125, 18, endAgoMin = 1)))).map { it.id }
        assertEquals(a, b)
    }
}

class WeeklyBriefTest {
    @Test
    fun parsesStructuredReport() {
        val json = """{"headline":"Recovery up **8%** on better sleep","trend":"better","points":[
            {"kind":"sleep","title":"More sleep","value":"7h 20m","detail":"**40 min** more a night than last week"},
            {"kind":"watch","title":"Resting HR","value":"n/a","detail":"Up a little"}],"focus":"Keep bedtime at **23:00**"}"""
        val brief = WeeklyBrief.parse(json)!!
        assertEquals(WeeklyBrief.Trend.BETTER, brief.trend)
        assertEquals(2, brief.points.size)
        assertEquals("", brief.points[1].value)
        assertEquals(WeeklyBrief.Kind.SLEEP, brief.points[0].kind)
    }

    @Test
    fun oldPlainTextCacheIsRejected() {
        assertNull(WeeklyBrief.parse("**Good week.** - Wins: slept more"))
    }
}
