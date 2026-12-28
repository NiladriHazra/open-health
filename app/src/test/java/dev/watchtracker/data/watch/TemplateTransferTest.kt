package dev.watchtracker.data.watch

import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.SetTarget
import dev.watchtracker.domain.workout.SetType
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

class TemplateTransferTest {
    private val id = UUID(0L, 1L)
    private val plank = RoutineExercise("plank", 2, 30, 45, 2.5, 2, listOf(SetTarget(0.0, 15, SetType.WARM_UP)))
    private val routine = Routine(7L, "Core", listOf(plank), "Personal note")

    @Test fun v2CarriesSetRestAndInheritsExerciseDefault() {
        val timed = plank.copy(targets = listOf(plank.target(0).copy(restSec = 300)))
        val fixture = "00044f575432002430303030303030302d303030302d303030302d303030302d303030303030303030303031000000010004436f7265000000010005506c616e6b010000002d00000002000000020000000f000000000000000000075761726d2d75700000012c0000001e400400000000000000064e6f726d616c0000002d"
        assertArrayEquals(fixture.chunked(2).map { it.toInt(16).toByte() }.toByteArray(),
            TemplateTransfer.encode(id, listOf(routine.copy(exercises = listOf(timed)))))
    }

    @Test fun v1MatchesWatchFixtureAndOmitsNotes() {
        val fixture = "00044f575431002430303030303030302d303030302d303030302d303030302d303030303030303030303031000000010004436f7265000000010005506c616e6b010000002d00000002000000020000000f000000000000000000075761726d2d75700000001e400400000000000000064e6f726d616c"
        assertArrayEquals(fixture.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), TemplateTransfer.encode(id, listOf(routine)))
        assertEquals(48, TemplateTransfer.encode(id, emptyList()).size)
    }

    @Test fun completionRequiresMatchingNodeTransferAndCount() = runBlocking {
        val receipt = "$id:1".toByteArray()
        withTimeout(2000) {
            TemplateTransfer.confirmedTransfer("watch", id, 1) {
                assertFalse(TemplateTransfer.acknowledge("other", receipt))
                assertFalse(TemplateTransfer.acknowledge("watch", "$id:2".toByteArray()))
                assertFalse(TemplateTransfer.acknowledge("watch", "${UUID(0L, 2L)}:1".toByteArray()))
                assertTrue(TemplateTransfer.acknowledge("watch", receipt))
                assertFalse(TemplateTransfer.acknowledge("watch", receipt))
            }
        }
        assertFalse(TemplateTransfer.acknowledge("watch", receipt))
    }

    @Test fun failureReceiptsResolveOnlyTheMatchingTransferAndCannotTurnIntoSuccess() = runBlocking {
        for ((reason, outcome) in listOf(
            "invalid" to TemplateTransfer.Receipt.INVALID,
            "storage" to TemplateTransfer.Receipt.STORAGE,
        )) {
            val result = withTimeout(2000) {
                TemplateTransfer.confirmedTransfer("watch", id, 100) {
                    val reply = "$id:100:$reason".toByteArray()
                    assertFalse(TemplateTransfer.acknowledge("other", reply))
                    assertFalse(TemplateTransfer.acknowledge("watch", "$id:0:$reason".toByteArray()))
                    assertFalse(TemplateTransfer.acknowledge("watch", "$id:100:unknown".toByteArray()))
                    assertTrue(TemplateTransfer.acknowledge("watch", reply))
                    assertFalse(TemplateTransfer.acknowledge("watch", "$id:100".toByteArray()))
                }
            }
            assertEquals(outcome, result)
        }
    }

    @Test fun timeoutDiscardsLateRepliesAndPermitsRetry() = runBlocking {
        val receipt = "$id:0".toByteArray()
        assertNull(withTimeoutOrNull(50) { TemplateTransfer.confirmedTransfer("watch", id, 0) {} })
        assertFalse(TemplateTransfer.acknowledge("watch", receipt))
        val result = withTimeout(2000) {
            TemplateTransfer.confirmedTransfer("watch", id, 0) {
                assertTrue(TemplateTransfer.acknowledge("watch", receipt))
            }
        }
        assertEquals(TemplateTransfer.Receipt.SAVED, result)
    }

    @Test fun rejectsIncompleteSnapshotsAndBadTargets() {
        for (exercises in listOf(
            emptyList(), listOf(plank.copy(exerciseId = "unknown")), listOf(plank.copy(weightKg = Double.NaN)),
            listOf(plank.copy(sets = Int.MAX_VALUE)), List(100) { plank.copy(sets = 100) },
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                TemplateTransfer.encode(id, listOf(routine.copy(exercises = exercises)))
            }
        }
    }
}
