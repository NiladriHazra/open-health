package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.StrengthSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class WorkSetBreakdownTest {
    private val squat = LoggedSet("back_squat", 0, 50.0, 8)
    private val jump = LoggedSet("jump_rope", 0, 0.0, 45)
    private val missing = LoggedSet("missing_example", 0, 20.0, 8)

    private fun breakdown(vararg rows: LoggedSet) = workSetBreakdown(
        StrengthSession(0L, "Sample", Instant.EPOCH, Instant.ofEpochSecond(1200), null, rows.toList()),
    )

    @Test fun warmUpsCoolDownsAndUnfinishedSetsNeverCreateAMix() {
        assertNull(breakdown())
        assertNull(breakdown(missing))
        assertNull(breakdown(squat.copy(type = SetType.WARM_UP), jump.copy(type = SetType.COOL_DOWN),
            squat.copy(done = false)))
    }

    @Test fun conditioningCanTargetAMuscleAndEachWorkingSetCountsOnce() {
        val result = requireNotNull(breakdown(
            squat, squat.copy(type = SetType.DROP), squat.copy(type = SetType.FAILURE),
            squat.copy(exerciseId = "jump_squat"), jump, jump.copy(done = false),
        ))
        assertEquals(5, result.total)
        assertEquals(listOf(WorkSetShare("Strength", 3, 60), WorkSetShare("Conditioning", 2, 40)), result.types)
        assertEquals(listOf(WorkSetShare("Quads", 4, 80), WorkSetShare("Conditioning", 1, 20)), result.targets)
    }

    @Test fun zeroLoadIsNotCardioAndDurationDoesNotWeightTheSplit() {
        val plank = LoggedSet("plank", 0, 0.0, 90)
        assertEquals(listOf(100, 0), requireNotNull(breakdown(plank)).types.map { it.percent })
        assertEquals(listOf(0, 100), requireNotNull(breakdown(jump)).types.map { it.percent })
        assertEquals(listOf(50, 50), requireNotNull(breakdown(plank, jump)).types.map { it.percent })
    }

    @Test fun unknownSetsStayInBothDenominatorsAndThirdsRoundToOneHundred() {
        val result = requireNotNull(breakdown(squat, jump, missing))
        for (shares in listOf(result.types, result.targets)) {
            assertEquals(3, shares.sumOf { it.count })
            assertEquals(100, shares.sumOf { it.percent })
            assertEquals(1, shares.single { it.label == "Unknown" }.count)
            assertEquals(listOf(33, 33, 34), shares.map { it.percent }.sorted())
        }
    }
}
