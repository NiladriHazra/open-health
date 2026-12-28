package dev.watchtracker.wear

import java.util.UUID

/** No queued commands. Only an exact acknowledgement can report a change on the phone. */
internal data class PhoneWorkoutStatus(
    val mode: String, val ticket: String, val exercise: String, val target: String, val restMs: Long,
    val sets: String, val receipt: String?,
    val closeToken: String? = null,
) {
    fun command(action: String): String? {
        val allowed = if (mode == "REST") action == "MORE" || action == "SKIP"
            else mode in setOf("START", "DONE", "LOG") && mode == action
        return if (allowed) "$action:$ticket" else null
    }

    companion object {
        fun parse(data: ByteArray, request: String): PhoneWorkoutStatus? = runCatching {
            require(data.size in 1..1024)
            if (request.startsWith("READ:")) {
                val (version, screen, token, body) = data.decodeToString(throwOnInvalidSequence = true).split('\t', limit = 4)
                require(version == "OWS2" && "READ:$screen" == request && screen != token)
                require(UUID.fromString(screen).toString() == screen && UUID.fromString(token).toString() == token)
                return@runCatching if (body == "WAIT") PhoneWorkoutStatus("WAIT", "", "", "", 0L, "", null, token)
                else requireNotNull(parse(body.toByteArray(), "READ")).copy(closeToken = token)
            }
            val parts = data.decodeToString(throwOnInvalidSequence = true).split('\t')
            require(parts.size == 8 && parts[0] == "OWS1" && parts[1] == request)
            val mode = parts[2]
            val ticket = parts[3]
            if (mode in setOf("START", "DONE", "LOG", "REST")) {
                require(UUID.fromString(ticket).toString() == ticket && request.substringAfter(':', "") != ticket)
                require(parts[4].isNotBlank() && parts[5].isNotBlank())
            } else require(mode in setOf("PAUSED", "EMPTY", "FINISH", "PHONE") && ticket.isEmpty())
            require(parts[4].length <= 80 && parts[5].length <= 120 && parts.none { it.any(Char::isISOControl) })
            val rest = parts[6].toLong()
            require(if (mode == "REST") rest in 1L..86_400_000L else rest == 0L)
            require(parts[7].matches(Regex("[0-9]{1,6}/[0-9]{1,6}")))
            val receipt = when (request.substringBefore(':')) {
                "READ" -> null
                "START" -> "Set started on phone"
                "DONE", "LOG" -> "Set logged on phone"
                "MORE" -> "15s added on phone"
                "SKIP" -> "Rest skipped on phone"
                else -> error("Unexpected action")
            }
            PhoneWorkoutStatus(mode, ticket, parts[4], parts[5], rest, parts[7], receipt)
        }.getOrNull()
    }
}

/** One acknowledgement per foreground screen. Never accept set tickets as close messages. */
internal class WatchCloseReceiver {
    var closed = false
        private set

    fun revoke() { closed = true }

    fun accept(
        sender: String, selected: String?, token: String?, data: ByteArray, ageMs: Long, foreground: Boolean,
    ): ByteArray? {
        if (closed || !foreground || sender != selected || token == null || ageMs !in 0L..15_000L ||
            !data.contentEquals("CLOSE:$token".toByteArray())) return null
        closed = true
        return "ACK:$token".toByteArray()
    }
}
