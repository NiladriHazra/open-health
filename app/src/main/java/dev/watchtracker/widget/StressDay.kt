package dev.watchtracker.widget

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import java.time.Instant
import java.time.ZoneId

/** The data source aggregates quarter hours. A missing bucket always breaks the line. */
internal fun stressRuns(line: List<StressDot>): List<List<StressDot>> {
    val runs = mutableListOf<MutableList<StressDot>>()
    val points = line.filter { it.minute in 0..1439 && it.level in 0.0..3.0 }.sortedBy { it.minute }
    for (point in points) {
        val previous = runs.lastOrNull()?.lastOrNull()
        if (previous == null || point.minute - previous.minute > 15) runs.add(mutableListOf())
        runs.last().add(point)
    }
    return runs
}

/** Use the same wall-clock minutes as the 15-minute stress buckets, including DST changes. */
internal fun sleepToday(snap: WidgetSnapshot, zone: ZoneId): Pair<Int, Int>? {
    val start = snap.sleepStartMillis ?: return null
    val end = snap.sleepEndMillis ?: return null
    if (end <= start) return null
    fun minute(time: Long): Int {
        val local = Instant.ofEpochMilli(time).atZone(zone)
        return when {
            local.toLocalDate() < snap.date -> 0
            local.toLocalDate() > snap.date -> 1440
            else -> local.hour * 60 + local.minute
        }
    }
    val from = minute(start)
    val until = minute(end)
    return if (from < until) from to until else null
}

internal fun stressDay(k: Ink, snap: WidgetSnapshot?, time: String?): Bitmap {
    val level = snap?.stressNow?.takeIf { it in 0.0..3.0 }
    val left = k.pad
    val right = k.w - k.pad - 16f
    val top = k.pad + 25f
    val end = k.h - k.pad - 15f
    val width = right - left
    val height = end - top
    val bar = k.pad + 12f
    k.text("Stress", left, bar, 15f, k.primary, k.heading)
    val caption = if (level != null) listOfNotNull(WidgetArt.fmt1(level), time).joinToString(" · ") else "No readings"
    k.text(caption, k.w - k.pad, bar, 13f, if (level == null) k.secondary else k.primary,
        k.body, Ink.Align.RIGHT, width - 52f)
    fun x(minute: Int) = left + width * minute / 1440
    val lines = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.track; strokeWidth = .8f }
    val hours = if (width < 200f) listOf(0, 12, 24) else listOf(0, 6, 12, 18, 24)
    val is24 = android.text.format.DateFormat.is24HourFormat(k.context)
    hours.forEach { hour ->
        val mark = x(hour * 60)
        k.c.drawLine(mark, top, mark, end, lines)
        val label = when {
            is24 -> if (hour < 10) "0$hour:00" else "$hour:00"
            hour == 12 -> "12pm"
            hour == 0 || hour == 24 -> "12am"
            hour < 12 -> "${hour}am"
            else -> "${hour - 12}pm"
        }
        val align = when (hour) { 0 -> Ink.Align.LEFT; 24 -> Ink.Align.RIGHT; else -> Ink.Align.CENTER }
        k.text(label, mark, end + 14f, 10.5f, k.secondary, k.body, align)
    }
    for (n in 0..3) {
        val y = end - height * n / 3
        k.c.drawLine(left, y, right, y, lines)
        k.text(n.toString(), k.w - k.pad, y + 3.5f, 10f, k.secondary, k.body, Ink.Align.RIGHT)
    }
    if (snap == null) return k.bitmap
    sleepToday(snap, ZoneId.systemDefault())?.let { (from, until) ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, top, 0f, end, 0x396F7FF6, 0x0B6F7FF6, Shader.TileMode.CLAMP)
        }
        k.c.drawRect(x(from), top, x(until), end, paint)
        paint.shader = null
        paint.color = WidgetColors.SLEEP[1]
        k.c.drawRect(x(from), top, x(until), top + 2f, paint)
        if (x(until) - x(from) >= 38f) {
            k.text("Sleep", (x(from) + x(until)) / 2, top + 15f, 10f, k.secondary, k.body, Ink.Align.CENTER)
        }
    }
    for (point in snap.stressLine) if (point.activity && point.minute in 0..1439) {
        val a = x(point.minute)
        val b = x((point.minute + 15).coerceAtMost(1440))
        k.c.drawRect(a, top, b, end, Paint().apply { color = 0x18FF9A3D })
        k.c.drawRect(a, top, b, top + 2f, Paint().apply { color = WidgetColors.STRAIN[1] })
    }
    DailyWidgetArt.line(k, snap, left, top, width, height, fullDay = true)
    return k.bitmap
}
