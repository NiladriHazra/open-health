package dev.watchtracker.data.watch

import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class WatchVitalsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 10, 9)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Instant = date.atTime(hour, minute).atZone(zone).toInstant()

    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    @Test
    fun `payload parses and implausible values are dropped`() {
        val json = """[{"t":1000,"hr":58.2,"rmssd":42.5,"skin":33.41,"n":280},{"t":2000,"hr":61,"skin":3.0,"n":12},{"hr":60}]"""
        val vitals = WatchVitals.parse(json)
        assertEquals(2, vitals.size)
        assertEquals(WatchVital(1000, 58.2, 42.5, 33.41, 280), vitals[0])
        // No rmssd sent below 30 beats; a 3 degree skin reading is a sensor glitch.
        assertNull(vitals[1].rmssd)
        assertNull(vitals[1].skin)
        assertEquals(emptyList<WatchVital>(), WatchVitals.parse("not json"))
    }

    @Test
    fun `encode and parse round trip`() {
        val v = listOf(WatchVital(5000, 55.0, null, 33.2, 0))
        assertEquals(v, WatchVitals.parse(WatchVitals.encode(v)))
    }

    @Test
    fun `watch heart rate fills the minutes samsung has not exported yet`() {
        val hc = listOf(HrSample(at(today, 12, 20), 70), HrSample(at(today, 12, 29), 72))
        val watch = listOf(
            HrSample(at(today, 12, 32), 74), // three minutes from a Health Connect reading: dropped
            HrSample(at(today, 15, 2), 80), // after Samsung's last export: kept
            HrSample(at(today, 15, 27), 81),
        )
        val merged = WatchVitals.mergeHr(hc, watch)
        assertEquals(listOf(70, 72, 80, 81), merged.map { it.bpm })
        assertEquals(at(today, 15, 27), merged.last().time)
        assertEquals(watch, WatchVitals.mergeHr(emptyList(), watch))
    }

    @Test
    fun `health connect hrv wins and watch fills other nights`() {
        val hc = listOf(TimedValue(at(today, 3), 50.0))
        val watch = listOf(
            TimedValue(at(today, 2), 70.0), // same night as Health Connect: dropped
            TimedValue(at(today.minusDays(1), 2), 65.0), // a night Health Connect missed: kept
        )
        val merged = WatchVitals.mergeHrv(hc, watch)
        assertEquals(listOf(50.0, 65.0), merged.map { it.value })
        assertEquals(watch, WatchVitals.mergeHrv(emptyList(), watch))
    }

    @Test
    fun `watch hrv fills the night's hrv through the sleep window`() {
        val night = SleepSession(at(today.minusDays(1), 23), at(today, 7), emptyList())
        val hrv = listOf(40.0, 50.0, 60.0).mapIndexed { i, v -> TimedValue(at(today, 1 + i), v) } +
            TimedValue(at(today, 15), 120.0) // daytime, outside the sleep window
        val raw = empty().copy(sleep = listOf(night), hrv = WatchVitals.mergeHrv(emptyList(), hrv))
        val day = Scoring.buildDays(raw, UserSettings(), today, 1).single()
        assertEquals(50.0, day.hrv!!, 1e-9)
    }

    @Test
    fun `watch skin temperature becomes a deviation from earlier nights`() {
        val dates = (4 downTo 0).map { today.minusDays(it.toLong()) }
        val temps = listOf(33.0, 33.2, 33.4, 33.1, 33.9)
        val sleep = dates.map { SleepSession(at(it.minusDays(1), 23), at(it, 7), emptyList()) }
        val skin = dates.zip(temps).flatMap { (d, t) ->
            // Two readings in the night, plus a hot afternoon reading that must be ignored.
            listOf(TimedValue(at(d, 1), t - 0.1), TimedValue(at(d, 4), t + 0.1), TimedValue(at(d, 15), 36.5))
        }
        val days = Scoring.buildDays(empty().copy(sleep = sleep, watchSkinC = skin), UserSettings(), today, 5)
        // The first three nights have fewer than three earlier nights.
        assertEquals(listOf(null, null, null), days.take(3).map { it.skinTempDeltaC })
        assertEquals(33.1 - 33.2, days[3].skinTempDeltaC!!, 1e-9)
        assertEquals(33.9 - (33.0 + 33.2 + 33.4 + 33.1) / 4, days[4].skinTempDeltaC!!, 1e-9)
    }

    @Test
    fun `health connect skin temperature is never replaced`() {
        val dates = (3 downTo 0).map { today.minusDays(it.toLong()) }
        val sleep = dates.map { SleepSession(at(it.minusDays(1), 23), at(it, 7), emptyList()) }
        val skin = dates.map { TimedValue(at(it, 2), if (it == today) 34.0 else 33.0) }
        val hcDelta = listOf(TimedValue(at(today, 3), 0.2))
        val raw = empty().copy(sleep = sleep, watchSkinC = skin, skinTempDeltaC = hcDelta)
        assertEquals(0.2, Scoring.buildDays(raw, UserSettings(), today, 4).last().skinTempDeltaC!!, 1e-9)
    }

    @Test
    fun `old watch payloads parse with the new fields empty`() {
        val old = WatchVitals.parse("""[{"t":1000,"hr":58.2,"rmssd":42.5,"n":280,"br":14.2}]""").single()
        assertEquals(WatchVital(1000, 58.2, 42.5, null, 280, 14.2), old)
        assertNull(old.sdnn)
        assertNull(old.mv)
        assertNull(old.still)
    }

    @Test
    fun `new watch payloads carry hrv extras and movement`() {
        val json = """[{"t":1000,"n":280,"hr":58.2,"rmssd":42.5,"sdnn":51.3,"pnn50":18.4,"nn":1031,"mv":2.4,"still":4,"am":5,"future":"ignored"}]"""
        val v = WatchVitals.parse(json).single()
        assertEquals(51.3, v.sdnn!!, 1e-9)
        assertEquals(18.4, v.pnn50!!, 1e-9)
        assertEquals(1031.0, v.nn!!, 1e-9)
        assertEquals(2.4, v.mv!!, 1e-9)
        assertEquals(4, v.still)
        assertEquals(5, v.am)
        assertEquals(listOf(v), WatchVitals.parse(WatchVitals.encode(listOf(v))))
        // Out-of-range extras are dropped without losing the window.
        val bad = WatchVitals.parse("""[{"t":1,"n":0,"hr":60,"sdnn":900,"pnn50":140,"still":40}]""").single()
        assertNull(bad.sdnn); assertNull(bad.pnn50); assertNull(bad.still)
        assertEquals(60.0, bad.hr!!, 1e-9)
    }
}
