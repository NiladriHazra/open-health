package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.SetType
import java.time.Instant
import java.util.UUID

/**
 * One in-memory grant per selected watch and workout. A command identifies the exact
 * snapshot that was shown, never arbitrary exercise indices or values supplied by a device.
 * Calls are serialized on the same main thread as the phone recorder.
 */
internal class WatchSetControl(private val node: String, private val start: Instant) {
    private class Ticket(
        val session: LiveSession, val controls: WorkoutControls, val mode: String,
        val issued: Long, val id: String = UUID.randomUUID().toString(),
    )
    private var ticket: Ticket? = null
    // The screen nonce identifies one foreground Wear composition. The independent
    // grant nonce identifies one phone workout and cannot authorize a set action.
    private val grant = UUID.randomUUID().toString()
    private var screen: String? = null
    private var seenAt = 0L
    private var closing = false
    private var closed = false

    private fun fresh(elapsed: Long) = elapsed - seenAt in 0L..15_000L

    fun canClose(elapsed: Long) = !closing && !closed && screen != null && fresh(elapsed)

    fun takeClose(source: String, saved: LiveSession, elapsed: Long): String? {
        if (!canClose(elapsed) || source != node || saved.start != start || saved.reviewAtMs == null ||
            saved.confirmingFinish || saved.doneSets == 0) return null
        closing = true
        ticket = null
        return grant
    }

    fun acknowledge(reply: ByteArray, elapsed: Long): Boolean {
        if (!closing || closed) return false
        closed = true
        return fresh(elapsed) && reply.contentEquals("ACK:$grant".toByteArray())
    }

    fun reply(
        source: String, request: String, session: LiveSession?, controls: WorkoutControls,
        now: Long, elapsed: Long, apply: (LiveSession, LiveSession) -> Boolean,
    ): String {
        if (closed || source != node || session == null || session.start != start) return "OFF"
        val reviewing = session.reviewAtMs != null || session.confirmingFinish
        // A poll racing the close must not tear down the watch's receipt listener.
        // Keep the original lease deadline and never mint a new action ticket.
        if (closing) return if (reviewing && request == "READ:$screen" && fresh(elapsed)) {
            "OWS2\t$screen\t$grant\tWAIT"
        } else "OFF"
        if (reviewing) ticket = null
        if (request.startsWith("READ:")) {
            val nonce = request.removePrefix("READ:")
            if (runCatching { UUID.fromString(nonce).toString() }.getOrNull() != nonce) return "OFF"
            if (screen != null && (screen != nonce || !fresh(elapsed))) {
                ticket = null
                closed = true
                return "REVOKED"
            }
            if (reviewing && screen == null) return "OFF"
            screen = nonce
            seenAt = elapsed
            val body = if (reviewing) "WAIT" else snapshot(session, controls, now, elapsed, "READ")
            return "OWS2\t$nonce\t$grant\t$body"
        }
        if (reviewing || (screen != null && request == "READ")) return "OFF"
        if (request == "READ") return snapshot(session, controls, now, elapsed, "READ")
        val previous = ticket ?: return "STALE"
        val action = request.substringBefore(':')
        if (request != "$action:${previous.id}" || action !in setOf("START", "DONE", "LOG", "SKIP", "MORE")) return "STALE"
        ticket = null
        if (previous.session !== session || previous.controls !== controls || elapsed - previous.issued !in 0L..15_000L ||
            previous.mode != mode(session, controls, now)) return "STALE"
        val allowed = if (previous.mode == "REST") action == "SKIP" || action == "MORE" else action == previous.mode
        if (!allowed) return "STALE"
        val changed = when (action) {
            "START" -> session.startNextSetAt(now)
            "DONE", "LOG" -> {
                val next = session.nextSet() ?: return "STALE"
                session.toggleDoneAt(next.first, next.second, controls, now)
            }
            "SKIP" -> session.finishRestAt(now)
            "MORE" -> session.copy(restEndMs = requireNotNull(session.restEndMs) + 15_000L)
            else -> return "STALE"
        }
        if (changed === session || !apply(session, changed)) return "STALE"
        if (screen != null) seenAt = elapsed
        return snapshot(changed, controls, now, elapsed, request)
    }

    private fun mode(session: LiveSession, controls: WorkoutControls, now: Long): String {
        if (session.paused) return "PAUSED"
        val next = session.nextSet() ?: return if (session.doneSets == 0) "EMPTY" else "FINISH"
        if ((session.restEndMs ?: 0L) > now) return "REST"
        val set = session.exercises[next.first].sets[next.second]
        return when {
            set.startedAtActiveMs != null -> "DONE"
            controls.confirm -> "START"
            else -> "LOG"
        }
    }

    private fun snapshot(session: LiveSession, controls: WorkoutControls, now: Long, elapsed: Long, ack: String): String {
        val mode = mode(session, controls, now)
        val next = session.nextSet()
        val row = next?.let { session.exercises[it.first] }
        val exercise = row?.let { ExerciseLibrary.find(it.exerciseId) }
        val current = if (next == null || row == null || exercise == null || session.paused) null
            else Ticket(session, controls, mode, elapsed)
        ticket = current
        val name = exercise?.name?.filterNot { it.isISOControl() }?.take(80).orEmpty()
        val target = if (next == null || row == null || exercise == null) "" else {
            val set = row.sets[next.second]
            val unit = if (exercise.measure == Measure.SECONDS) "s" else " reps"
            val load = if (set.weightKg > 0) " · ${set.weightKg.toString().removeSuffix(".0")} kg" else ""
            val type = if (set.type == SetType.NORMAL) "Set" else set.type.label
            "$type ${next.second + 1}/${row.sets.size} · ${set.reps}$unit$load"
        }
        val remaining = if (mode == "REST") requireNotNull(session.restEndMs) - now else 0L
        val status = if (!session.paused && row != null && exercise == null) "PHONE" else mode
        return listOf("OWS1", ack, status, current?.id.orEmpty(), name, target, remaining.toString(),
            "${session.doneSets}/${session.totalSets}").joinToString("\t")
    }
}
