package dev.watchtracker.data.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WatchLinkTest {
    @Test
    fun `status parses supported types and round trips`() {
        val json = """{"t":5,"types":["HEART_RATE_CONTINUOUS","ECG_ON_DEMAND","SPO2_ON_DEMAND"],"mode":"all_day","last":1000,"battery":64,"app":"0.1.0"}"""
        val s = WatchLink.parseStatus(json, now = 42)!!
        assertTrue(s.canEcg && s.canSpo2 && s.tracking)
        assertFalse(s.canBodyComposition)
        assertEquals(64, s.battery)
        assertEquals(s, WatchLink.decodeStatus(WatchLink.encodeStatus(s)))
        assertNull(WatchLink.parseStatus("""{"t":5}"""))
        assertNull(WatchLink.parseStatus("nope"))
    }

    @Test
    fun `measurements parse and implausible values are dropped`() {
        val ecg = WatchLink.parseMeasurement("""{"kind":"ecg","t":100,"hz":125,"hr":72,"dur":30,"uv":[${List(3750) { it % 50 }.joinToString(",")}]}""") as WatchMeasurement.Ecg
        assertEquals(72, ecg.hr)
        assertEquals(30.0, ecg.durationSeconds, 1e-9)
        // A trace under five seconds isn't an ECG worth keeping.
        assertNull(WatchLink.parseMeasurement("""{"kind":"ecg","t":100,"hz":125,"uv":[1,2,3]}"""))

        val bia = WatchLink.parseMeasurement("""{"kind":"bia","t":200,"fat":21.4,"smm":31.2,"water":40.1,"bmr":1650,"ffm":300}""") as WatchMeasurement.Body
        assertEquals(21.4, bia.fatPct!!, 1e-9)
        assertEquals(1650.0, bia.bmrKcal!!, 1e-9)
        assertNull(bia.fatFreeKg) // 300 kg of fat-free mass is a glitch
        assertNull(WatchLink.parseMeasurement("""{"kind":"bia","t":200,"water":40}"""))

        val spo2 = WatchLink.parseMeasurement("""{"kind":"spo2","t":300,"spo2":97,"hr":66}""") as WatchMeasurement.Spo2
        assertEquals(97, spo2.spo2)
        assertNull(WatchLink.parseMeasurement("""{"kind":"spo2","t":300,"spo2":40}"""))
        assertNull(WatchLink.parseMeasurement("""{"kind":"other","t":300}"""))

        listOf(ecg, bia, spo2).forEach { assertEquals(it, WatchLink.parseMeasurement(WatchLink.encodeMeasurement(it).toString())) }
    }

    private fun w(min: Int, hr: Double? = null, still: Int? = null, am: Int? = null, mv: Double? = null, sdnn: Double? = null, rmssd: Double? = null) =
        WatchVital(t = min * 60_000L, hr = hr, rmssd = rmssd, skin = null, n = if (rmssd != null) 40 else 0, sdnn = sdnn, mv = mv, still = still, am = am)

    @Test
    fun `night extras average the windows and judge movement only with coverage`() {
        val night = (0 until 24).map { i -> w(i * 5, hr = 60.0 - i % 3, still = if (i == 3) 2 else 5, am = 5, mv = if (i == 3) 40.0 else 1.0, sdnn = 50.0, rmssd = 40.0) }
        val e = WatchNight.extras(night, Instant.ofEpochMilli(0), Instant.ofEpochMilli(120 * 60_000L))!!
        assertEquals(50.0, e.sdnn!!, 1e-9)
        assertEquals(58.0, e.lowestHr5!!, 1e-9)
        assertEquals(3, e.restlessMinutes)
        assertEquals(117.0 / 120, e.stillShare!!, 1e-9)
        // Under an hour of accelerometer data: no movement verdict at all.
        val short = WatchNight.extras(night.take(6), Instant.ofEpochMilli(0), Instant.ofEpochMilli(120 * 60_000L))!!
        assertNull(short.restlessMinutes)
        assertTrue(short.movementSeries.isEmpty())
        assertNull(WatchNight.extras(night, Instant.ofEpochMilli(500 * 60_000L), Instant.ofEpochMilli(600 * 60_000L)))
    }

    @Test
    fun `still day leaves out sleep and finds the longest stretch`() {
        val day = (0 until 36).map { i -> w(i * 5, still = if (i in 10..21) 5 else 1, am = 5) }
        val sleep = listOf(Instant.ofEpochMilli(0) to Instant.ofEpochMilli(25 * 60_000L)) // first five windows
        val s = WatchNight.stillDay(day, Instant.ofEpochMilli(0), Instant.ofEpochMilli(180 * 60_000L), sleep)!!
        assertEquals(155, s.coveredMinutes)
        assertEquals(12 * 5 + 19, s.stillMinutes)
        assertEquals(60, s.longestStillMinutes)
        assertNull(WatchNight.stillDay(day.take(10), Instant.ofEpochMilli(0), Instant.ofEpochMilli(180 * 60_000L), emptyList()))
    }
}
