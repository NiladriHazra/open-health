package dev.watchtracker.data.db

import dev.watchtracker.data.DataSource
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.domain.RoutePoint
import dev.watchtracker.domain.SourceCategory
import dev.watchtracker.domain.WorkoutLap
import dev.watchtracker.domain.WorkoutSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class SourcePolicyTest {
    private val zone = ZoneId.of("UTC")
    private val samsung = SourcePolicy.SAMSUNG
    private val fitbit = SourcePolicy.FITBIT
    private val scale = "com.example.scale"
    private val day0 = LocalDate.of(2026, 10, 1)
    private fun ms(day: Long, hour: Int) = day0.plusDays(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private val policy = SourcePolicy.detected(
        mapOf(
            SourceCategory.HEART to setOf(fitbit, samsung),
            SourceCategory.SLEEP to setOf(fitbit, samsung),
            SourceCategory.WORKOUTS to setOf(samsung, "com.strava"),
            SourceCategory.BODY to setOf(samsung, scale),
            SourceCategory.ACTIVITY to setOf(samsung, fitbit),
        ),
    )

    @Test
    fun `detected ranking puts the watch first for watch data and dedicated apps first for body`() {
        assertEquals(listOf(samsung, fitbit), policy.ranking[SourceCategory.HEART])
        assertEquals(listOf(scale, samsung), policy.ranking[SourceCategory.BODY])
        assertTrue(policy.rank(SourceCategory.HEART, "com.unknown") > policy.rank(SourceCategory.HEART, fitbit))
    }

    @Test
    fun `preferring promotes the setup choice for watch data only`() {
        val p = policy.preferring(DataSource.FITBIT)
        assertEquals(fitbit, p.ranking.getValue(SourceCategory.HEART).first())
        assertEquals(scale, p.ranking.getValue(SourceCategory.BODY).first())
    }

    @Test
    fun `per day the best app wins and other apps only fill missing days`() {
        val rows = listOf(
            HrSampleEntity("s", ms(0, 8), 60, 0, 0, samsung),
            HrSampleEntity("f", ms(0, 8) + 1000, 61, 0, 0, fitbit),
            HrSampleEntity("f2", ms(1, 8), 70, 0, 0, fitbit),
        )
        val kept = CacheAssembler.pickPerDay(rows, SourceCategory.HEART, policy, { java.time.Instant.ofEpochMilli(it.timeMs).atZone(zone).toLocalDate().toEpochDay() }, { it.origin })
        assertEquals(listOf("s", "f2"), kept.map { it.recordId })
    }

    @Test
    fun `disabled apps are never used`() {
        val p = policy.copy(disabled = setOf(samsung))
        val rows = listOf(HrSampleEntity("s", ms(0, 8), 60, 0, 0, samsung), HrSampleEntity("f", ms(0, 9), 61, 0, 0, fitbit))
        val kept = CacheAssembler.pickPerDay(rows, SourceCategory.HEART, p, { 0L }, { it.origin })
        assertEquals(listOf("f"), kept.map { it.recordId })
    }

    @Test
    fun `overlapping sessions from two apps count once, separate ones both count`() {
        val sleep = listOf(
            SleepEntity("fit-night", ms(0, 23) - 3_600_000, ms(1, 7), "", fitbit),
            SleepEntity("sam-night", ms(0, 23), ms(1, 7), "", samsung),
            SleepEntity("fit-nap", ms(1, 14), ms(1, 15), "", fitbit),
        )
        val kept = CacheAssembler.dedupeSessions(sleep, SourceCategory.SLEEP, policy, { it.startMs }, { it.endMs }, { it.origin })
        assertEquals(listOf("sam-night", "fit-nap"), kept.map { it.id })
    }

    @Test
    fun `daily totals pick activity and nutrition apps independently`() {
        val rows = listOf(
            DailyActivityEntity(day0.toEpochDay(), 9000, 400.0, 2400.0, origin = samsung, distanceM = 6500.0),
            DailyActivityEntity(day0.toEpochDay(), 8800, 380.0, 2300.0, origin = fitbit),
            DailyActivityEntity(day0.toEpochDay(), null, null, null, origin = "com.food", nutritionKcal = 2100.0, proteinG = 120.0),
        )
        val totals = CacheAssembler.dailyTotals(rows, policy).getValue(day0)
        assertEquals(9000L, totals.steps)
        assertEquals(6500.0, totals.distanceM!!, 0.0)
        assertEquals(2100.0, totals.nutritionKcal!!, 0.0)
    }

    @Test
    fun `workouts are filled from the same app's distance and speed`() {
        val w = WorkoutEntity("run", ms(0, 7), ms(0, 8), "Running", null, samsung, routeStatus = "AVAILABLE")
        val raw = CacheAssembler.assemble(
            zone, emptyList(), emptyList(), listOf(w), emptyList(), emptyList(), emptySet(), emptySet(),
            intervals = listOf(
                IntervalEntity("d1", IntervalKind.DISTANCE, ms(0, 7), ms(0, 8), 10_000.0, samsung),
                IntervalEntity("d2", IntervalKind.DISTANCE, ms(0, 7), ms(0, 8), 9_000.0, "com.strava"),
            ),
            series = listOf(
                SeriesEntity("sp", ms(0, 7) + 60_000, SeriesKind.SPEED, 2.5, samsung),
                SeriesEntity("sp", ms(0, 7) + 120_000, SeriesKind.SPEED, 3.5, samsung),
            ),
            policy = policy,
        )
        val run = raw.workouts.single()
        assertEquals(10_000.0, run.distanceM!!, 0.001)
        assertEquals(3.0, run.avgSpeedMps!!, 0.001)
        assertEquals(3.5, run.maxSpeedMps!!, 0.001)
        assertEquals(dev.watchtracker.domain.RouteStatus.AVAILABLE, run.routeStatus)
        assertNull(run.avgPowerW)
    }

    @Test
    fun `body readings and blood pressure come through the assembler`() {
        val raw = CacheAssembler.assemble(
            zone, emptyList(), emptyList(), emptyList(),
            listOf(
                PointEntity("w1", PointKind.WEIGHT, ms(0, 7), 72.4, samsung),
                PointEntity("w2", PointKind.WEIGHT, ms(0, 7) + 60_000, 72.0, scale),
                PointEntity("bp", PointKind.BLOOD_PRESSURE, ms(0, 9), 118.0, samsung, value2 = 76.0),
            ),
            emptyList(), emptySet(), emptySet(), policy = policy,
        )
        assertEquals(listOf(72.0), raw.weightKg.map { it.value })
        assertEquals(76.0, raw.bloodPressure.single().diastolic, 0.0)
    }

    @Test
    fun `workout codec round trips laps, segments and routes`() {
        val start = Instant.parse("2026-10-01T07:00:00Z")
        val laps = listOf(WorkoutLap(start, start.plusSeconds(300), 1000.0), WorkoutLap(start.plusSeconds(300), start.plusSeconds(610), null))
        val segs = listOf(WorkoutSegment(start, start.plusSeconds(60), "Squat", 12))
        val route = listOf(RoutePoint(start.plusSeconds(1), 12.97, 77.59, 920.5), RoutePoint(start.plusSeconds(2), 12.971, 77.591, null))
        val ms = start.toEpochMilli()
        assertEquals(laps, WorkoutCodec.decodeLaps(ms, WorkoutCodec.encodeLaps(start, laps)))
        assertEquals(segs, WorkoutCodec.decodeSegments(ms, WorkoutCodec.encodeSegments(start, segs)))
        assertEquals(route, WorkoutCodec.decodeRoute(ms, WorkoutCodec.encodeRoute(start, route)))
    }

    @Test
    fun `chosen external writer wins watch categories without overriding dedicated or disabled sources`() {
        val bridge = "example.bridge"
        val p = policy.copy(disabled = setOf(bridge)).preferring(DataSource.HEALTH_CONNECT, bridge)
        assertEquals(bridge, p.ranking.getValue(SourceCategory.HEART).first())
        assertEquals(bridge, p.ranking.getValue(SourceCategory.ACTIVITY).first())
        assertEquals(scale, p.ranking.getValue(SourceCategory.BODY).first())
        assertEquals(false, p.allows(bridge))
        assertEquals(policy, policy.preferring(DataSource.HEALTH_CONNECT))
        assertEquals(fitbit, policy.preferring(DataSource.FITBIT, bridge).ranking.getValue(SourceCategory.HEART).first())
    }
}
