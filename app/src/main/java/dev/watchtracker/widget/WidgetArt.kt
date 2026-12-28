package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import dev.watchtracker.R
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Draws whole widgets as one bitmap, since RemoteViews can't do gradients, arcs or halos: the card
 * (light, glass, texture or clear), then the content laid out to fill the widget's exact size.
 */
object WidgetArt {
    private var noise: Bitmap? = null
    private var heading: Typeface? = null
    internal val label: Typeface by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }

    /** Keeps widget bitmaps well under RemoteViews' memory cap while staying sharp. */
    internal fun scaleFor(context: Context, wDp: Float, hDp: Float): Float {
        val density = context.resources.displayMetrics.density
        val pixels = wDp * hDp * density * density
        return if (pixels > 900_000f) density * kotlin.math.sqrt(900_000f / pixels) else density
    }

    internal fun fmtInt(v: Number): String = String.format(Locale.US, "%,d", v.toLong())
    internal fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

    /** "7h 12m" as number and unit pairs. */
    internal fun duration(minutes: Long): List<Pair<String, String>> =
        if (minutes >= 60) listOf("${minutes / 60}" to "h", "${minutes % 60}" to "m") else listOf("$minutes" to "min")

    // ------------------------------------------------------------------------------------------
    // Today: Strain, Recovery and Sleep rings, each with a coloured word, and a strip of the day.
    // ------------------------------------------------------------------------------------------

    private data class Slot(val fraction: Float, val colors: IntArray, val value: String, val unit: String, val label: String, val status: Status)

    fun today(context: Context, wDp: Float, hDp: Float, snapshot: WidgetSnapshot, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val slots = listOfNotNull(
            snapshot.strain?.let { Slot((it / 21.0).toFloat(), WidgetColors.STRAIN, fmt1(it), "", "Strain", Statuses.strain(it)) },
            snapshot.recovery?.let { Slot(it / 100f, WidgetColors.recovery(it), "$it", "%", "Recovery", Statuses.recovery(it)) },
            snapshot.sleepPerformance?.let { Slot(it / 100f, WidgetColors.SLEEP, "$it", "%", "Sleep", Statuses.sleep(it)) },
        )
        if (k.light && k.w >= 202f && k.h >= 79f && k.w >= k.h * 1.4f) {
            // Stable columns, including the calibration and missing-day states.
            val fraction = listOf(snapshot.strain?.div(21.0), snapshot.recovery?.div(100.0), snapshot.sleepPerformance?.div(100.0))
            val accents = listOf(WidgetColors.STRAIN, WidgetColors.recovery(snapshot.recovery), WidgetColors.SLEEP)
            val labels = listOf("Strain", "Recovery", "Sleep")
            val col = (k.w - 12f) / 3f
            val showLabels = k.h >= 105f
            val diameter = min(col * .83f, k.h - if (showLabels) 41f else 16f)
            val cy = (k.h - if (showLabels) 20f else 0f) / 2
            for (i in labels.indices) {
                val cx = 6f + col * (i + .5f)
                val value = fraction[i]
                if (i > 0) k.c.drawLine(cx - col / 2, k.h * .2f, cx - col / 2, k.h * .8f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.track; strokeWidth = .8f })
                k.c.drawCircle(cx, cy, diameter * .51f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt()
                    glow(k, 6f, 2f, 0x24102344)
                })
                k.dial(cx, cy, diameter * .93f, value?.toFloat() ?: 0f, accents[i],
                    value?.let { (it * 100).roundToInt().toString() } ?: "—", if (value != null) "%" else "")
                if (showLabels) k.text(labels[i], cx, cy + diameter / 2 + 16f, 12f,
                    k.secondary, k.body, Ink.Align.CENTER, col - 4f)
            }
            return k.bitmap
        }
        if (slots.isEmpty()) return k.calm("Today", Tints.strain, "Wear your watch and your rings fill in through the day")
        val note = when {
            snapshot.recovery == null && snapshot.sleepPerformance == null -> "Recovery and sleep show after a night with your watch"
            snapshot.recovery == null && snapshot.calibrating -> "Recovery shows once your baseline is learned"
            snapshot.recovery == null -> "Recovery shows after tonight's sleep"
            snapshot.sleepPerformance == null -> "Sleep shows after a night with your watch"
            else -> null
        }
        val chips = listOfNotNull(
            snapshot.steps?.let { fmtInt(it) to "steps" },
            snapshot.hrv?.let { "$it" to "ms HRV" },
            snapshot.restingHr?.let { "$it" to "bpm RHR" },
        )
        if (k.h < 125f && k.w >= k.h * 2.2f) return todayStrip(k, slots)
        if (k.w < k.h * 1.5f) return todayStack(k, slots, note)
        val compact = k.h < 125f
        val labelSize = if (compact) 11.5f else 12.5f
        val statusSize = 11.5f
        val textBlock = labelSize + 3f + if (compact) 0f else statusSize + 5f
        val showChips = note == null && chips.isNotEmpty() && k.h >= 175f
        val showNote = note != null && k.h >= 150f
        val footer = if (showChips || showNote) 26f else 0f
        val colW = (k.w - k.pad * 2) / 3f
        val ring = min(colW * 0.82f, k.h - k.pad * 2 - textBlock - footer - 6f).coerceAtLeast(36f)
        val blockH = ring + 6f + textBlock
        val top = k.pad + (k.h - k.pad * 2 - footer - blockH) / 2f
        slots.forEachIndexed { i, d ->
            val cx = k.w / 2 + (i - (slots.size - 1) / 2f) * colW
            k.dial(cx, top + ring / 2, ring, d.fraction, d.colors, d.value, d.unit)
            val ly = top + ring + 6f + labelSize * 0.86f
            if (compact) {
                k.text(d.label, cx, ly, labelSize, d.status.color, k.body, Ink.Align.CENTER, colW - 4f)
            } else {
                k.text(d.label, cx, ly, if (k.measure(d.label, labelSize) > colW - 4f) labelSize * 0.88f else labelSize, k.secondary, k.body, Ink.Align.CENTER, colW - 4f)
                k.text(d.status.word, cx, ly + statusSize + 5f, statusSize, d.status.color, k.heading, Ink.Align.CENTER, colW - 4f)
            }
        }
        val fy = k.h - k.pad - 4f
        if (showChips) {
            k.reading(chips, k.w / 2, fy, 15f, align = Ink.Align.CENTER, maxWidth = k.w - k.pad * 2)
        } else if (showNote && note != null) {
            k.text(note, k.w / 2, fy, 12f, k.tertiary, k.body, Ink.Align.CENTER, k.w - k.pad * 2)
        }
        return k.bitmap
    }

    /** Short and wide: each ring small at the left of its column, the value and name beside it. */
    private fun todayStrip(k: Ink, slots: List<Slot>): Bitmap {
        val colW = (k.w - k.pad * 2) / slots.size
        val ring = min(k.h - k.pad * 2, 46f)
        val cy = k.h / 2
        slots.forEachIndexed { i, d ->
            val left = k.pad + colW * i + if (slots.size < 3) (colW - ring - 70f).coerceAtLeast(0f) / 2 else 0f
            val stroke = ring * 0.14f
            k.ring(left + ring / 2, cy, ring / 2 - stroke * 0.6f, stroke, d.fraction, d.colors)
            val x = left + ring + 9f
            val maxW = k.pad + colW * (i + 1) - x - 4f
            k.reading(d.value, d.unit, x, cy + 2f, 21f, maxWidth = maxW)
            k.text(d.label, x, cy + 17f, 11.5f, k.secondary, k.body, maxWidth = maxW)
        }
        return k.bitmap
    }

    /** Square: the rings nested, strain outside and sleep inside, with the three readings underneath. */
    private fun todayStack(k: Ink, slots: List<Slot>, note: String?): Bitmap {
        if (slots.size == 1) {
            // One ring alone reads better as a dial with its value inside.
            val d = slots.first()
            val showNote = note != null && k.h >= 150f
            val text = 12.5f + 16f + if (showNote) 30f else 0f
            val size = min(k.w - k.pad * 2, k.h - k.pad * 2 - text - 6f).coerceAtLeast(40f)
            val top = (k.h - size - 6f - text) / 2
            k.dial(k.w / 2, top + size / 2, size, d.fraction, d.colors, d.value, d.unit)
            val y = top + size + 6f + 12.5f
            val lw = k.measure(d.label, 12.5f) + 8f + k.measure(d.status.word, 12.5f, k.heading) + 12.5f * 0.84f
            val used = k.text(d.label, k.w / 2 - lw / 2, y, 12.5f, k.secondary)
            k.statusWord(d.status, k.w / 2 - lw / 2 + used + 8f, y)
            if (showNote && note != null) k.paragraph(note, k.w / 2, y + 6f, 11f, k.tertiary, k.body, k.w - k.pad * 2, 2, align = Ink.Align.CENTER)
            return k.bitmap
        }
        val legendH = 36f
        val showNote = note != null && k.h >= 190f
        val size = min(k.w - k.pad * 2, k.h - k.pad * 2 - legendH - 8f - if (showNote) 18f else 0f).coerceAtLeast(40f)
        val cx = k.w / 2
        val cy = k.pad + size / 2 + if (k.h - k.pad * 2 - legendH - 8f > size) (k.h - k.pad * 2 - legendH - 8f - size - if (showNote) 18f else 0f) / 2 else 0f
        val stroke = size * 0.095f
        val gap = size * 0.03f
        slots.forEachIndexed { i, d ->
            val r = size / 2 - stroke * 0.6f - i * (stroke + gap)
            k.ring(cx, cy, r, stroke, d.fraction, d.colors)
        }
        val colW = (k.w - k.pad * 2) / slots.size
        val vy = cy + size / 2 + 8f + 16f
        slots.forEachIndexed { i, d ->
            val x = k.pad + colW * i + colW / 2
            k.reading(d.value, d.unit, x, vy, 17f, align = Ink.Align.CENTER, maxWidth = colW - 4f)
            // The name in its ring's colour says which ring is which.
            val fit = (10.5f * (colW - 4f) / k.measure(d.label, 10.5f)).coerceIn(9f, 10.5f)
            k.text(d.label, x, vy + 15f, fit, d.colors[d.colors.size / 2], k.body, Ink.Align.CENTER, colW - 2f)
        }
        if (showNote && note != null) k.text(note, k.w / 2, k.h - k.pad, 11f, k.tertiary, k.body, Ink.Align.CENTER, k.w - k.pad * 2)
        return k.bitmap
    }

    // ------------------------------------------------------------------------------------------
    // Recovery: one big ring; wide, it also says how HRV and resting HR compare with usual.
    // ------------------------------------------------------------------------------------------

    fun recovery(context: Context, wDp: Float, hDp: Float, snapshot: WidgetSnapshot, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val score = snapshot.recovery
            ?: return k.calm(
                "Recovery", Tints.recovery,
                if (snapshot.calibrating) "Learning your baseline. A few more nights with your watch" else "Shows after tonight's sleep with your watch on",
            )
        val status = Statuses.recovery(score)
        val colors = WidgetColors.recovery(score)
        val f = score / 100f
        val hrvLine = snapshot.hrv?.let { v -> Triple("HRV", "$v ms", snapshot.baselineHrv?.let { delta(v - it, higherIsBetter = true, unit = "") }) }
        val rhrLine = snapshot.restingHr?.let { v -> Triple("RHR", "$v bpm", snapshot.baselineRhr?.let { delta(v - it, higherIsBetter = false, unit = "") }) }
        if (k.h < 104f) {
            // Short: the number and its word, the gauge as a slim bar of the same capsule.
            k.tile(k.pad, (k.h - 30f) / 2, 30f, Tints.recovery)
            val x = k.pad + 40f
            val vw = k.reading("$score", "%", x, k.h / 2 + 10f, 30f, inkTop = colors.first())
            k.text("Recovery", x + vw + 12f, k.h / 2 - 2f, 12.5f, k.secondary)
            k.text(status.word, x + vw + 12f, k.h / 2 + 14f, 14f, status.color, k.heading)
            val hist = snapshot.history[Trend.RECOVERY]
            if (hist != null && k.w >= 300f) k.sparkline(k.w * 0.58f, k.pad, k.w * 0.42f - k.pad, k.h - k.pad * 2, hist, colors.last())
            return k.bitmap
        }
        k.header("Recovery", Tints.recovery, status)
        val wide = k.w > k.h * 1.45f
        val areaW = if (wide) min(k.w * 0.5f, (k.h - k.top - k.pad) * 1.45f) else k.w - k.pad * 2
        val areaH = k.h - k.top - k.pad
        val track = (areaW * 0.085f).coerceIn(9f, 22f)
        val r = min((areaW - track) / 1.97f, (areaH - track / 2) / 1.22f)
        val cx = k.pad + areaW / 2
        val cy = k.top + (areaH - r * 1.22f - track / 2) / 2 + r * 0.22f
        k.gauge(cx, cy, r, track, 0f, f, f, colors)
        val numberSize = (r * 0.62f).coerceAtMost(64f)
        val ny = cy + numberSize * 0.42f
        k.reading("$score", "%", cx, ny, numberSize, align = Ink.Align.CENTER, maxWidth = r * 1.5f, inkTop = colors.first())
        if (!wide) {
            val details = listOfNotNull(snapshot.hrv?.let { "HRV $it" }, snapshot.restingHr?.let { "RHR $it" }).joinToString("  ·  ")
            if (details.isNotEmpty() && cy + r - track / 2 - ny >= 20f) k.text(details, cx, ny + 17f, 11.5f, k.secondary, k.body, Ink.Align.CENTER, r * 1.4f)
            return k.bitmap
        }
        // Wide: how the night's heart numbers compare with usual, and the last 30 days.
        val x = k.pad + areaW + 16f
        val maxW = k.w - x - k.pad
        var y = k.top + 14f
        listOfNotNull(hrvLine, rhrLine).forEach { (name, value, d) ->
            val vw = k.reading(listOf(value.substringBefore(' ') to value.substringAfter(' ')), x, y, 17f, maxWidth = maxW * 0.5f)
            var lx = x + vw + 6f
            lx += k.text(name, lx, y, 11.5f, k.tertiary, k.body, maxWidth = maxW - vw - 6f)
            d?.let { (text, color) -> k.text(text, lx + 6f, y, 11.5f, color, k.heading, maxWidth = x + maxW - lx - 6f) }
            y += 22f
        }
        val hist = snapshot.history[Trend.RECOVERY]
        val sparkTop = y - 6f
        if (hist != null && hist.count { it != null } >= 2 && k.h - k.pad - sparkTop >= 34f) {
            k.sparkline(x - 4f, sparkTop, maxW + 4f, k.h - k.pad - sparkTop - 14f, hist, colors.last())
            k.text("Last 30 days", x, k.h - k.pad, 10.5f, k.tertiary, maxWidth = maxW)
        }
        return k.bitmap
    }

    /** "+8 vs usual" in green when it's the good direction, amber otherwise; nothing for tiny changes. */
    private fun delta(d: Double, higherIsBetter: Boolean, unit: String): Pair<String, Int>? {
        val r = d.roundToInt()
        if (abs(r) < 1) return "usual" to WidgetColors.CALM
        val good = (r > 0) == higherIsBetter
        return "${if (r > 0) "+" else "−"}${abs(r)}$unit vs usual" to if (good) WidgetColors.GOOD else WidgetColors.FAIR
    }

    // ------------------------------------------------------------------------------------------
    // Stats: up to four readings in a row; a slot with nothing yet is left out.
    // ------------------------------------------------------------------------------------------

    private data class Cell(val parts: List<Pair<String, String>>, val label: String, val short: String, val tint: Tint, val history: List<Double?>?, val color: Int)

    /** Biology's "Other biomarkers" as a widget: each metric's value, where it sits against baseline, and its 30-day line. */
    fun stats(context: Context, wDp: Float, hDp: Float, snapshot: WidgetSnapshot, style: WidgetStyle, stepGoal: Int): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val hist = snapshot.history
        val cells = listOfNotNull(
            snapshot.hrv?.let { Cell(listOf("$it" to "ms"), "HRV", "HRV", Tints.hrv, hist[Trend.HRV], 0xFF33D17A.toInt()) },
            snapshot.restingHr?.let { Cell(listOf("$it" to "bpm"), "Resting HR", "RHR", Tints.heart, hist[Trend.RHR], 0xFFFF6B8A.toInt()) },
            snapshot.sleepMinutes?.let { Cell(duration(it), "Sleep", "Sleep", Tints.sleep, hist[Trend.SLEEP], 0xFF8C7CFF.toInt()) },
            snapshot.steps?.let { Cell(listOf(fmtInt(it) to ""), "Steps", "Steps", Tints.steps, hist[Trend.STEPS], 0xFF5BB8FF.toInt()) },
        )
        if (cells.isEmpty()) return k.calm("Daily stats", Tints.hrv, "Wear your watch and these fill in through the day")
        val gap = 10f
        val avail = k.w - k.pad * 2
        // Narrow: a list, one metric per row. Wide: a grid. Short: one row of numbers.
        val list = k.w < 260f && k.h >= 120f
        val rowsFit = ((k.h - k.pad * 2 + gap) / (46f + gap)).toInt().coerceAtLeast(1)
        val shown = when {
            list -> cells.take(rowsFit)
            k.h < 120f -> cells.take(((avail + gap) / (72f + gap)).toInt().coerceIn(1, 4))
            else -> cells
        }
        val cols = when { list -> 1; k.h < 120f -> shown.size; else -> 2 }
        val rows = (shown.size + cols - 1) / cols
        val cellW = (avail - gap * (cols - 1)) / cols
        val cellH = (k.h - k.pad * 2 - gap * (rows - 1)) / rows
        shown.forEachIndexed { i, cell ->
            val l = k.pad + (i % cols) * (cellW + gap)
            val t = k.pad + (i / cols) * (cellH + gap)
            if (!k.clear) {
                k.c.drawRoundRect(RectF(l, t, l + cellW, t + cellH), 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x0DFFFFFF })
            }
            val inset = if (k.clear) 0f else 9f
            val x = l + inset
            val innerW = cellW - inset * 2
            val sparkOk = cell.history != null && cell.history.count { it != null } >= 2
            when {
                // Row: tile, name over value at the left, the sparkline at the right.
                list || (cellH < 100f && cellW >= 150f && k.h >= 120f) -> {
                    val cy = t + cellH / 2
                    k.tile(x, cy - 11f, 22f, cell.tint)
                    val tx = x + 30f
                    val textW = if (sparkOk) innerW * 0.5f else innerW - 30f
                    k.text(if (textW < 70f) cell.short else cell.label, tx, cy - 4f, 11.5f, k.secondary, maxWidth = textW)
                    k.reading(cell.parts, tx, cy + 15f, 19f, maxWidth = textW)
                    if (sparkOk) k.sparkline(l + cellW - innerW * 0.42f - inset, t + 4f, innerW * 0.42f, cellH - 8f, cell.history!!, cell.color)
                }
                // Short strip: name, then the number.
                k.h < 120f -> {
                    val cy = k.h / 2
                    k.tile(x, cy - 20f, 16f, cell.tint)
                    k.text(if (cellW < 90f) cell.short else cell.label, x + 22f, cy - 8f, 11.5f, k.secondary, maxWidth = innerW - 22f)
                    k.reading(cell.parts, x, cy + 18f, 22f, maxWidth = innerW)
                }
                // Tall card: header, value and baseline word, then the line across the bottom.
                else -> {
                    k.tile(x, t + inset, 20f, cell.tint)
                    k.text(cell.label, x + 27f, t + inset + 14.5f, 12.5f, k.secondary, maxWidth = innerW - 27f)
                    val vy = t + inset + 20f + 32f
                    k.reading(cell.parts, x, vy, 28f, maxWidth = innerW)
                    cell.history?.let(::baselineStatus)?.let { k.text(it, x, vy + 17f, 11.5f, k.tertiary, maxWidth = innerW) }
                    val sTop = vy + 24f
                    if (sparkOk && t + cellH - inset - sTop >= 22f) k.sparkline(x, sTop, innerW, t + cellH - inset - sTop, cell.history!!, cell.color)
                }
            }
        }
        return k.bitmap
    }

    // ------------------------------------------------------------------------------------------
    // The card itself (drawn in pixels, before the dp scale).
    // ------------------------------------------------------------------------------------------

    internal fun card(context: Context, c: Canvas, w: Float, h: Float, s: Float, style: WidgetStyle) {
        if (style == WidgetStyle.CLEAR) return
        if (style == WidgetStyle.LIGHT) {
            val radius = min(26f * s, min(w, h) * .28f)
            val bounds = RectF(.5f * s, .5f * s, w - .5f * s, h - .5f * s)
            c.drawRoundRect(bounds, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, w * .3f, h, 0xFFFFFFFF.toInt(), 0xFFF8F9FC.toInt(), Shader.TileMode.CLAMP)
            })
            c.drawRoundRect(bounds, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                color = 0x140E162A
                strokeWidth = s
            })
            return
        }
        val r = 26f * s
        val rect = RectF(0.5f * s, 0.5f * s, w - 0.5f * s, h - 0.5f * s)
        val clip = android.graphics.Path().apply { addRoundRect(rect, r, r, android.graphics.Path.Direction.CW) }
        c.save()
        c.clipPath(clip)
        if (style == WidgetStyle.TEXTURE) {
            val art = BitmapFactory.decodeResource(context.resources, R.drawable.bg_sky_night)
            if (art != null) {
                // Centre-crop the night sky to the card.
                val scale = maxOf(w / art.width, h / art.height)
                val sw = (w / scale).toInt()
                val sh = (h / scale).toInt()
                val sx = (art.width - sw) / 2
                val sy = (art.height - sh) / 3
                c.drawBitmap(art, Rect(sx, sy, sx + sw, sy + sh), RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
                art.recycle()
            }
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, 0x8C0E0F13.toInt(), 0xD90B0C0F.toInt(), Shader.TileMode.CLAMP) })
        } else {
            // Deep near-black, a whisper lighter at the top so it reads as a surface, not a hole.
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, 0xFA17181C.toInt(), 0xFA0C0D10.toInt(), Shader.TileMode.CLAMP) })
        }
        // Only the texture style carries grain; glass stays clean.
        if (style == WidgetStyle.TEXTURE) c.drawRect(0f, 0f, w, h, Paint().apply { shader = BitmapShader(noise(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); alpha = 18 })
        c.restore()
        // Rim: brighter along the top edge, like light catching glass.
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = 1f * s
            shader = LinearGradient(0f, 0f, 0f, h, 0x38FFFFFF, 0x0FFFFFFF, Shader.TileMode.CLAMP)
        })
    }

    private fun noise(): Bitmap = noise ?: run {
        val size = 96
        val pixels = IntArray(size * size)
        val rnd = Random(7)
        for (i in pixels.indices) {
            val v = rnd.nextInt(256)
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).also { noise = it }
    }

    /** Inter Semibold, the app's heading face, copied to a file once so Typeface can load it. */
    fun typeface(context: Context): Typeface {
        heading?.let { return it }
        val created = runCatching {
            val file = File(context.filesDir, "inter_semibold.ttf")
            if (!file.exists()) {
                context.resources.openRawResource(R.font.inter_semibold).use { input -> file.outputStream().use { input.copyTo(it) } }
            }
            Typeface.createFromFile(file)
        }.getOrNull() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
        heading = created
        return created
    }
}
