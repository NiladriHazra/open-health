package dev.watchtracker.data

import java.time.LocalDate
import java.time.ZoneId

/** A single elapsed-time deadline for the visible app. Wall time only selects the day. */
internal class HealthRefresh {
    private var completed: Long? = null
    private var day: LocalDate? = null
    private var zone: ZoneId? = null
    private var failures = 0
    private var retryAt = 0L
    var watchPending = false
    private var requested = false
    private var rebuild = false
    var checkAccess = true
    var blocked = false
        private set

    data class Request(val explicit: Boolean, val fullRead: Boolean)

    fun request(fullRead: Boolean = false) {
        requested = true
        rebuild = rebuild || fullRead
    }

    /** Consume only the request that started this pass. A later window or source change stays queued. */
    fun takeRequest(): Request = Request(requested, rebuild).also {
        requested = false
        rebuild = false
    }

    fun defer(request: Request) { rebuild = rebuild || request.fullRead }

    fun interrupted(request: Request) {
        if (request.explicit || request.fullRead) this.request(request.fullRead)
    }

    fun granted(scopeChanged: Boolean = false) {
        blocked = false
        if (scopeChanged) {
            // Stopping during this read must not leave a cleared screen on the old deadline.
            completed = null
            failures = 0
        }
    }

    fun denied() {
        blocked = true
        requested = false
        failures = 0
        completed = null
    }

    fun success(now: Long, today: LocalDate, currentZone: ZoneId) {
        completed = now
        day = today
        zone = currentZone
        failures = 0
        blocked = false
    }

    fun failed(now: Long, request: Request) {
        defer(request)
        blocked = false
        failures = (failures + 1).coerceAtMost(5)
        retryAt = now + (30_000L shl (failures - 1)).coerceAtMost(300_000L)
    }

    /** Retry delays apply to polls, watch bursts and resume alike. User changes still run immediately. */
    fun delayMs(now: Long, today: LocalDate, currentZone: ZoneId, resume: Boolean = false): Long {
        if (requested) return 0
        if (blocked) return Long.MAX_VALUE
        if (failures > 0) return (retryAt - now).coerceAtLeast(0)
        val last = completed ?: return 0
        if (today != day || currentZone != zone) return 0
        val interval = when {
            resume -> 20_000L
            watchPending -> 60_000L
            else -> 120_000L
        }
        return (last + interval - now).coerceAtLeast(0)
    }

    companion object {
        /** Count STARTED activity owners, including a brief overlap during recreation. */
        val foreground = java.util.concurrent.atomic.AtomicInteger()

        fun retryWorker(attempt: Int) = attempt < 2
    }
}
