package dev.watchtracker.ui.workout

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class WatchSetControlTest {
    private var session = LiveSession("Private routine", null, Instant.EPOCH, listOf(
        LiveExercise("leg_press", 8, 90, listOf(LiveSet(40.0, 8), LiveSet(40.0, 8))),
    ))
    private val grant = WatchSetControl("selected", session.start)
    private var controls = WorkoutControls()
    private var now = 10_000L
    private var elapsed = 1_000L
    private var writes = 0
    private val screen = "00000000-0000-0000-0000-000000000009"
    private val read = "READ:$screen"

    private fun send(request: String = "READ", source: String = "selected", accept: Boolean = true) =
        grant.reply(source, request, session, controls, now, elapsed) { before, after ->
            assertSame(session, before)
            if (accept) {
                session = after
                writes++
            }
            accept
        }.split('\t')

    @Test fun reviewOnlyRefreshesTheClosingScreenAndNeverSendsExerciseDetails() {
        session = session.toggleDoneAt(0, 0, controls.copy(confirm = false), now)
        val frame = send(read)
        assertEquals(listOf("OWS2", screen), frame.take(2))
        val grantId = frame[2]
        val action = "MORE:${frame[6]}"
        assertNotEquals(grantId, frame[6])
        assertNull(grant.takeClose("selected", session, elapsed))
        session = session.requestFinishAt(now)
        assertNull(grant.takeClose("selected", session, elapsed))
        assertEquals(listOf("OFF"), send(action))
        assertEquals(listOf("OWS2", screen, grantId, "WAIT"), send(read))
        session = session.copy(confirmingFinish = false)
        assertNull(grant.takeClose("other", session, elapsed))
        assertNull(grant.takeClose("selected", session.copy(start = session.start.plusSeconds(3)), elapsed))
        assertEquals(grantId, grant.takeClose("selected", session, elapsed))
        assertNull(grant.takeClose("selected", session, elapsed))
        assertEquals(listOf("OWS2", screen, grantId, "WAIT"), send(read))
        assertEquals(listOf("OFF"), send(action))
        assertTrue(grant.acknowledge("ACK:$grantId".toByteArray(), elapsed))
        assertFalse(grant.acknowledge("ACK:$grantId".toByteArray(), elapsed))
        assertEquals(listOf("OFF"), send(read))
        assertEquals(0, writes)
    }

    @Test fun onlyAnExactPendingReceiptCounts() {
        session = session.toggleDoneAt(0, 0, controls.copy(confirm = false), now)
        val grantId = send(read)[2]
        assertFalse(grant.acknowledge("ACK:$grantId".toByteArray(), elapsed))
        session = session.reviewAt(now)
        assertEquals(grantId, grant.takeClose("selected", session, elapsed))
        assertFalse(grant.acknowledge("ACK:$grantId ".toByteArray(), elapsed))
        assertFalse(grant.acknowledge("ACK:$grantId".toByteArray(), elapsed))
    }

    @Test fun legacyReadOrOpeningDuringReviewDoesNotAuthorizeAClose() {
        session = session.toggleDoneAt(0, 0, controls.copy(confirm = false), now)
        send()
        session = session.reviewAt(now)
        assertEquals(listOf("OFF"), send(read))
        assertNull(grant.takeClose("selected", session, elapsed))
        assertFalse(grant.canClose(elapsed))
    }

    @Test fun expiredOrRecreatedScreenRevokesTheChannel() {
        assertEquals(listOf("OFF"), send("READ:bad"))
        send(read)
        assertTrue(grant.canClose(elapsed))
        assertFalse(grant.canClose(elapsed + 15_001L))
        assertEquals(listOf("REVOKED"), send("READ:${screen.dropLast(1)}7"))
        assertFalse(grant.canClose(elapsed))
        assertEquals(listOf("OFF"), send(read))
    }

    @Test fun startAndLogUseThePhoneRecorderAndCountOnlyElapsedRest() {
        val frame = send()
        val start = frame[3]
        assertEquals(listOf("OWS1", "READ", "START", start, "Leg Press", "Set 1/2 · 8 reps · 40 kg", "0", "0/2"), frame)
        val started = send("START:$start")
        assertEquals("START:$start", started[1])
        assertEquals("DONE", started[2])
        now += 5_000L
        val command = "DONE:${started[3]}"
        val rest = send(command)
        assertEquals(command, rest[1])
        assertEquals("REST", rest[2])
        assertEquals("90000", rest[6])
        assertEquals("1/2", rest[7])
        assertEquals(listOf("STALE"), send(command))
        now += 3_000L
        val extended = send("MORE:${rest[3]}")
        assertEquals("102000", extended[6])
        val next = send("SKIP:${extended[3]}")
        assertEquals("START", next[2])
        assertEquals("Set 2/2 · 8 reps · 40 kg", next[5])
        assertNull(session.restEndMs)
        assertEquals(3, session.exercises.first().sets.first().timedRestSec)
        assertEquals(4, writes)
    }

    @Test fun noConfirmationAndTimedSetsFollowPhoneSettingsAndDoNotFinishTheSession() {
        controls = WorkoutControls(confirm = false)
        session = session.copy(exercises = listOf(LiveExercise("plank", 30, 0, listOf(LiveSet(0.0, 30)))))
        val frame = send()
        assertEquals("LOG", frame[2])
        assertEquals("Set 1/1 · 30s", frame[5])
        val last = send("LOG:${frame[3]}")
        assertEquals("FINISH", last[2])
        assertTrue(last[3].isEmpty())
        assertNull(session.reviewAtMs)
        assertEquals(1, writes)
    }

    @Test fun actionRequiresMatchingNodeAndAnUnchangedSnapshotWithOneShortLivedTicket() {
        val first = "START:${send()[3]}"
        assertEquals(listOf("OFF"), send(source = "other"))
        assertEquals(listOf("OFF"), send(first, source = "other"))
        val newer = "START:${send()[3]}"
        assertEquals(listOf("STALE"), send(first))
        session = session.copy(name = "Edited")
        assertEquals(listOf("STALE"), send(newer))
        val expired = "START:${send()[3]}"
        elapsed += 15_001L
        assertEquals(listOf("STALE"), send(expired))
        val outdated = "START:${send()[3]}"
        controls = controls.copy(confirm = false)
        assertEquals(listOf("STALE"), send(outdated))
        val rejected = "LOG:${send()[3]}"
        assertEquals(listOf("STALE"), send(rejected, accept = false))
        assertEquals(listOf("STALE"), send(rejected))
        assertEquals(0, writes)
    }

    @Test fun cannotSkipConfirmationOrChangeAnExpiredRest() {
        assertEquals(listOf("STALE"), send("LOG:${send()[3]}"))
        session = session.toggleDoneAt(0, 0, controls.copy(confirm = false), now)
        val more = "MORE:${send()[3]}"
        now = requireNotNull(session.restEndMs)
        assertEquals(listOf("STALE"), send(more))
        assertEquals(0, writes)
    }

    @Test fun aNewGrantForTheSameWatchRejectsAnOldTicketAndSupersetsStayInRoundOrder() {
        controls = WorkoutControls(confirm = false)
        val press = session.exercises.first().copy(supersetId = 1)
        session = session.copy(exercises = listOf(press, press.copy(exerciseId = "dumbbell_bench_press")))
        val command = "LOG:${send()[3]}"
        val replacement = WatchSetControl("selected", session.start)
        assertEquals("STALE", replacement.reply("selected", command, session, controls, now, elapsed) { _, _ ->
            error("A previous authorization must never write")
        })
        val paired = send(command)
        assertEquals("LOG", paired[2])
        assertEquals(1 to 0, session.nextSet())
        val rest = send("LOG:${paired[3]}")
        assertEquals("REST", rest[2])
        assertEquals(0 to 1, session.nextSet())
        assertEquals("Leg Press", rest[4])
        assertEquals(2, writes)
    }

    @Test fun pauseReviewAndReplacementCannotReceiveCommands() {
        val command = "START:${send()[3]}"
        session = session.pauseAt(now)
        assertEquals(listOf("STALE"), send(command))
        val paused = send()
        assertEquals("PAUSED", paused[2])
        assertTrue(paused[3].isEmpty())
        session = session.copy(confirmingFinish = true)
        assertEquals(listOf("OFF"), send())
        session = session.copy(confirmingFinish = false, reviewAtMs = now)
        assertEquals(listOf("OFF"), send())
        session = session.copy(reviewAtMs = null, start = session.start.plusSeconds(60))
        assertEquals(listOf("OFF"), send())
        assertEquals(0, writes)
    }
}
