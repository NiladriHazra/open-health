package dev.watchtracker.domain.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class FitnessMathTest {
    @Test
    fun `routine length counts work, rest between sets and set-up`() {
        // 3 sets: 3 x 40 s work + 2 x 90 s rest + 90 s set-up = 390 s, about 7 min.
        assertEquals(7, RoutineMath.estimateMinutes(listOf(RoutineExercise("back_squat", 3, 5, 90))))
        assertEquals(0, RoutineMath.estimateMinutes(emptyList()))
    }

    @Test
    fun `rest stepper walks the steps and stops at the ends`() {
        assertEquals(120, RoutineMath.nextRest(90, up = true))
        assertEquals(75, RoutineMath.nextRest(90, up = false))
        assertEquals(30, RoutineMath.nextRest(30, up = false))
        assertEquals(300, RoutineMath.nextRest(300, up = true))
        assertEquals(120, RoutineMath.nextRest(100, up = true))
    }

    @Test
    fun `templates come from the library`() {
        RoutineMath.templates.forEach { split ->
            val list = RoutineMath.template(split)
            assertTrue(split.label, list.isNotEmpty())
            assertTrue(list.all { ExerciseLibrary.find(it.exerciseId) != null })
        }
    }

    @Test
    fun `week streak keeps going until a full week is missed`() {
        val wed = LocalDate.of(2026, 10, 7)
        val days = setOf(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 22), LocalDate.of(2026, 9, 8))
        // This week has nothing yet but isn't over: last two weeks still count.
        assertEquals(2, TrainingCalendar.weekStreak(days, wed))
        assertEquals(3, TrainingCalendar.weekStreak(days + wed, wed))
        assertEquals(0, TrainingCalendar.weekStreak(emptySet(), wed))
    }

    @Test
    fun `weekly target is the usual week, three with no history`() {
        val today = LocalDate.of(2026, 10, 7)
        assertEquals(3, TrainingCalendar.weeklyTarget(emptyList(), today))
        val past = (1..16).map { today.minusDays(3L + it) } // 16 sessions spread over the 4 weeks before
        assertEquals(4, TrainingCalendar.weeklyTarget(past.filter { it.isBefore(today.minusDays(2)) }, today))
    }

    private fun run(km: Double, minutes: Long, hr: Int, type: CardioType = CardioType.RUN): CardioSession {
        val start = Instant.parse("2026-10-01T07:00:00Z")
        return CardioSession(
            "hc:1", CardioSource.HEALTH_CONNECT, type, "Run", start, start.plusSeconds(minutes * 60), km * 1000, null, emptyList(),
            (0..minutes).map { HrPoint(start.plusSeconds(it * 60), hr) },
        )
    }

    @Test
    fun `vo2 estimate is plausible and only for steady runs`() {
        // 10 km in 50 min at only 84% of max heart rate: a fit runner, high 50s.
        val v = CardioFitness.estimateVo2Max(run(10.0, 50, 160), 190)
        assertNotNull(v)
        assertTrue("$v", v!! in 50.0..64.0)
        assertNull(CardioFitness.estimateVo2Max(run(10.0, 50, 160, CardioType.RIDE), 190))
        assertNull(CardioFitness.estimateVo2Max(run(1.5, 8, 160), 190))
        assertNull(CardioFitness.estimateVo2Max(run(5.0, 40, 90), 190))
    }

    @Test
    fun `time in zones adds up and ignores dropouts`() {
        val start = Instant.parse("2026-10-01T07:00:00Z")
        val hr = listOf(HrPoint(start, 150), HrPoint(start.plusSeconds(60), 150), HrPoint(start.plusSeconds(1000), 180))
        val z = CardioFitness.timeInZones(hr, 200, start.plusSeconds(1060))
        // 150/200 = 75% is zone 3 (index 2): 60 s, then a gap capped at 120 s; 180/200 = 90% is zone 5.
        assertEquals(180.0, z[2], 1e-9)
        assertEquals(60.0, z[4], 1e-9)
    }
}
