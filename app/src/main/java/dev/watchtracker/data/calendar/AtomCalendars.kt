package dev.watchtracker.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import java.security.MessageDigest
import java.time.*

internal data class DeviceCalendar(val key: String, val name: String, val color: Int, val google: Boolean)
internal data class BusyTime(val start: Instant, val end: Instant, val allDay: Boolean = false)
internal data class OpenTime(val start: LocalTime, val end: LocalTime)

/** All-day instances use calendar dates at UTC midnight, including outside the device's time zone. */
internal fun freeTimes(day: LocalDate, zone: ZoneId, now: Instant, busy: List<BusyTime>): List<OpenTime> {
    val local = now.atZone(zone)
    if (day < local.toLocalDate()) return emptyList()
    val startMinute = if (day > local.toLocalDate()) 480 else {
        val minute = local.hour * 60 + local.minute + if (local.second != 0 || local.nano != 0) 1 else 0
        maxOf(480, ((minute + 14) / 15) * 15)
    }
    if (startMinute >= 21 * 60) return emptyList()
    val start = day.atStartOfDay().plusMinutes(startMinute.toLong()).atZone(zone).toInstant()
    val finish = day.atTime(21, 0).atZone(zone).toInstant()
    var cursor = start
    val result = mutableListOf<OpenTime>()
    fun offer(end: Instant) {
        val from = cursor.atZone(zone).toLocalTime()
        val to = end.atZone(zone).toLocalTime()
        val rounded = from.withSecond(0).withNano(0).let { if (it < from) it.plusMinutes(1) else it }
        val until = to.withSecond(0).withNano(0)
        if (Duration.between(rounded, until).toMinutes() >= 30) result += OpenTime(rounded, until)
    }
    if (busy.any { block ->
            block.allDay && day >= block.start.atZone(ZoneOffset.UTC).toLocalDate() &&
                day < block.end.atZone(ZoneOffset.UTC).toLocalDate()
        }) return emptyList()
    for (block in busy.sortedBy { it.start }) {
        if (block.allDay || block.start >= block.end) continue
        if (block.end <= cursor || block.start >= finish) continue
        if (block.start > cursor) offer(block.start)
        cursor = block.end
        if (cursor >= finish) break
    }
    if (cursor < finish) offer(finish)
    return result
}

internal fun calendarKey(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

/** Query the system provider only after a tap. No credentials, event titles, descriptions or attendee data. */
internal class AtomCalendars(context: Context) {
    private val app = context.applicationContext
    fun allowed() = app.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun calendars(): Map<Long, DeviceCalendar> {
        if (!allowed()) throw SecurityException()
        val result = linkedMapOf<Long, DeviceCalendar>()
        val projection = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_COLOR,
            Calendars.ACCOUNT_TYPE)
        val rows = app.contentResolver.query(Calendars.CONTENT_URI, projection, "${Calendars.VISIBLE}=1", null, null)
            ?: throw IllegalStateException("Calendar provider unavailable")
        rows.use {
            while (it.moveToNext()) {
                val id = it.getLong(0)
                val name = it.getString(1).orEmpty().trim()
                val provider = it.getString(3).orEmpty()
                val title = name.takeUnless { value -> value.isBlank() || '@' in value } ?: "Calendar ${result.size + 1}"
                result[id] = DeviceCalendar(calendarKey("$provider:$id:$name"), title, it.getInt(2), provider == "com.google")
            }
        }
        return result
    }

    fun available() = calendars().values.toList()

    fun busy(selected: Set<String>, day: LocalDate, zone: ZoneId): List<BusyTime> {
        require(selected.isNotEmpty())
        val ids = calendars().filterValues { it.key in selected }.keys
        if (ids.size != selected.size) throw MissingCalendar()
        val uri = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uri, day.atStartOfDay(zone).toInstant().toEpochMilli())
        ContentUris.appendId(uri, day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        val projection = arrayOf(Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.AVAILABILITY,
            Instances.STATUS, Instances.CALENDAR_ID)
        val condition = "${Instances.CALENDAR_ID} IN (${ids.joinToString(",") { "?" }})"
        val rows = app.contentResolver.query(uri.build(), projection, condition, ids.map { it.toString() }.toTypedArray(), null)
            ?: throw IllegalStateException("Calendar provider unavailable")
        val result = mutableListOf<BusyTime>()
        rows.use {
            while (it.moveToNext()) {
                if (it.getLong(5) !in ids || it.getInt(3) == Events.AVAILABILITY_FREE ||
                    it.getInt(4) == Events.STATUS_CANCELED) continue
                result += BusyTime(Instant.ofEpochMilli(it.getLong(0)), Instant.ofEpochMilli(it.getLong(1)), it.getInt(2) != 0)
            }
        }
        return result
    }
}

internal class MissingCalendar : IllegalStateException()
