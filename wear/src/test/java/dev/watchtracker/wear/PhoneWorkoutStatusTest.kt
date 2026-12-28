package dev.watchtracker.wear

import org.junit.Assert.*
import org.junit.Test

class PhoneWorkoutStatusTest {
    private val id = "00000000-0000-0000-0000-000000000001"
    private val next = "00000000-0000-0000-0000-000000000002"
    private val initial = "OWS1\tREAD\tSTART\t$id\tLeg Press\tSet 1/2 · 8 reps · 40 kg\t0\t0/2"
    private fun parse(frame: String, request: String = "READ") = PhoneWorkoutStatus.parse(frame.toByteArray(), request)

    @Test fun closeBindsToTheForegroundPhoneAndGrantAndCanOnlyBeAcknowledgedOnce() {
        val screen = "00000000-0000-0000-0000-000000000003"
        val frame = "OWS2\t$screen\t$next\t$initial"
        val status = requireNotNull(parse(frame, "READ:$screen"))
        assertEquals(next, status.closeToken)
        assertEquals("START:$id", status.command("START"))
        assertNull(parse(frame, "READ:$id"))
        val wait = requireNotNull(parse("OWS2\t$screen\t$next\tWAIT", "READ:$screen"))
        assertEquals("WAIT", wait.mode)
        assertTrue(wait.exercise.isEmpty() && wait.sets.isEmpty())
        assertNull(wait.command("START"))
        val receiver = WatchCloseReceiver()
        fun accept(sender: String = "phone", data: String = "CLOSE:$next", age: Long = 25, live: Boolean = true) =
            receiver.accept(sender, "phone", wait.closeToken, data.toByteArray(), age, live)?.decodeToString()
        assertNull(accept(sender = "other"))
        assertNull(accept(data = "CLOSE:$id"))
        assertNull(accept(data = "CLOSE:$next\textra"))
        assertNull(accept(live = false))
        assertNull(accept(age = 15_001))
        assertEquals("ACK:$next", accept())
        assertTrue(receiver.closed)
        assertNull(accept())
    }

    @Test fun outboundCommandsCannotBecomeReceiptsAfterPause() {
        val receiver = WatchCloseReceiver()
        receiver.revoke()
        assertNull(receiver.accept("phone", "phone", next, "CLOSE:$next".toByteArray(), 1L, true))
        assertNull(parse(initial)?.closeToken)
    }

    @Test fun phoneSnapshotOnlyEnablesTheOfferedAction() {
        val status = requireNotNull(parse(initial))
        assertEquals("START:$id", status.command("START"))
        assertNull(status.receipt)
        assertNull(status.command("DONE"))
        assertNull(status.command("LOG"))
        assertNull(status.command("SKIP"))
    }

    @Test fun receiptRequiresAnExactAckAndFreshTicket() {
        val request = "DONE:$id"
        val rest = "OWS1\t$request\tREST\t$next\tLeg Press\tSet 2/2 · 8 reps · 40 kg\t90000\t1/2"
        val status = requireNotNull(parse(rest, request))
        assertEquals("Set logged on phone", status.receipt)
        assertEquals(90_000L, status.restMs)
        assertEquals("SKIP:$next", status.command("SKIP"))
        assertEquals("MORE:$next", status.command("MORE"))
        assertNull(status.command("DONE"))
        assertNull(parse(rest))
        assertNull(parse(rest, "LOG:$id"))
        assertNull(parse(rest, "DONE:$next"))
        assertNull(parse(rest.replace(next, id), request))
        assertNull(parse(rest.replace("90000", "0"), request))
    }

    @Test fun disabledAndMalformedRepliesNeverOfferACommand() {
        for (mode in listOf("PAUSED", "FINISH", "EMPTY", "PHONE")) {
            val status = requireNotNull(parse("OWS1\tREAD\t$mode\t\t\t\t0\t0/2"))
            assertNull(status.command("START"))
            assertNull(status.command("MORE"))
            assertNull(status.command(mode))
        }
        for (frame in listOf("OFF", "STALE", initial + "\textra", initial.replace(id, ""),
            initial.replace("START", "PAUSED"), initial.replace("START", "DELETE"),
            initial.replace("Leg Press", "Leg\nPress"), initial.replace("0/2", "wrong"))) {
            assertNull(parse(frame))
        }
    }
}
