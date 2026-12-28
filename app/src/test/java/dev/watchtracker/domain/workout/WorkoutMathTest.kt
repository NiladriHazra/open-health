package dev.watchtracker.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class WorkoutMathTest {
    private val t0 = Instant.parse("2026-09-01T07:00:00Z")
    private val bench = "barbell_bench_press"
    private val pushUp = "push_up"

    private fun session(id: Long, daysLater: Long, vararg sets: LoggedSet) =
        StrengthSession(id, "S$id", t0.plusSeconds(daysLater * 86_400), t0.plusSeconds(daysLater * 86_400 + 3600), null, sets.toList())

    @Test
    fun `epley estimate`() {
        assertEquals(100.0, StrengthMath.epley1Rm(100.0, 1), 1e-9)
        assertEquals(100.0 * (1 + 5 / 30.0), StrengthMath.epley1Rm(100.0, 5), 1e-9)
        // Reps beyond 12 are capped so a 30-rep set doesn't inflate the max.
        assertEquals(StrengthMath.epley1Rm(50.0, 12), StrengthMath.epley1Rm(50.0, 30), 1e-9)
        assertEquals(0.0, StrengthMath.epley1Rm(0.0, 10), 1e-9)
    }

    @Test
    fun `first log is not a record, beating it is`() {
        val first = session(1, 0, LoggedSet(bench, 0, 80.0, 5), LoggedSet(bench, 1, 80.0, 5))
        assertTrue(StrengthMath.detectPrs(first, listOf(first)).isEmpty())

        val second = session(2, 3, LoggedSet(bench, 0, 82.5, 5), LoggedSet(bench, 1, 82.5, 5), LoggedSet(bench, 2, 82.5, 5))
        val prs = StrengthMath.detectPrs(second, listOf(first, second)).associateBy { it.kind }
        assertEquals(setOf(PrKind.EST_1RM, PrKind.HEAVIEST, PrKind.SESSION_VOLUME), prs.keys)
        assertEquals(82.5, prs.getValue(PrKind.HEAVIEST).value, 1e-9)
        assertEquals(80.0, prs.getValue(PrKind.HEAVIEST).previous!!, 1e-9)
        assertEquals(82.5 * 15, prs.getValue(PrKind.SESSION_VOLUME).value, 1e-9)
    }

    @Test
    fun `warmups and unfinished sets never count`() {
        val first = session(1, 0, LoggedSet(bench, 0, 80.0, 5))
        val second = session(2, 2, LoggedSet(bench, 0, 120.0, 5, warmup = true), LoggedSet(bench, 1, 140.0, 3, done = false), LoggedSet(bench, 2, 70.0, 5))
        assertTrue(StrengthMath.detectPrs(second, listOf(first, second)).isEmpty())
    }

    @Test
    fun `bodyweight exercises track most reps`() {
        val a = session(1, 0, LoggedSet(pushUp, 0, 0.0, 20))
        val b = session(2, 1, LoggedSet(pushUp, 0, 0.0, 25))
        val prs = StrengthMath.detectPrs(b, listOf(a, b))
        assertEquals(listOf(PrKind.MOST_REPS), prs.map { it.kind })
        assertEquals(25.0, prs.single().value, 1e-9)
    }

    @Test
    fun `sets per group counts primary as one and secondary as half`() {
        val s = session(1, 0, LoggedSet(bench, 0, 80.0, 5), LoggedSet(bench, 1, 80.0, 5))
        val groups = StrengthMath.setsByGroup(listOf(s))
        assertEquals(2.0, groups.getValue(MuscleGroup.CHEST), 1e-9)
        // Triceps and front delts are different groups (arms, shoulders): half a set each per set.
        assertEquals(1.0, groups.getValue(MuscleGroup.ARMS), 1e-9)
        assertEquals(1.0, groups.getValue(MuscleGroup.SHOULDERS), 1e-9)
    }

    @Test
    fun `weekly volume groups by monday`() {
        val mon = session(1, 6, LoggedSet(bench, 0, 100.0, 10)) // 2026-09-07 is a Monday
        val sun = session(2, 12, LoggedSet(bench, 0, 50.0, 10)) // 2026-09-13, same week
        val volume = StrengthMath.weeklyVolume(listOf(mon, sun), ZoneOffset.UTC)
        assertEquals(1, volume.size)
        assertEquals(1500.0, volume.values.single(), 1e-9)
    }

    @Test
    fun `double progression suggests a jump only when every set hit target`() {
        val ex = ExerciseLibrary.find(bench)!!
        val hit = listOf(LoggedSet(bench, 0, 80.0, 8), LoggedSet(bench, 1, 80.0, 8))
        val miss = listOf(LoggedSet(bench, 0, 80.0, 8), LoggedSet(bench, 1, 80.0, 6))
        assertEquals(82.5, StrengthMath.suggestWeight(ex, 8, hit)!!, 1e-9)
        assertEquals(80.0, StrengthMath.suggestWeight(ex, 8, miss)!!, 1e-9)
        assertNull(StrengthMath.suggestWeight(ex, 8, emptyList()))
        val squat = ExerciseLibrary.find("back_squat")!!
        assertEquals(105.0, StrengthMath.suggestWeight(squat, 5, listOf(LoggedSet(squat.id, 0, 100.0, 5)))!!, 1e-9)
    }

    @Test
    fun `polyline decodes the reference example`() {
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, points.size)
        assertEquals(38.5, points[0].first, 1e-5)
        assertEquals(-120.2, points[0].second, 1e-5)
        assertEquals(40.7, points[1].first, 1e-5)
        assertEquals(-120.95, points[1].second, 1e-5)
        assertEquals(43.252, points[2].first, 1e-5)
        assertEquals(-126.453, points[2].second, 1e-5)
        assertTrue(Polyline.decode("").isEmpty())
    }

    private fun cardio(id: String, source: CardioSource, startOffsetSec: Long, routePoints: Int, distance: Double? = null) =
        CardioSession(
            id = id,
            source = source,
            type = CardioType.RUN,
            title = id,
            start = t0.plusSeconds(startOffsetSec),
            end = t0.plusSeconds(startOffsetSec + 1800),
            distanceM = distance,
            elevationGainM = null,
            route = List(routePoints) { RoutePoint(t0.plusSeconds(startOffsetSec + it.toLong()), 12.9 + it * 1e-4, 77.6, null) },
            heartRate = emptyList(),
        )

    @Test
    fun `dedupe keeps the richer copy within three minutes`() {
        val watch = cardio("hc:1", CardioSource.HEALTH_CONNECT, 0, routePoints = 10)
        val strava = cardio("strava:1", CardioSource.STRAVA, 120, routePoints = 200, distance = 5000.0)
        val later = cardio("hc:2", CardioSource.HEALTH_CONNECT, 86_400, routePoints = 5)
        val merged = CardioMerge.dedupe(listOf(watch, strava, later))
        assertEquals(listOf("hc:2", "strava:1"), merged.map { it.id })
    }

    @Test
    fun `sessions four minutes apart are both kept`() {
        val a = cardio("hc:1", CardioSource.HEALTH_CONNECT, 0, routePoints = 10)
        val b = cardio("strava:1", CardioSource.STRAVA, 240, routePoints = 10)
        assertEquals(2, CardioMerge.dedupe(listOf(a, b)).size)
    }

    @Test
    fun `route distance, splits and climb`() {
        // About 2.2 km due north, one point every 10 s, climbing 1 m per point.
        val route = List(200) { i -> RoutePoint(t0.plusSeconds(i * 10L), 12.9 + i * 0.0001, 77.6, 900.0 + i) }
        val distance = RouteMath.distance(route)
        assertEquals(2213.0, distance, 15.0)
        val splits = RouteMath.splits(route, emptyList())
        assertEquals(3, splits.size)
        assertEquals(1000.0, splits[0].distanceM, 15.0)
        assertTrue(splits.last().distanceM < 1000)
        assertEquals(199.0, RouteMath.elevationGain(route), 3.0)
    }

    @Test
    fun `gps jitter adds no climb`() {
        val route = List(100) { i -> RoutePoint(t0.plusSeconds(i.toLong()), 12.9, 77.6, 900.0 + if (i % 2 == 0) 0.8 else -0.8) }
        assertEquals(0.0, RouteMath.elevationGain(route), 1e-9)
    }

    @Test
    fun `library has unique ids and enough exercises`() {
        val ids = ExerciseLibrary.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue("only ${ids.size}", ids.size >= 150)
        assertTrue(ExerciseLibrary.search("bench").all { it.name.contains("Bench", ignoreCase = true) || it.equipment.label.contains("bench", true) })
        assertTrue(ExerciseLibrary.search("", MuscleGroup.LEGS).first().group == MuscleGroup.LEGS)
    }
}
