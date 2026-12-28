package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Glyph
import dev.watchtracker.ui.components.MetricThemes
import kotlin.math.max
import kotlin.math.min

/** Widget palette, shared by every drawn widget. */
object WidgetColors {
    const val TEXT = 0xFFFFFFFF.toInt()
    const val SECONDARY = 0xFF9A9CA6.toInt()
    const val MUTED = 0xFF6B6E78.toInt()
    const val TRACK = 0x1FFFFFFF

    /** One-word status colours, bright enough to read on a wallpaper. */
    const val GOOD = 0xFF5BE08A.toInt()
    const val FAIR = 0xFFFFC94D.toInt()
    const val LOW = 0xFFFF6B5E.toInt()
    const val CALM = 0xFF8DB8FF.toInt()

    /** Gradient stops for each ring, cool to hot along the arc. */
    val STRAIN = intArrayOf(0xFFFF6A3D.toInt(), 0xFFFF9A3D.toInt(), 0xFFFFD25A.toInt())
    val RECOVERY_GREEN = intArrayOf(0xFF3FCF74.toInt(), 0xFFB8F05F.toInt())
    val RECOVERY_YELLOW = intArrayOf(0xFFFFD86A.toInt(), 0xFFF5B83D.toInt())
    val RECOVERY_RED = intArrayOf(0xFFFF9A7A.toInt(), 0xFFF0524F.toInt())
    val SLEEP = intArrayOf(0xFF6A5CF0.toInt(), 0xFF8C9CFF.toInt(), 0xFFB4DCFF.toInt())
    val WATER = intArrayOf(0xFF3B82F6.toInt(), 0xFF8CC8FF.toInt())
    val STEPS = intArrayOf(0xFF22C3A6.toInt(), 0xFF8BF0C4.toInt())
    val CAFFEINE = intArrayOf(0xFFE8893A.toInt(), 0xFFFFC46B.toInt())
    val FOOD = intArrayOf(0xFF6F98FF.toInt(), 0xFFA8C2FF.toInt())
    const val ATOM = 0xFFB59CFF.toInt()

    /** Sleep stage colours, deepest darkest. */
    const val DEEP = 0xFF5B4FE8.toInt()
    const val REM = 0xFF9B7CFF.toInt()
    const val LIGHT = 0xFF8CC4FF.toInt()
    const val AWAKE = 0xFFFFB45C.toInt()

    fun recovery(score: Int?): IntArray = when {
        score == null || score >= 67 -> RECOVERY_GREEN
        score >= 34 -> RECOVERY_YELLOW
        else -> RECOVERY_RED
    }
}

/** A soft shadow sized in dp; Paint shadows ignore the canvas scale, so [Ink.scale] converts. */
internal fun Paint.glow(k: Ink, radius: Float, dy: Float, color: Int) = setShadowLayer(radius * k.scale, 0f, dy * k.scale, color)

/** A widget's colour family and pixel glyph: the same ones the app's cards and Biology tiles use. */
data class Tint(val fill: Int, val deep: Int, val ink: Int, val glyph: List<String>)

object Tints {
    private fun of(t: CardTheme, g: Glyph = t.glyph) = Tint(t.fill.toArgb(), t.deep.toArgb(), t.ink.toArgb(), g.rows)
    val sleep = of(CardThemes.sleep)
    val recovery = of(CardThemes.recovery)
    val strain = of(CardThemes.strain)
    val stress = of(CardThemes.stress)
    val health = of(CardThemes.health)
    val atom = of(CardThemes.atom)
    val steps = of(MetricThemes.steps)
    val calories = of(MetricThemes.calories)
    val heart = of(MetricThemes.heartRate)
    val hrv = of(MetricThemes.hrv)
    val breath = of(MetricThemes.respiration)
    val water = of(CardThemes.strain, Glyph.WAVE)
    val caffeine = of(CardThemes.stress, Glyph.BOLT)
    val food = of(CardThemes.goals, Glyph.TARGET)
    val meds = of(CardThemes.health, Glyph.CROSS)
    val bio = of(CardThemes.health, Glyph.HEART)
}

/** Where today sits against the user's own last weeks, worded as the Biology tab does. */
fun baselineStatus(values: List<Double?>): String? {
    val present = values.filterNotNull()
    val latest = values.lastOrNull() ?: return null
    val base = present.dropLast(1)
    if (base.size < 3) return "Building baseline"
    val mean = base.average()
    val sd = kotlin.math.sqrt(base.sumOf { (it - mean) * (it - mean) } / (base.size - 1)).coerceAtLeast(1e-6)
    return when {
        latest > mean + sd -> "Above baseline"
        latest < mean - sd -> "Below baseline"
        else -> "Within baseline"
    }
}

/** A short coloured word beside a reading, like "Good" or "Low". */
data class Status(val word: String, val color: Int)

object Statuses {
    fun recovery(score: Int) = when {
        score >= 67 -> Status("Good", WidgetColors.GOOD)
        score >= 34 -> Status("OK", WidgetColors.FAIR)
        else -> Status("Low", WidgetColors.LOW)
    }

    fun sleep(performance: Int) = when {
        performance >= 85 -> Status("Good", WidgetColors.GOOD)
        performance >= 70 -> Status("OK", WidgetColors.FAIR)
        else -> Status("Short", WidgetColors.LOW)
    }

    fun strain(strain: Double) = when {
        strain < 10 -> Status("Light", WidgetColors.CALM)
        strain < 14 -> Status("Moderate", WidgetColors.FAIR)
        strain < 18 -> Status("High", 0xFFFF9A3D.toInt())
        else -> Status("All out", WidgetColors.LOW)
    }

    fun stress(level: Double) = when {
        level < 1.0 -> Status("Low", WidgetColors.GOOD)
        level < 2.0 -> Status("Medium", WidgetColors.FAIR)
        else -> Status("High", WidgetColors.LOW)
    }
}

/**
 * One widget drawing. The canvas is scaled so everything below is laid out in dp; [w] and [h] are
 * the widget's size in dp. On a clear widget every mark carries a soft dark halo so white type and
 * rings stay readable on light and dark wallpapers alike.
 */
internal class Ink(val context: Context, wDp: Float, hDp: Float, val style: WidgetStyle) {
    val scale = WidgetArt.scaleFor(context, wDp, hDp)
    val bitmap: Bitmap = Bitmap.createBitmap((wDp * scale).toInt().coerceAtLeast(1), (hDp * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = Canvas(bitmap)
    val w = bitmap.width / scale
    val h = bitmap.height / scale
    val clear = style == WidgetStyle.CLEAR
    val light = style == WidgetStyle.LIGHT

    /** Same inset on every widget; a clear widget sits a little closer to its edges. */
    val pad = if (clear) 12f else 14f
    val heading: Typeface = if (light) WidgetArt.label else WidgetArt.typeface(context)
    val body: Typeface = WidgetArt.label
    val primary = if (light) 0xFF181B22.toInt() else WidgetColors.TEXT
    val secondary = if (light) 0xFF545D70.toInt() else if (clear) 0xF0FFFFFF.toInt() else 0xFFA6A8B2.toInt()
    val tertiary = if (light) 0xFF60697B.toInt() else if (clear) 0xD1FFFFFF.toInt() else 0xFF74777F.toInt()
    val track = if (light) 0xFFE9ECF2.toInt() else if (clear) 0x52FFFFFF else 0x1FFFFFFF

    init {
        WidgetArt.card(context, c, bitmap.width.toFloat(), bitmap.height.toFloat(), scale, style)
        c.scale(scale, scale)
    }

    enum class Align { LEFT, CENTER, RIGHT }

    private fun paint(size: Float, face: Typeface, color: Int, align: Align = Align.LEFT) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.color = color
        textSize = size
        typeface = face
        textAlign = when (align) { Align.LEFT -> Paint.Align.LEFT; Align.CENTER -> Paint.Align.CENTER; Align.RIGHT -> Paint.Align.RIGHT }
    }

    fun measure(value: String, size: Float, face: Typeface = body): Float = paint(size, face, 0).measureText(value)

    /** Draws [value] at a baseline and returns its width; trims with an ellipsis past [maxWidth]. */
    fun text(
        value: String,
        x: Float,
        baseline: Float,
        size: Float,
        color: Int = primary,
        face: Typeface = body,
        align: Align = Align.LEFT,
        maxWidth: Float = Float.MAX_VALUE,
        inkTop: Int? = null,
    ): Float {
        if (maxWidth <= 0f) return 0f
        val foreground = if (light && color != primary && color != secondary && color != tertiary) {
            androidx.core.graphics.ColorUtils.blendARGB(color, primary, .51f)
        } else color
        val p = paint(size, face, foreground, align)
        // Biology-style numbers: tinted at the top, fading to the text colour at the baseline.
        if (!light) inkTop?.let { p.shader = LinearGradient(0f, baseline - size * 0.75f, 0f, baseline, it, color, Shader.TileMode.CLAMP) }
        var shown = value
        if (p.measureText(shown) > maxWidth) {
            while (shown.length > 1 && p.measureText("$shown…") > maxWidth) shown = shown.dropLast(1)
            shown = shown.trimEnd() + "…"
        }
        if (clear) {
            // A wide, soft dark glow so white type holds on a light wallpaper, then a tight shadow for crisp edges.
            val halo = paint(size, face, 0x85000000.toInt(), align).apply { maskFilter = BlurMaskFilter(max(size * 0.36f, 3.2f) * scale, BlurMaskFilter.Blur.NORMAL) }
            c.drawText(shown, x, baseline + size * 0.03f, halo)
            p.glow(this, max(size * 0.07f, 1.2f), 0.4f, 0xA6000000.toInt())
        }
        c.drawText(shown, x, baseline, p)
        return p.measureText(shown)
    }

    /** A number with a smaller unit after it ("7h 12m", "54 bpm"); shrinks to fit [maxWidth]. Returns its width. */
    fun reading(
        parts: List<Pair<String, String>>,
        x: Float,
        baseline: Float,
        size: Float,
        color: Int = primary,
        align: Align = Align.LEFT,
        maxWidth: Float = Float.MAX_VALUE,
        unitColor: Int = secondary,
        inkTop: Int? = null,
    ): Float {
        var sz = size
        fun width(sz: Float) = parts.sumOf { (n, u) ->
            (measure(n, sz, heading) + if (u.isEmpty()) 0f else sz * 0.08f + measure(u, unitSize(sz), body)).toDouble()
        }.toFloat() + (parts.size - 1) * sz * 0.22f
        while (sz > size * 0.55f && width(sz) > maxWidth) sz *= 0.94f
        val total = width(sz)
        var cx = when (align) { Align.LEFT -> x; Align.CENTER -> x - total / 2; Align.RIGHT -> x - total }
        parts.forEachIndexed { i, (n, u) ->
            cx += text(n, cx, baseline, sz, color, heading, inkTop = inkTop)
            if (u.isNotEmpty()) cx += sz * 0.08f + text(u, cx + sz * 0.08f, baseline, unitSize(sz), unitColor, body)
            if (i < parts.lastIndex) cx += sz * 0.22f
        }
        return total
    }

    fun reading(number: String, unit: String, x: Float, baseline: Float, size: Float, color: Int = primary, align: Align = Align.LEFT, maxWidth: Float = Float.MAX_VALUE, inkTop: Int? = null) =
        reading(listOf(number to unit), x, baseline, size, color, align, maxWidth, inkTop = inkTop)

    private fun unitSize(size: Float) = max(size * 0.44f, 10.5f)

    /** The widget's name at the top left with a small coloured mark, and an optional status at the right. */
    /** Top of the widget, like a Biology card: the pixel-glyph tile, the name, and a status at the right. */
    fun header(title: String, tint: Tint, status: Status? = null, baseline: Float = pad + 13.5f, right: Float = w - pad) {
        if (light) {
            val titleWidth = measure(title, 14f, heading)
            val room = right - pad - titleWidth - 8f
            if (status != null && room >= measure(status.word, 11f, heading) + 11f) {
                statusWord(status, right, baseline, 11f, Align.RIGHT)
            }
            text(title, pad, baseline, 14f, primary, heading, maxWidth = right - pad)
            return
        }
        tile(pad, baseline - 14.5f, 20f, tint)
        val statusW = status?.let { statusWord(it, right, baseline, align = Align.RIGHT) } ?: 0f
        text(title, pad + 27f, baseline, 13f, secondary, body, maxWidth = right - pad - 27f - statusW - 8f)
    }

    /** Where content starts under [header]. */
    val top: Float get() = pad + 26f

    /** The app's glyph tile: a dark rounded square with the metric's pixel glyph (tinted glass on a card). */
    fun tile(x: Float, y: Float, size: Float, tint: Tint) {
        val r = size * 0.3f
        val rect = RectF(x, y, x + size, y + size)
        if (clear) {
            c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (tint.ink and 0x00FFFFFF) or 0xE6000000.toInt(); glow(this@Ink, 3f, 0.8f, 0x59000000) })
            c.drawRoundRect(RectF(rect.left + 0.5f, rect.top + 0.5f, rect.right - 0.5f, rect.bottom - 0.5f), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f; color = 0x2EFFFFFF })
        } else {
            c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (tint.fill and 0x00FFFFFF) or 0x2E000000 })
        }
        glyph(tint.glyph, x + size * 0.24f, y + size * 0.24f, size * 0.52f, tint.fill)
    }

    /** A 3x3 pixel glyph: '#' full, '+' 60%, '.' 32%, each pixel with a small bevel highlight. */
    fun glyph(rows: List<String>, x: Float, y: Float, extent: Float, color: Int) {
        val cell = extent / rows.size
        val gap = cell * 0.1f
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { col, ch ->
                val alpha = when (ch) { '#' -> 1f; '+' -> 0.6f; '.' -> 0.32f; else -> return@forEachIndexed }
                val rect = RectF(x + col * cell + gap / 2, y + r * cell + gap / 2, x + (col + 1) * cell - gap / 2, y + (r + 1) * cell - gap / 2)
                c.drawRoundRect(rect, cell * 0.14f, cell * 0.14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.alpha = (255 * alpha).toInt() })
                c.drawRect(RectF(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.22f), Paint().apply { this.color = 0xFFFFFFFF.toInt(); this.alpha = (46 * alpha).toInt() })
            }
        }
    }

    /**
     * The Biology card sparkline: the days with data spread across, a smooth line that never
     * overshoots, a fill fading to nothing, the average as a dotted baseline, and today as a ringed dot.
     */
    fun sparkline(left: Float, top: Float, width: Float, height: Float, values: List<Double?>, color: Int) {
        val v = values.filterNotNull()
        if (v.size < 2) return
        val base = v.dropLast(1).takeIf { it.size >= 3 }?.average() ?: v.average()
        val lo = minOf(v.min(), base)
        val hi = maxOf(v.max(), base).let { if (it - lo < 1e-6) lo + 1 else it }
        val padX = 5f
        val padY = 6f
        fun x(i: Int) = left + padX + (width - padX * 2) * i / (v.size - 1)
        fun y(value: Double) = top + height - padY - ((value - lo) / (hi - lo)).toFloat() * (height - padY * 2)
        val line = Path().apply {
            moveTo(x(0), y(v[0]))
            for (k in 1 until v.size) {
                val mx = (x(k - 1) + x(k)) / 2
                cubicTo(mx, y(v[k - 1]), mx, y(v[k]), x(k), y(v[k]))
            }
        }
        val by = y(base)
        c.drawLine(left, by, left + width, by, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1f; this.color = if (clear) 0xB3FFFFFF.toInt() else 0x8074777F.toInt()
            pathEffect = DashPathEffect(floatArrayOf(2f, 3f), 0f)
        })
        val fill = Path(line).apply { lineTo(x(v.lastIndex), top + height); lineTo(x(0), top + height); close() }
        val highest = v.indices.minOf { y(v[it]) }
        c.drawPath(fill, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, highest, 0f, top + height, (color and 0x00FFFFFF) or (if (clear) 0x4D000000 else 0x33000000), color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        })
        c.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = if (clear) 2.2f else 1.8f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color
            if (clear) glow(this@Ink, 2.5f, 0.6f, 0x66000000)
        })
        val ex = x(v.lastIndex); val ey = y(v.last())
        c.drawCircle(ex, ey, 4.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; if (clear) glow(this@Ink, 2.5f, 0.6f, 0x66000000) })
        c.drawCircle(ex, ey, 2.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = if (clear) 0xFFFFFFFF.toInt() else 0xFF131418.toInt() })
    }

    /**
     * The Biology age gauge as a smile under the number: a capsule track with fine ticks, the stretch
     * between [from] and [to] lit with a gradient, and a ringed dot at [marker]. Fractions run left to right.
     */
    fun gauge(cx: Float, cy: Float, radius: Float, track: Float, from: Float, to: Float, marker: Float, colors: IntArray, majorEvery: Int = 10) {
        fun angle(f: Float) = 160f - f.coerceIn(0f, 1f) * 140f
        fun at(a: Float, rr: Float) = Math.toRadians(a.toDouble()).let { cx + rr * kotlin.math.cos(it).toFloat() to cy + rr * kotlin.math.sin(it).toFloat() }
        val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        // A pressable capsule: a small drop shadow, the track, and a highlight along its inner edge.
        listOf(1f to 0x33000000, 2.5f to 0x1A000000).forEach { (dy, a) ->
            c.drawArc(RectF(box.left, box.top + dy, box.right, box.bottom + dy), 10f, 160f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = track; strokeCap = Paint.Cap.ROUND; color = if (clear) a * 2 else a * 2
            })
        }
        c.drawArc(box, 10f, 160f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = track; strokeCap = Paint.Cap.ROUND; color = if (clear) 0x5CFFFFFF else 0xFF202227.toInt()
        })
        val inset = radius - track / 2 + 1.5f
        c.drawArc(RectF(cx - inset, cy - inset, cx + inset, cy + inset), 11f, 158f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f; strokeCap = Paint.Cap.ROUND; color = if (clear) 0x80FFFFFF.toInt() else 0x24FFFFFF
        })
        val lo = minOf(from, to); val hi = maxOf(from, to)
        // Fine ticks inside the track; the ones under the lit stretch step aside.
        val n = 40
        for (i in 0..n) {
            val f = i / n.toFloat()
            if (f in lo..hi && hi - lo > 0.01f) continue
            val major = i % majorEvery == 0
            val a = angle(f)
            val (x0, y0) = at(a, radius - track * (if (major) 0.26f else 0.16f))
            val (x1, y1) = at(a, radius + track * (if (major) 0.26f else 0.16f))
            c.drawLine(x0, y0, x1, y1, Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = if (major) 1.2f else 0.8f; strokeCap = Paint.Cap.ROUND; color = if (clear) 0x59000000 else 0x38FFFFFF })
        }
        if (hi - lo > 0.004f) {
            val (sx, _) = at(angle(lo), radius)
            val (ex, _) = at(angle(hi), radius)
            c.drawArc(box, angle(hi), angle(lo) - angle(hi), false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = track * 0.62f; strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(sx, 0f, ex, 0f, colors.first(), colors.last(), Shader.TileMode.CLAMP)
                if (clear) glow(this@Ink, 2.5f, 0.6f, 0x59000000)
            })
        }
        val (mx, my) = at(angle(marker), radius)
        c.drawCircle(mx, my, track * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); glow(this@Ink, 2.5f, 0.8f, 0x66000000) })
        c.drawCircle(mx, my, track * 0.5f - track * 0.09f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = track * 0.18f; color = colors.last() })
    }

    /** A coloured word with a dot before it. Returns its width. */
    fun statusWord(status: Status, x: Float, baseline: Float, size: Float = 12.5f, align: Align = Align.LEFT): Float {
        val dot = size * 0.26f
        val wordW = measure(status.word, size, heading)
        val total = dot * 2 + size * 0.32f + wordW
        val left = when (align) { Align.LEFT -> x; Align.CENTER -> x - total / 2; Align.RIGHT -> x - total }
        c.drawCircle(left + dot, baseline - size * 0.35f, dot, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = status.color
            if (clear) glow(this@Ink, 2f, 0.5f, 0x80000000.toInt())
        })
        text(status.word, left + dot * 2 + size * 0.32f, baseline, size, status.color, heading)
        return total
    }

    /** A ring from 12 o'clock, clockwise, with rounded ends over a soft full track. */
    fun ring(cx: Float, cy: Float, radius: Float, stroke: Float, fraction: Float, colors: IntArray, startAngle: Float = -90f, sweepAll: Float = 360f) {
        val sw = if (clear) stroke * 1.12f else stroke
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        c.drawArc(oval, startAngle, sweepAll, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND; color = track
            if (clear) glow(this@Ink, 3f, 0.6f, 0x59000000)
        })
        val p = fraction.coerceIn(0f, 1f)
        if (p < 0.004f) return
        val sweep = (sweepAll * p).coerceAtMost(sweepAll - 0.5f).coerceAtLeast(1f)
        val stops = FloatArray(colors.size) { i -> (sweep / 360f) * i / (colors.size - 1).coerceAtLeast(1) }
        val gradient = SweepGradient(cx, cy, colors + colors.last(), stops + 1f)
        gradient.setLocalMatrix(Matrix().apply { postRotate(startAngle, cx, cy) })
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND; shader = gradient
            if (clear) glow(this@Ink, 3f, 0.8f, 0x66000000)
        }
        c.drawArc(oval, startAngle, sweep, false, arc)
        // The rounded start cap sits before 0 degrees, where the gradient wraps; paint it the first colour.
        val a = Math.toRadians(startAngle.toDouble())
        c.drawCircle(cx + radius * kotlin.math.cos(a).toFloat(), cy + radius * kotlin.math.sin(a).toFloat(), sw / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colors.first() })
    }

    /** A ring [size] across with the value centred inside. */
    fun dial(cx: Float, cy: Float, size: Float, fraction: Float, colors: IntArray, value: String, unit: String, caption: String? = null) {
        val stroke = size * 0.105f
        ring(cx, cy, size / 2 - stroke * 0.65f, stroke, fraction, colors)
        val inner = size - stroke * 2.6f
        val numberSize = (size * if (value.length > 4) 0.22f else 0.27f)
        val shift = if (caption != null) -size * 0.04f else 0f
        reading(value, unit, cx, cy + numberSize * 0.36f + shift, numberSize, align = Align.CENTER, maxWidth = inner * 0.86f)
        caption?.let { text(it, cx, cy + numberSize * 0.36f + shift + size * 0.15f, max(size * 0.095f, 9.5f), tertiary, body, Align.CENTER, inner * 0.8f) }
    }

    /** A rounded progress bar; [overColor] marks the part past 100%. */
    fun bar(left: Float, top: Float, width: Float, height: Float, fraction: Float, colors: IntArray, overColor: Int? = null) {
        val r = height / 2
        val rect = RectF(left, top, left + width, top + height)
        c.drawRoundRect(rect, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = track
            if (clear) glow(this@Ink, 2.5f, 0.5f, 0x59000000)
        })
        if (fraction <= 0.001f) return
        val f = min(fraction, 1f)
        val fill = RectF(left, top, left + max(width * f, height), top + height)
        c.drawRoundRect(fill, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(fill.left, 0f, fill.right, 0f, colors.first(), colors.last(), Shader.TileMode.CLAMP)
            if (clear) glow(this@Ink, 2.5f, 0.6f, 0x59000000)
        })
        if (overColor != null && fraction > 1f) {
            val over = min(fraction - 1f, 1f) / fraction
            c.drawRoundRect(RectF(left + width * (1f - over), top, left + width, top + height), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = overColor })
        }
    }

    /** Words broken into at most [maxLines] lines no wider than [maxWidth], the last ending in an ellipsis if cut. */
    fun wrap(value: String, size: Float, face: Typeface, maxWidth: Float, maxLines: Int): List<String> {
        val p = paint(size, face, 0)
        val lines = mutableListOf<String>()
        var line = ""
        val words = value.trim().split(Regex("\\s+"))
        var i = 0
        while (i < words.size && lines.size < maxLines) {
            val next = if (line.isEmpty()) words[i] else "$line ${words[i]}"
            if (p.measureText(next) <= maxWidth || line.isEmpty()) { line = next; i++ } else { lines += line; line = "" }
        }
        if (line.isNotEmpty() && lines.size < maxLines) lines += line
        if (i < words.size && lines.isNotEmpty()) {
            var last = lines.last()
            while (last.isNotEmpty() && p.measureText("$last…") > maxWidth) last = last.dropLast(1)
            lines[lines.lastIndex] = last.trimEnd(' ', ',', '.', ';', ':') + "…"
        }
        return lines
    }

    /** Draws wrapped lines from [top] and returns the bottom of the block. */
    fun paragraph(value: String, x: Float, top: Float, size: Float, color: Int, face: Typeface, maxWidth: Float, maxLines: Int, lineHeight: Float = 1.28f, align: Align = Align.LEFT): Float {
        val lines = wrap(value, size, face, maxWidth, maxLines)
        lines.forEachIndexed { i, l -> text(l, x, top + size * 0.92f + i * size * lineHeight, size, color, face, align, maxWidth + size) }
        return top + size * lineHeight * lines.size
    }

    /**
     * A calm placeholder in the Biology "Coming up" style: the header, one short line saying when
     * this fills in, and a row of faint pixel squares where the reading will be. No dashes.
     */
    fun calm(title: String, tint: Tint, line: String): Bitmap {
        val compact = h < 100f
        val maxW = w - pad * 2
        if (compact) {
            tile(pad, (h - 30f) / 2, 30f, tint)
            val x = pad + 40f
            text(title, x, h / 2 - 3f, 13f, secondary, body, maxWidth = w - x - pad)
            text(line, x, h / 2 + 14f, 13f, primary, heading, maxWidth = w - x - pad)
            return bitmap
        }
        header(title, tint)
        val size = when { w < 150f -> 13.5f; w < 220f -> 14.5f; else -> 16f }
        val lines = wrap(line, size, heading, maxW, 3)
        val rowH = 8f
        val blockH = lines.size * size * 1.28f + 12f + rowH
        val y0 = top + (h - pad - top - blockH) / 2
        val end = paragraph(line, pad, y0, size, primary, heading, maxW, 3)
        // Faint squares where the trend will draw, every third a little brighter.
        var x = pad
        var i = 0
        val cell = rowH
        while (x + cell <= w - pad) {
            c.drawRoundRect(RectF(x, end + 12f, x + cell, end + 12f + cell), cell * 0.25f, cell * 0.25f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tint.fill; alpha = if (i % 3 == 0) (if (clear) 150 else 82) else (if (clear) 80 else 36)
            })
            x += cell + 3f; i++
        }
        return bitmap
    }
}
