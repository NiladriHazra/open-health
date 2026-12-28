package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import dev.watchtracker.R
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeStore
import dev.watchtracker.data.meds.Dose
import dev.watchtracker.data.meds.DoseState
import dev.watchtracker.data.meds.MedReminders
import dev.watchtracker.data.meds.MedicineStore
import dev.watchtracker.domain.AiPlan
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** Drawing for the sleep, stress, activity, Atom, quick log and medicine widgets. */
object DailyWidgetArt {
    private fun clock(context: Context, t: LocalTime): String =
        if (android.text.format.DateFormat.is24HourFormat(context)) t.format(DateTimeFormatter.ofPattern("HH:mm"))
        else t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

    private fun clock(context: Context, millis: Long): String = clock(context, Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime())

    private fun short(minutes: Long): String = if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"

    // Sleep -----------------------------------------------------------------------------------

    private val stageOrder = listOf("DEEP" to "Deep", "REM" to "REM", "LIGHT" to "Light", "SLEEPING" to "Asleep", "AWAKE" to "Awake")

    private fun stageColor(stage: String) = when (stage) {
        "DEEP" -> WidgetColors.DEEP
        "REM" -> WidgetColors.REM
        "AWAKE" -> WidgetColors.AWAKE
        "SLEEPING" -> WidgetColors.SLEEP[1]
        else -> WidgetColors.LIGHT
    }

    /** Last night: time asleep, the window, and the stages as a bar (or a hypnogram when there's room). */
    fun sleep(context: Context, wDp: Float, hDp: Float, snap: WidgetSnapshot, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val accent = WidgetColors.SLEEP[1]
        val minutes = snap.sleepMinutes
            ?: return k.calm("Sleep", Tints.sleep, "Shows after a night with your watch on")
        val status = snap.sleepPerformance?.let(Statuses::sleep)
        val window = if (snap.sleepStartMillis != null && snap.sleepEndMillis != null) "${clock(context, snap.sleepStartMillis)} – ${clock(context, snap.sleepEndMillis)}" else null
        val stages = stageOrder.mapNotNull { (key, name) -> snap.stageMinutes[key]?.takeIf { it > 0 }?.let { Triple(key, name, it) } }
        val staged = stages.any { it.first != "SLEEPING" }
        val maxW = k.w - k.pad * 2
        if (k.h < 124f) {
            k.header("Sleep", Tints.sleep, status)
            val by = k.h - k.pad - 5f
            val vy = by - 10f
            val vw = k.reading(WidgetArt.duration(minutes), k.pad, vy, 24f, maxWidth = maxW * 0.5f)
            window?.let { k.text(it, k.w - k.pad, vy, 12f, k.tertiary, align = Ink.Align.RIGHT, maxWidth = maxW - vw - 10f) }
            if (staged) stageBar(k, k.pad, by, maxW, 5f, stages)
            return k.bitmap
        }
        k.header("Sleep", Tints.sleep, status)
        val valueY = k.top + 30f
        k.reading(WidgetArt.duration(minutes), k.pad, valueY, 32f, maxWidth = maxW)
        val need = snap.sleepNeedMinutes?.takeIf { k.w >= 240f }?.let { " · need ${short(it)}" }.orEmpty()
        window?.let { k.text(it + need, k.pad, valueY + 19f, 12f, k.secondary, maxWidth = maxW) }
        if (!staged) return k.bitmap
        val areaTop = valueY + 19f + 14f
        val areaBottom = k.h - k.pad
        val legendCols = when {
            maxW >= 284f -> 4
            maxW >= 142f -> 2
            else -> 1
        }
        val shownStages = stages.filter { it.first != "SLEEPING" }
        val legendRows = (shownStages.size + legendCols - 1) / legendCols
        val legendH = legendRows * 16f
        val hypno = snap.hypnogram.isNotEmpty() && k.w >= 240f && areaBottom - areaTop - legendH >= 46f
        val legendTop = areaBottom - legendH
        if (hypno) {
            hypnogram(k, snap, k.pad, areaTop, maxW, legendTop - areaTop - 8f)
        } else {
            val barTop = if (areaBottom - areaTop >= legendH + 18f) legendTop - 16f else areaBottom - 7f
            stageBar(k, k.pad, barTop, maxW, 7f, stages)
            if (barTop + 7f > legendTop) return k.bitmap
        }
        val colW = maxW / legendCols
        shownStages.forEachIndexed { i, (key, name, mins) ->
            val x = k.pad + (i % legendCols) * colW
            val y = legendTop + (i / legendCols) * 16f + 11f
            k.c.drawCircle(x + 3.5f, y - 3.8f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stageColor(key) })
            // Keep the full duration visible, even when the launcher narrows a column.
            val clockValue = "${mins / 60}:${(mins % 60).toString().padStart(2, '0')}"
            val value = if (mins < 60 || colW >= 94f) short(mins) else clockValue
            val valueW = k.measure(value, 11f, k.heading)
            val labelW = colW - 11f - 4f - valueW - 3f
            val labelSize = if (k.measure(name, 11f) <= labelW) 11f else 10f
            k.text(name, x + 11f, y, labelSize, k.tertiary, maxWidth = labelW)
            k.text(value, x + colW - 4f, y, 11f, k.primary, k.heading, align = Ink.Align.RIGHT, maxWidth = colW - 15f)
        }
        return k.bitmap
    }

    private fun stageBar(k: Ink, left: Float, top: Float, width: Float, height: Float, stages: List<Triple<String, String, Long>>) {
        val total = stages.sumOf { it.third }.toFloat().coerceAtLeast(1f)
        val r = height / 2
        val clip = Path().apply { addRoundRect(RectF(left, top, left + width, top + height), r, r, Path.Direction.CW) }
        if (k.clear) k.c.drawRoundRect(RectF(left, top, left + width, top + height), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000; glow(k, 2.5f, 0.6f, 0x59000000) })
        k.c.save()
        k.c.clipPath(clip)
        var x = left
        val gap = 1.5f
        stages.forEach { (key, _, mins) ->
            val segW = width * mins / total
            k.c.drawRect(x, top, x + segW - gap, top + height, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stageColor(key) })
            x += segW
        }
        k.c.restore()
    }

    /** Four lanes, awake at the top and deep at the bottom, each stretch a rounded bar in its stage colour. */
    private fun hypnogram(k: Ink, snap: WidgetSnapshot, left: Float, top: Float, width: Float, height: Float) {
        val blocks = snap.hypnogram
        val span = blocks.maxOf { it.to }.toFloat().coerceAtLeast(1f)
        val lanes = listOf("AWAKE", "REM", "LIGHT", "DEEP")
        val laneH = height / lanes.size
        val barH = (laneH * 0.62f).coerceAtMost(9f)
        fun lane(stage: String) = lanes.indexOf(if (stage == "SLEEPING") "LIGHT" else stage).coerceAtLeast(0)
        fun cy(stage: String) = top + laneH * lane(stage) + laneH / 2
        // Faint lane guides.
        lanes.indices.forEach { i ->
            val y = top + laneH * i + laneH / 2
            k.c.drawLine(left, y, left + width, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (k.clear) 0x26FFFFFF else 0x12FFFFFF; strokeWidth = 0.8f })
        }
        val joins = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f; color = if (k.clear) 0x80FFFFFF.toInt() else 0x4DFFFFFF }
        blocks.zipWithNext().forEach { (a, b) ->
            val x = left + width * b.from / span
            k.c.drawLine(x, cy(a.stage), x, cy(b.stage), joins)
        }
        blocks.forEach { b ->
            val x0 = left + width * b.from / span
            val x1 = (left + width * b.to / span).coerceAtLeast(x0 + barH * 0.6f)
            val y = cy(b.stage)
            k.c.drawRoundRect(RectF(x0, y - barH / 2, x1, y + barH / 2), barH / 2.5f, barH / 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stageColor(b.stage)
                if (k.clear) glow(k, 2f, 0.5f, 0x59000000)
            })
        }
    }

    // Stress ----------------------------------------------------------------------------------

    /** The latest awake stress reading with its word, and today's line underneath. */
    fun stress(context: Context, wDp: Float, hDp: Float, snap: WidgetSnapshot, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        if (wDp >= 230f && hDp >= 116f) return stressDay(k, snap, snap.stressAtMillis?.let { clock(context, it) })
        val now = snap.stressNow ?: return k.calm("Stress", Tints.stress, "Shows through the day while you wear your watch")
        val status = Statuses.stress(now)
        k.header("Stress", Tints.stress, status)
        val maxW = k.w - k.pad * 2
        val caption = listOfNotNull(snap.stressAtMillis?.let { "at ${clock(context, it)}" }, snap.stressAvg?.let { "avg ${WidgetArt.fmt1(it)} today" }).joinToString(" · ")
        if (k.h < 104f) {
            val vy = k.h - k.pad - 6f
            val vw = k.reading(WidgetArt.fmt1(now), "of 3", k.pad, vy, 26f, maxWidth = maxW * 0.4f)
            if (k.w >= 240f && snap.stressLine.size >= 2) {
                val x = k.pad + vw + 18f
                line(k, snap, x, k.top, k.w - k.pad - x, vy - k.top - 2f)
            } else {
                k.text(caption, k.pad + vw + 10f, vy, 11.5f, k.tertiary, maxWidth = maxW - vw - 10f)
            }
            return k.bitmap
        }
        val valueY = k.top + 30f
        val vw = k.reading(WidgetArt.fmt1(now), "of 3", k.pad, valueY, 32f, maxWidth = maxW * 0.6f)
        val wideCaption = k.w - k.pad * 2 - vw - 12f >= k.measure(caption, 12f)
        if (wideCaption) k.text(caption, k.w - k.pad, valueY, 12f, k.secondary, align = Ink.Align.RIGHT)
        else k.text(caption, k.pad, valueY + 19f, 12f, k.secondary, maxWidth = maxW)
        val top = valueY + if (wideCaption) 14f else 32f
        if (snap.stressLine.size >= 2 && k.h - k.pad - top >= 24f) line(k, snap, k.pad, top, maxW, k.h - k.pad - top)
        return k.bitmap
    }

    /** Today's stress, 0 at the bottom to 3 at the top, coloured calm to tense; gaps where the watch was off. */
    internal fun line(k: Ink, snap: WidgetSnapshot, left: Float, top: Float, width: Float, height: Float, fullDay: Boolean = false) {
        val runs = stressRuns(snap.stressLine)
        if (runs.isEmpty()) return
        val start = if (fullDay) 0f else runs.first().first().minute.toFloat()
        val end = if (fullDay) 1440f else maxOf(runs.last().last().minute + 15f, start + 180f)
        fun x(m: Int) = left + width * (m - start) / (end - start)
        fun y(level: Double) = top + height * (1f - (level / 3.0).toFloat().coerceIn(0f, 1f))
        val gradient = LinearGradient(0f, top + height, 0f, top, intArrayOf(WidgetColors.GOOD, WidgetColors.FAIR, WidgetColors.LOW), floatArrayOf(0.15f, 0.5f, 0.85f), Shader.TileMode.CLAMP)
        if (!fullDay) listOf(1.0, 2.0).forEach { lv ->
            k.c.drawLine(left, y(lv), left + width, y(lv), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (k.clear) 0x2EFFFFFF else 0x14FFFFFF; strokeWidth = 0.8f })
        }
        runs.forEach { run ->
            if (run.size == 1) {
                k.c.drawCircle(x(run[0].minute), y(run[0].level), 2.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient })
                return@forEach
            }
            val path = Path()
            run.forEachIndexed { i, d -> if (i == 0) path.moveTo(x(d.minute), y(d.level)) else path.lineTo(x(d.minute), y(d.level)) }
            val area = Path(path).apply { lineTo(x(run.last().minute), top + height); lineTo(x(run.first().minute), top + height); close() }
            k.c.drawPath(area, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, top, 0f, top + height, if (k.light) 0x4B25B486 else if (k.clear) 0x4DFFFFFF else 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
            })
            k.c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = if (k.clear) 2.6f else 2.2f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
                shader = gradient
                if (k.clear) glow(k, 2.5f, 0.6f, 0x66000000)
            })
        }
        val last = runs.last().last()
        k.c.drawCircle(x(last.minute), y(last.level), 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); if (k.clear) glow(k, 2.5f, 0.6f, 0x66000000) })
        k.c.drawCircle(x(last.minute), y(last.level), 2.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Statuses.stress(last.level).color })
    }

    // Activity ----------------------------------------------------------------------------------

    /** Steps against the goal as a ring, with active energy, distance and workouts beside it. */
    fun activity(context: Context, wDp: Float, hDp: Float, snap: WidgetSnapshot, goal: Int, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val accent = WidgetColors.STEPS[0]
        val steps = snap.steps ?: return k.calm("Activity", Tints.steps, "Wear your watch to count today's steps")
        val frac = steps / goal.toFloat()
        k.header("Activity", Tints.steps, if (frac >= 1f) Status("Goal hit", WidgetColors.GOOD) else null)
        val goalShort = if (goal % 1000 == 0) "${goal / 1000}k" else WidgetArt.fmtInt(goal)
        val extras = listOfNotNull(
            snap.activeKcal?.takeIf { it >= 1 }?.let { WidgetArt.fmtInt(it.roundToInt()) to "kcal active" },
            snap.distanceM?.takeIf { it >= 50 }?.let { String.format(Locale.US, "%.1f", it / 1000) to "km" },
            snap.workouts.takeIf { it > 0 }?.let { "$it" to if (it == 1) "workout" else "workouts" },
        )
        val maxW = k.w - k.pad * 2
        when {
            k.h < 104f -> {
                val by = k.h - k.pad - 5f
                val vy = by - 10f
                val vw = k.reading(WidgetArt.fmtInt(steps), "steps", k.pad, vy, 24f, maxWidth = maxW * 0.55f)
                val right = extras.firstOrNull()?.let { "${it.first} ${it.second}" } ?: "of $goalShort"
                k.text(right, k.w - k.pad, vy, 12f, k.tertiary, align = Ink.Align.RIGHT, maxWidth = maxW - vw - 10f)
                k.bar(k.pad, by, maxW, 5f, frac, WidgetColors.STEPS)
            }
            k.w > k.h * 1.45f -> {
                val top = k.top
                val size = min(k.h - top - k.pad, k.w * 0.4f)
                val cx = k.pad + size / 2
                val cy = top + size / 2
                k.dial(cx, cy, size, frac, WidgetColors.STEPS, "${(frac * 100).roundToInt().coerceAtMost(999)}", "%")
                val x = k.pad + size + 18f
                val colW = k.w - x - k.pad
                val lines = extras.take(if (k.h >= 150f) 3 else 1)
                val block = 32f + 18f + lines.size * 19f
                var y = cy - block / 2 + 26f
                k.reading(WidgetArt.fmtInt(steps), "steps", x, y, 28f, maxWidth = colW)
                y += 18f
                k.text("of ${WidgetArt.fmtInt(goal)} goal", x, y, 12f, k.secondary, maxWidth = colW)
                lines.forEach { (v, u) -> y += 19f; k.reading(v, u, x, y, 15f, maxWidth = colW) }
            }
            else -> {
                val showExtras = extras.isNotEmpty() && k.h >= 150f
                val top = k.top
                val size = min(maxW, k.h - top - k.pad - if (showExtras) 20f else 0f)
                val cy = top + size / 2
                k.dial(k.w / 2, cy, size, frac, WidgetColors.STEPS, WidgetArt.fmtInt(steps), "", caption = "of $goalShort")
                if (showExtras) {
                    k.text(extras.take(2).joinToString("  ·  ") { "${it.first} ${it.second.substringBefore(' ')}" }, k.w / 2, k.h - k.pad, 11.5f, k.secondary, align = Ink.Align.CENTER, maxWidth = maxW)
                }
            }
        }
        return k.bitmap
    }

    // Atom --------------------------------------------------------------------------------------

    /** Today's plan from Atom: the one-line read of the day, then the first things to focus on. */
    fun atom(context: Context, wDp: Float, hDp: Float, plan: AiPlan?, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val accent = WidgetColors.ATOM
        val lead = plan?.headline?.takeIf { it.isNotBlank() } ?: plan?.recoveryInsight
        val focus = plan?.focus.orEmpty().filter { it.isNotBlank() }
        if (plan == null || (lead == null && focus.isEmpty())) return k.calm("Atom", Tints.atom, "Open Atom to plan your day")
        val maxW = k.w - k.pad * 2
        val compact = k.h < 104f
        k.header("Atom", Tints.atom)
        val facts = listOfNotNull(
            plan.strainTarget?.let { "Strain ${it.start.roundToInt()}–${it.endInclusive.roundToInt()}" },
            plan.bedtime?.let { "Bed ${clock(context, it)}" },
        ).joinToString("  ·  ")
        if (!compact && facts.isNotEmpty()) k.text(facts, k.w - k.pad, k.pad + 13.5f, 11.5f, k.tertiary, align = Ink.Align.RIGHT, maxWidth = maxW - 70f)
        val size = if (compact) 14f else if (k.w < 200f) 15f else 16.5f
        var y = k.top - if (compact) 5f else 2f
        val bottom = k.h - k.pad
        if (lead != null) {
            val spacing = if (compact) 1.15f else 1.28f
            val room = ((bottom - y) / (size * spacing)).toInt().coerceAtLeast(1)
            val lines = min(room, if (compact) 2 else 3)
            y = k.paragraph(lead, k.pad, y, size, k.primary, k.heading, maxW, lines, lineHeight = spacing)
        }
        val bodySize = 12.5f
        focus.forEach { item ->
            if (y + bodySize * 1.5f > bottom) return@forEach
            y += 5f
            k.c.drawCircle(k.pad + 3f, y + bodySize * 0.6f, 2.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; if (k.clear) glow(k, 2f, 0.5f, 0x80000000.toInt()) })
            y = k.paragraph(item, k.pad + 11f, y, bodySize, k.secondary, k.body, maxW - 11f, 1)
        }
        return k.bitmap
    }

    // Quick log ---------------------------------------------------------------------------------

    /** Water and caffeine today side by side (or stacked), each with room on the right for its + button. */
    fun quickLog(
        context: Context, wDp: Float, hDp: Float,
        waterMl: Double, waterGoal: Double, caffeineMg: Double, lastCaffeine: Instant?,
        style: WidgetStyle,
    ): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val wide = quickLogWide(k.w, k.h)
        val button = 34f + 10f
        val cells = if (wide) listOf(RectF(0f, 0f, k.w / 2, k.h), RectF(k.w / 2, 0f, k.w, k.h)) else listOf(RectF(0f, 0f, k.w, k.h / 2), RectF(0f, k.h / 2, k.w, k.h))
        val (wNum, wUnit) = if (waterMl >= 1000) String.format(Locale.US, "%.2f", waterMl / 1000).trimEnd('0').trimEnd('.') to "L" else "${waterMl.roundToInt()}" to "ml"
        val limit = Intake.CAFFEINE.goal
        val caffeineCaption = when {
            caffeineMg <= 0 -> "None yet today"
            lastCaffeine != null -> "last ${clock(context, lastCaffeine.toEpochMilli())}"
            else -> "of ${limit.roundToInt()} mg"
        }
        data class Item(val title: String, val colors: IntArray, val num: String, val unit: String, val caption: String, val frac: Float, val over: Int?)
        val items = listOf(
            Item("Water", WidgetColors.WATER, wNum, wUnit, "of ${String.format(Locale.US, "%.1f L", waterGoal / 1000).replace(".0 L", " L")}", (waterMl / waterGoal).toFloat(), null),
            Item("Caffeine", WidgetColors.CAFFEINE, "${caffeineMg.roundToInt()}", "mg", caffeineCaption, (caffeineMg / limit).toFloat(), WidgetColors.LOW),
        )
        items.forEachIndexed { i, it ->
            val r = cells[i]
            val left = r.left + k.pad
            val right = r.right - k.pad - button
            val maxW = right - left
            val tall = r.height() >= 104f
            val labelY = if (tall) r.top + k.pad + 10.5f + (r.height() - k.pad * 2 - 86f).coerceAtLeast(0f) / 2 else r.top + (r.height() - 44f) / 2 + 10f
            k.c.drawRoundRect(RectF(left, labelY - 7f, left + 10f, labelY - 1f), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = it.colors.first(); if (k.clear) glow(k, 2f, 0.5f, 0x80000000.toInt()) })
            k.text(it.title, left + 15f, labelY, 12.5f, k.secondary, maxWidth = maxW - 15f)
            val vy = if (tall) labelY + 40f else labelY + 26f
            val vw = k.reading(it.num, it.unit, left, vy, if (tall) 30f else 22f, maxWidth = maxW)
            if (tall) {
                k.bar(left, vy + 12f, maxW, 5f, it.frac, it.colors, it.over)
                k.text(it.caption, left, vy + 34f, 11.5f, k.tertiary, maxWidth = maxW)
            } else if (maxW - vw - 8f >= k.measure(it.caption, 11.5f)) {
                k.text(it.caption, left + vw + 8f, vy, 11.5f, k.tertiary, maxWidth = maxW - vw - 8f)
            }
        }
        if (k.clear.not()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF; strokeWidth = 1f }
            if (wide) k.c.drawLine(k.w / 2, k.pad + 4f, k.w / 2, k.h - k.pad - 4f, p) else k.c.drawLine(k.pad + 4f, k.h / 2, k.w - k.pad - 4f, k.h / 2, p)
        }
        return k.bitmap
    }

    internal fun quickLogWide(wDp: Float, hDp: Float) = wDp >= hDp * 1.6f || hDp < 130f

    // Medicine ----------------------------------------------------------------------------------

    sealed interface Meds {
        data object None : Meds
        data class AllDone(val taken: Int, val total: Int, val next: Dose?) : Meds
        data class Next(val dose: Dose, val taken: Int, val total: Int, val due: Due, val canMark: Boolean) : Meds
    }

    enum class Due { LATER, NOW, OVERDUE }

    /** The earliest dose not yet answered today (an overdue one first), or how the day went. */
    fun medsNow(store: MedicineStore, now: LocalDateTime = LocalDateTime.now()): Meds {
        if (store.medicines.value.none { it.active }) return Meds.None
        val today = now.toLocalDate()
        val doses = store.doses(today)
        val taken = doses.count { store.state(it) == DoseState.TAKEN }
        val open = doses.firstOrNull { store.state(it) == null }
            ?: return Meds.AllDone(taken, doses.size, (1L..7L).firstNotNullOfOrNull { store.doses(today.plusDays(it)).firstOrNull() })
        val due = when {
            open.at.isBefore(now.minusMinutes(30)) -> Due.OVERDUE
            !open.at.isAfter(now) -> Due.NOW
            else -> Due.LATER
        }
        return Meds.Next(open, taken, doses.size, due, canMark = !open.at.isAfter(now.plusMinutes(60)))
    }

    fun medicine(context: Context, wDp: Float, hDp: Float, meds: Meds, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val accent = 0xFF7FA6FF.toInt()
        val maxW = k.w - k.pad * 2
        val compact = k.h < 104f
        when (meds) {
            Meds.None -> return k.calm("Medicines", Tints.meds, "Add a medicine in the Journal to see your next dose here")
            is Meds.AllDone -> {
                val word = if (meds.total == 0) "Nothing due today" else "All taken today"
                k.header("Medicines", Tints.meds, if (meds.total > 0) Status("Done", WidgetColors.GOOD) else null)
                val next = meds.next?.let { "Next: ${it.medicine.name} ${if (it.date == LocalDate.now().plusDays(1)) "tomorrow" else it.date.dayOfWeek.name.lowercase().replaceFirstChar(Char::uppercase)} ${clock(context, it.time)}" }
                val y = if (compact) k.h - k.pad - 20f else k.top + (k.h - k.pad - k.top) / 2
                k.text(word, k.pad, y, if (compact) 17f else 20f, k.primary, k.heading, maxWidth = maxW)
                next?.let { k.text(it, k.pad, y + 18f, 12f, k.tertiary, maxWidth = maxW) }
            }
            is Meds.Next -> {
                val d = meds.dose
                val color = d.medicine.color.toInt()
                val status = when (meds.due) {
                    Due.OVERDUE -> Status("Overdue", WidgetColors.LOW)
                    Due.NOW -> Status("Due now", WidgetColors.FAIR)
                    Due.LATER -> null
                }
                val count = if (meds.total > 1) "${meds.taken} of ${meds.total} taken" else null
                k.header("Medicines", Tints.meds, status)
                val caption = listOfNotNull(d.medicine.dose.takeIf { it.isNotBlank() }, clock(context, d.time)).joinToString(" · ")
                if (compact) {
                    val right = if (meds.canMark) k.w - k.pad - MED_BUTTON_W - 10f else k.w - k.pad
                    val vy = k.h - k.pad - 6f
                    val nw = k.text(d.medicine.name, k.pad, vy, 20f, k.primary, k.heading, maxWidth = (right - k.pad) * 0.6f)
                    k.text(caption, k.pad + nw + 8f, vy, 12f, k.secondary, maxWidth = right - k.pad - nw - 8f)
                } else {
                    val bottom = k.h - k.pad - if (meds.canMark) MED_BUTTON_H + 10f else 0f
                    val blockH = 22f + 18f + if (count != null) 16f else 0f
                    var y = k.top + ((bottom - k.top) - blockH) / 2 + 20f
                    k.text(d.medicine.name, k.pad, y, 22f, k.primary, k.heading, maxWidth = maxW)
                    y += 18f
                    k.text(caption, k.pad, y, 12.5f, k.secondary, maxWidth = maxW)
                    count?.let { y += 16f; k.text(it, k.pad, y, 11.5f, k.tertiary, maxWidth = maxW) }
                }
            }
        }
        return k.bitmap
    }

    const val MED_BUTTON_W = 92f
    const val MED_BUTTON_H = 34f

    /** The "Taken" button, drawn so it matches the widget's type and colours. */
    fun takenButton(context: Context, color: Int): Bitmap {
        val k = Ink(context, MED_BUTTON_W, MED_BUTTON_H, WidgetStyle.CLEAR)
        val r = MED_BUTTON_H / 2
        k.c.drawRoundRect(RectF(1f, 1f, MED_BUTTON_W - 1f, MED_BUTTON_H - 1f), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val check = Path().apply { moveTo(17f, 17.5f); lineTo(21f, 21.5f); lineTo(28.5f, 13.5f) }
        k.c.drawPath(check, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = 0xFFFFFFFF.toInt() })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; typeface = k.heading; this.color = 0xFFFFFFFF.toInt() }
        k.c.drawText("Taken", 35f, MED_BUTTON_H / 2 + 5f, p)
        return k.bitmap
    }
}

/** Today's cached Atom plan, preferring the one made from the same numbers the widgets show. */
internal fun cachedPlan(context: Context, snap: WidgetSnapshot?): AiPlan? {
    val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val prefix = "ai_plan2_${LocalDate.now()}_"
    val keys = prefs.all.keys.filter { it.startsWith(prefix) }
    if (keys.isEmpty()) return null
    val want = listOf(snap?.recovery?.toString(), snap?.sleepMinutes?.toString(), snap?.strain?.roundToInt()?.toString(), snap?.workouts?.toString()).map { it ?: "null" }
    return keys
        .sortedByDescending { key ->
            val parts = key.removePrefix(prefix).split("_")
            want.indices.count { parts.getOrNull(it) == want[it] } * 10 + parts.size
        }
        .firstNotNullOfOrNull { key -> prefs.getString(key, null)?.let { runCatching { AiPlan.parse(it) }.getOrNull() }?.takeUnless(AiPlan::echoesPrompt) }
}

// Sleep ---------------------------------------------------------------------------------------

class SleepWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Last night's sleep", openApp(context, "SLEEP")) { ctx, w, h ->
                if (snapshot == null) Ink(ctx, w, h, style).calm("Sleep", Tints.sleep, waiting)
                else DailyWidgetArt.sleep(ctx, w, h, snapshot, style)
            }
        }
    }
}

class SleepWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SleepWidget()
}

// Stress --------------------------------------------------------------------------------------

class StressWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Stress now", openApp(context, "STRESS")) { ctx, w, h ->
                if (snapshot == null && w >= 230f && h >= 116f) stressDay(Ink(ctx, w, h, style), null, null)
                else if (snapshot == null) Ink(ctx, w, h, style).calm("Stress", Tints.stress, waiting)
                else DailyWidgetArt.stress(ctx, w, h, snapshot, style)
            }
        }
    }
}

class StressWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StressWidget()
}

// Activity ------------------------------------------------------------------------------------

class ActivityWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        val goal = stepGoal(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val waiting = if (snapshot == null) waitingLine(context) else ""
            DrawnWidget("Steps and activity", openApp(context, "STRAIN")) { ctx, w, h ->
                if (snapshot == null) Ink(ctx, w, h, style).calm("Activity", Tints.steps, waiting)
                else DailyWidgetArt.activity(ctx, w, h, snapshot, goal, style)
            }
        }
    }
}

class ActivityWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ActivityWidget()
}

// Atom ------------------------------------------------------------------------------------------

class AtomWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snapshot = WidgetSync.currentDay(context)
            val plan = remember(snapshot) { snapshot?.let { cachedPlan(context, it) } }
            DrawnWidget("Atom's plan for today", openApp(context, "ATOM")) { ctx, w, h -> DailyWidgetArt.atom(ctx, w, h, plan, style) }
        }
    }
}

class AtomWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AtomWidget()
}

// Quick log: water and caffeine ---------------------------------------------------------------

class QuickLogWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        val store = IntakeStore.get(context)
        val goal = IntakeStore.waterGoal(dev.watchtracker.data.ProfileStore(context).load()?.weightKg)
        provideContent {
            val entries by store.entries.collectAsState()
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val todays = entries.filter { it.time.atZone(zone).toLocalDate() == today }
            val water = todays.filter { it.kind == Intake.WATER }.sumOf { it.amount }
            val caffeine = todays.filter { it.kind == Intake.CAFFEINE }
            val size = LocalSize.current
            val wide = DailyWidgetArt.quickLogWide(size.width.value, size.height.value)
            Box(GlanceModifier.fillMaxSize()) {
                DrawnWidget("Water and caffeine today", openApp(context)) { ctx, w, h ->
                    DailyWidgetArt.quickLog(ctx, w, h, water, goal, caffeine.sumOf { it.amount }, caffeine.maxOfOrNull { it.time }, style)
                }
                val inset = if (style == WidgetStyle.CLEAR) 12.dp else 14.dp
                if (wide) {
                    Row(GlanceModifier.fillMaxSize()) {
                        AddButton(GlanceModifier.defaultWeight().fillMaxHeight().padding(end = inset), R.drawable.widget_add_water, "Add ${Intake.WATER.quick.roundToInt()} ml of water", Intake.WATER)
                        AddButton(GlanceModifier.defaultWeight().fillMaxHeight().padding(end = inset), R.drawable.widget_add_caffeine, "Add ${Intake.CAFFEINE.quick.roundToInt()} mg of caffeine", Intake.CAFFEINE)
                    }
                } else {
                    Column(GlanceModifier.fillMaxSize()) {
                        AddButton(GlanceModifier.defaultWeight().fillMaxWidth().padding(end = inset), R.drawable.widget_add_water, "Add ${Intake.WATER.quick.roundToInt()} ml of water", Intake.WATER)
                        AddButton(GlanceModifier.defaultWeight().fillMaxWidth().padding(end = inset), R.drawable.widget_add_caffeine, "Add ${Intake.CAFFEINE.quick.roundToInt()} mg of caffeine", Intake.CAFFEINE)
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun AddButton(modifier: GlanceModifier, icon: Int, description: String, kind: Intake) {
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        Image(
            ImageProvider(icon), description,
            GlanceModifier.size(34.dp).clickable(actionRunCallback<AddIntakeAction>(actionParametersOf(AddIntakeAction.KIND to kind.name))),
        )
    }
}

/** A + on the quick log widget: logs the app's usual quick amount (250 ml water, 50 mg caffeine). */
class AddIntakeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val kind = parameters[KIND]?.let { runCatching { Intake.valueOf(it) }.getOrNull() } ?: return
        IntakeStore.get(context).add(IntakeEntry(kind = kind, amount = kind.quick))
        QuickLogWidget().update(context, glanceId)
        runCatching { HydrationWidget().updateAll(context) }
    }

    companion object {
        val KIND = ActionParameters.Key<String>("kind")
    }
}

class QuickLogWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickLogWidget()
}

// Next medicine dose ----------------------------------------------------------------------------

class MedicineWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        val store = MedicineStore.get(context)
        provideContent {
            // Collected so a dose marked here, in the app or from the reminder redraws the widget.
            val meds by store.medicines.collectAsState()
            val log by store.log.collectAsState()
            val state = remember(meds, log) { DailyWidgetArt.medsNow(store) }
            val ctx = LocalContext.current
            Box(GlanceModifier.fillMaxSize()) {
                DrawnWidget("Next medicine dose", openApp(context)) { c, w, h -> DailyWidgetArt.medicine(c, w, h, state, style) }
                if (state is DailyWidgetArt.Meds.Next && state.canMark) {
                    val compact = LocalSize.current.height.value < 104f
                    val inset = if (style == WidgetStyle.CLEAR) 12.dp else 14.dp
                    Box(GlanceModifier.fillMaxSize().padding(start = inset, end = inset, bottom = inset), contentAlignment = if (compact) Alignment.BottomEnd else Alignment.BottomStart) {
                        Image(
                            ImageProvider(DailyWidgetArt.takenButton(ctx, state.dose.medicine.color.toInt())),
                            "Mark ${state.dose.medicine.name} taken",
                            GlanceModifier.size(DailyWidgetArt.MED_BUTTON_W.dp, DailyWidgetArt.MED_BUTTON_H.dp)
                                .clickable(actionRunCallback<MarkDoseTakenAction>(actionParametersOf(MarkDoseTakenAction.KEY to state.dose.key))),
                        )
                    }
                }
            }
        }
    }
}

/** The widget's Taken button: marks that dose taken and re-arms the next reminder. */
class MarkDoseTakenAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val key = parameters[KEY] ?: return
        MedicineStore.get(context).mark(key, DoseState.TAKEN)
        runCatching { MedReminders.scheduleNext(context) }
        MedicineWidget().update(context, glanceId)
    }

    companion object {
        val KEY = ActionParameters.Key<String>("dose")
    }
}

class MedicineWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MedicineWidget()
}
