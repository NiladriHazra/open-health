package dev.watchtracker.data.journal

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64

/** The user's own five-point rating, never a watch score or an input to the morning estimate. */
internal data class EnergyCheckIn(val at: Instant, val level: Int) {
    init { require(level in 1..5) }
}

/** An independent key in the private journal keeps the device-only profile separate from each
 * signed-in user. Do not feed the entries to Atom, cloud sync, or the habit correlation model. */
internal fun energyJournalKey(subject: String?): String {
    val owner = subject?.let {
        val id = MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
        Base64.getUrlEncoder().withoutPadding().encodeToString(id)
    } ?: "device"
    return "energy_checkins_$owner"
}

internal data class EnergyJournal(val entries: List<EnergyCheckIn> = emptyList()) {
    fun on(date: LocalDate, zone: ZoneId) = entries.filter { it.at.atZone(zone).toLocalDate() == date }

    fun without(date: LocalDate, zone: ZoneId) = EnergyJournal(entries.filterNot { it.at.atZone(zone).toLocalDate() == date })

    fun remove(entry: EnergyCheckIn) = EnergyJournal(entries - entry)

    /** Refuse a collision instead of silently overwriting another check-in at that minute. */
    fun save(entry: EnergyCheckIn, replacing: EnergyCheckIn?, now: Instant): EnergyJournal? {
        if (entry.at > now || replacing != null && replacing !in entries) return null
        val remaining = entries.filterNot { it == replacing }
        if (remaining.any { it.at == entry.at }) return null
        return EnergyJournal((remaining + entry).sortedBy { it.at })
    }

    fun encode(): Set<String> = entries.mapTo(linkedSetOf()) { "${it.at.epochSecond}:${it.level}" }

    companion object {
        fun decode(values: Set<String>): EnergyJournal {
            val records = values.mapNotNull { raw ->
                val seconds = raw.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
                val level = raw.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..5 } ?: return@mapNotNull null
                if (seconds !in 0L..253402300799L) return@mapNotNull null
                EnergyCheckIn(Instant.ofEpochSecond(seconds), level)
            }
            return EnergyJournal(records.sortedBy { it.at }.distinctBy { it.at })
        }
    }
}
