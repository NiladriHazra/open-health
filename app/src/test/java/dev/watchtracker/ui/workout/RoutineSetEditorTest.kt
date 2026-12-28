package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class RoutineSetEditorTest {
    private val item = RoutineExercise("plank", 3, 30, 120, supersetId = 4).withTargets(listOf(
        SetTarget(1.0, 30, SetType.WARM_UP), SetTarget(2.0, 40), SetTarget(3.0, 60, SetType.DROP),
    ))

    @Test fun onlyTheSelectedReachableWatchCanAcceptATransfer() {
        val nearby = listOf(TransferWatch("one", "Watch"), TransferWatch("two", "Watch"))
        assertEquals(TransferStatus.DISCONNECTED, transferStatus(emptyList(), "one", false, false, false, null))
        assertEquals(TransferStatus.CHOOSE, transferStatus(nearby, "old", false, false, false, null))
        assertEquals(TransferStatus.CHOOSE, transferStatus(nearby, null, false, false, false, null))
        assertEquals(TransferStatus.RETRY, transferStatus(nearby, "one", false, false, true, null))
        assertEquals(TransferStatus.SENDING, transferStatus(nearby, "one", false, true, false, null))
        assertEquals(TransferStatus.CONNECTED, transferStatus(nearby, "two", false, false, false, null))
    }

    @Test fun nextSetsChangesOnlyOneFieldFromSelectedRowOnward() {
        val result = item.changeTarget(SetEntry(TargetKind.WEIGHT, 1, next = true), 4.5)
        assertEquals(listOf(1.0, 4.5, 4.5), result.targets.map { it.weightKg })
        assertEquals(listOf(30, 40, 60), result.targets.map { it.reps })
        assertEquals(item.targets.map { it.type }, result.targets.map { it.type })
        assertEquals(120, result.restSec)
        assertEquals(4, result.supersetId)
        val duration = result.changeTarget(SetEntry(TargetKind.DURATION, 1), 55.0)
        assertEquals(listOf(30, 55, 60), duration.targets.map { it.reps })
        assertEquals(result.targets.map { it.weightKg }, duration.targets.map { it.weightKg })
    }

    @Test fun singleWeightDoesNotCopyIntoSubsequentBlankTargets() {
        val result = RoutineExercise("leg_press", 3, 8).changeTarget(SetEntry(TargetKind.WEIGHT), 50.0)
        assertEquals(50.0, result.weightKg, 0.0)
        assertEquals(listOf(50.0, 0.0, 0.0), result.targets.map { it.weightKg })
    }

    @Test fun poundsDecimalCommaAndInvalidLoads() {
        assertEquals(45.359237, parsedLoad("100", true)!!, .0000001)
        assertEquals(1.5, parsedLoad("1,5", false)!!, 0.0)
        assertEquals("2.2", displayedWeight(1.0, true))
        assertNull(parsedLoad("NaN", false))
        assertNull(parsedLoad("-1", true))
        assertNull(parsedLoad("10000", false))
        assertNull(parsedLoad("", false))
    }

    @Test fun durationUsesMinutesAndSecondsAndRejectsOverflow() {
        assertEquals(90, durationDigits("130"))
        assertEquals(86400, durationDigits("144000"))
        assertNull(durationDigits("144001"))
        assertNull(durationDigits("60"))
        assertNull(durationDigits("0"))
        assertNull(durationDigits(""))
    }

    @Test fun timedWeightIsPreservedButNeverMultipliedBySeconds() {
        val session = StrengthSession(1, "Example", Instant.EPOCH, null, null, listOf(
            LoggedSet("plank", 0, 4.0, 45), LoggedSet("leg_press", 0, 60.0, 10),
        ))
        assertEquals(600.0, session.volumeKg, 0.0)
        assertEquals(4.0, session.sets.first().weightKg, 0.0)
        val live = LiveSession("Example", null, Instant.EPOCH, listOf(
            LiveExercise("plank", 45, 60, listOf(LiveSet(4.0, 45, done = true))),
            LiveExercise("leg_press", 10, 60, listOf(LiveSet(60.0, 10, done = true))),
        ))
        assertEquals(600.0, live.volumeKg, 0.0)
    }
}
