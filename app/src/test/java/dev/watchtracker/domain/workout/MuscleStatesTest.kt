package dev.watchtracker.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class MuscleStatesTest {
    private val now = Instant.parse("2026-10-11T12:00:00Z")
    private val bench = ExerciseLibrary.all.first { it.primary == Muscle.CHEST }

    private fun session(id: Long, hoursAgo: Long, sets: Int, exercise: Exercise = bench) = StrengthSession(
        id, "s$id", now.minus(Duration.ofHours(hoursAgo)), null, null,
        List(sets) { LoggedSet(exercise.id, it, 60.0, 8) },
    )

    private fun List<RegionState>.of(r: MapRegion) = first { it.region == r }

    @Test
    fun freshSetsDepleteThenRecover() {
        val heavy = MuscleStates.compute(listOf(session(1, 1, 10)), emptyList(), now).of(MapRegion.CHEST)
        assertEquals(Freshness.DEPLETED, heavy.freshness)
        assertTrue(heavy.readyInHours > 24)
        val later = MuscleStates.compute(listOf(session(1, 96, 10)), emptyList(), now).of(MapRegion.CHEST)
        assertEquals(Freshness.RECOVERED, later.freshness)
        assertEquals(0, later.readyInHours)
    }

    @Test
    fun secondaryMusclesCountHalf() {
        val states = MuscleStates.compute(listOf(session(1, 0, 4)), emptyList(), now)
        val primary = states.of(MapRegion.CHEST).weekSets
        bench.secondary.mapNotNull { MapRegion.of(it) }.filter { it != MapRegion.CHEST }.forEach { r ->
            assertEquals(primary / 2, states.of(r).weekSets, 1e-9)
        }
    }

    @Test
    fun runsLoadTheLegs() {
        val run = CardioSession("hc:1", CardioSource.HEALTH_CONNECT, CardioType.RUN, "Run", now.minus(Duration.ofHours(2)), now.minus(Duration.ofMinutes(80)), 7000.0, null, emptyList(), emptyList())
        val states = MuscleStates.compute(emptyList(), listOf(run), now)
        assertEquals(2.0, states.of(MapRegion.QUADS).weekSets, 1e-9)
        assertEquals(0.0, states.of(MapRegion.CHEST).weekSets, 1e-9)
    }

    @Test
    fun walksCountAtHalfTheRateOfRuns() {
        val walk = CardioSession("hc:2", CardioSource.HEALTH_CONNECT, CardioType.WALK, "Walk", now.minus(Duration.ofHours(2)), now.minus(Duration.ofMinutes(80)), 3000.0, null, emptyList(), emptyList())
        val states = MuscleStates.compute(emptyList(), listOf(walk), now)
        assertEquals(1.0, states.of(MapRegion.CALVES).weekSets, 1e-9)
        assertEquals(0.0, states.of(MapRegion.BICEPS).weekSets, 1e-9)
    }

    @Test
    fun workoutsWithoutExercisesAreReportedNotGuessed() {
        val other = CardioSession("hc:3", CardioSource.HEALTH_CONNECT, CardioType.OTHER, "Workout", now.minus(Duration.ofHours(2)), now.minus(Duration.ofMinutes(80)), null, null, emptyList(), emptyList())
        assertEquals(0.0, MuscleStates.compute(emptyList(), listOf(other), now).sumOf { it.weekSets }, 1e-9)
        assertEquals(1, MuscleStates.unmatched(listOf(session(1, 2, 4)), listOf(other), now))
        assertEquals(0, MuscleStates.unmatched(emptyList(), listOf(other.copy(start = now.minus(Duration.ofDays(40)), end = now.minus(Duration.ofDays(39)))), now))
    }

    @Test
    fun loadNeedsTwoWeeksAndComparesWithUsual() {
        assertNull(MuscleStates.compute(listOf(session(1, 2, 4)), emptyList(), now).of(MapRegion.CHEST).load)
        // Three sets a week for four weeks, then twelve this week: well above usual.
        val history = (1..3).map { session(it.toLong(), it * 24L * 7 + 10, 3) } + session(9, 10, 12)
        assertEquals(MuscleLoad.PEAKING, MuscleStates.compute(history, emptyList(), now).of(MapRegion.CHEST).load)
        assertEquals(MuscleLoad.MAINTAINING, MuscleStates.loadOf(1.0))
        assertEquals(MuscleLoad.DETRAINING, MuscleStates.loadOf(0.3))
    }
}
