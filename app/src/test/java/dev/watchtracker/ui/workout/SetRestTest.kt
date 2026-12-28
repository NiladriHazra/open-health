package dev.watchtracker.ui.workout

import dev.watchtracker.data.workout.decodeTargets
import dev.watchtracker.data.workout.encodeTargets
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.RoutineMath
import org.junit.Assert.*
import org.junit.Test

class SetRestTest {
    private val plan = RoutineExercise("leg_press", 3, 8, restSec = 180, weightKg = 40.0)
    private val entry = SetEntry(TargetKind.REST)

    @Test fun restOnlyChangesOneSetAndPersistsThroughTheLiveTimer() {
        val edited = plan.changeTarget(entry, 300.0)
        val restored = edited.copy(targets = decodeTargets(encodeTargets(edited.targets)))
        assertEquals(edited, restored)
        assertEquals(8, restored.target(0).reps)
        val live = LiveExercise(plan.exerciseId, 8, 180, List(3) { LiveSet(40.0, 8) }).withTargets(restored)
        assertEquals(listOf(300, 180, 180), (0..2).map(live::restAfter))
        assertEquals(0, live.copy(restSec = 0).restAfter(0))
        assertEquals(2, RoutineMath.estimateMinutes(listOf(edited)) - RoutineMath.estimateMinutes(listOf(plan)))
    }

    @Test fun applyToLaterSetsAndResetToDefault() {
        val fromSecond = entry.copy(position = 1, next = true)
        val updated = plan.changeTarget(fromSecond, 60.0)
        assertEquals(listOf(180, 60, 60), (0..2).map(updated::restAfter))
        val reset = updated.changeTarget(fromSecond, 180.0)
        assertTrue(reset.targets.all { it.restSec == null })
        assertEquals(90, reset.copy(restSec = 90).restAfter(1))
    }

    @Test fun legacyTargetsStillFollowTheExercise() {
        val rows = decodeTargets("""[{"kg":40.0,"reps":8,"type":"NORMAL"}]""")
        assertNull(rows.single().restSec)
        assertEquals(180, plan.withTargets(rows).restAfter(0))
    }
}
