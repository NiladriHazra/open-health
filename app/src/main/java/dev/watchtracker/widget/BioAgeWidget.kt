package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** Biological age, drawn like the top of the Biology tab: the number over its gauge, and what moves it. */
object BioAgeArt {
    private const val YOUNGER = 0xFF2BC48A.toInt()
    private const val OLDER = 0xFFF2A33A.toInt()

    private fun ink(delta: Double) = if (delta <= 0) YOUNGER else OLDER
    private fun years(y: Double) = String.format(Locale.US, "%.1f years %s", abs(y), if (y <= 0) "younger" else "older")
    private fun signed(y: Double) = when {
        abs(y) < 0.05 -> "0.0"
        y > 0 -> String.format(Locale.US, "+%.1f", y)
        else -> String.format(Locale.US, "%.1f", y)
    }

    fun draw(context: Context, wDp: Float, hDp: Float, bio: BioSnap, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val color = ink(bio.delta)
        val number = String.format(Locale.US, "%.1f", bio.biological)
        val change = bio.weekAgo?.let { bio.biological - it }
        if (k.h < 104f) {
            k.tile(k.pad, (k.h - 30f) / 2, 30f, Tints.bio)
            val x = k.pad + 40f
            val vw = k.reading(number, "", x, k.h / 2 + 11f, 32f, inkTop = color)
            k.text("Biological age", x + vw + 12f, k.h / 2 - 2f, 12.5f, k.secondary)
            k.text(years(bio.delta), x + vw + 12f, k.h / 2 + 14f, 13.5f, color, k.heading, maxWidth = k.w - x - vw - 12f - k.pad)
            return k.bitmap
        }
        k.header("Biological age", Tints.bio)
        val wide = k.w > k.h * 1.45f
        val areaW = if (wide) min(k.w * 0.52f, (k.h - k.top - k.pad) * 1.5f) else k.w - k.pad * 2
        val areaH = k.h - k.top - k.pad
        val track = (areaW * 0.085f).coerceIn(9f, 24f)
        val r = min((areaW - track) / 1.97f, (areaH - track / 2) / 1.24f)
        val cx = k.pad + areaW / 2
        val cy = k.top + (areaH - r * 1.24f - track / 2) / 2 + r * 0.24f
        // Ten years either side of the calendar age, the stretch between them lit.
        val lo = bio.chronological - 10.0
        fun f(v: Double) = ((v - lo) / 20.0).toFloat()
        val colors = if (bio.delta <= 0) intArrayOf(0xFF8BE3B9.toInt(), YOUNGER) else intArrayOf(0xFFF7C77A.toInt(), OLDER)
        k.gauge(cx, cy, r, track, f(bio.chronological.toDouble()), f(bio.biological), f(bio.biological), colors)
        val numberSize = (r * 0.56f).coerceAtMost(60f)
        val ny = cy + numberSize * 0.3f
        k.reading(number, "", cx, ny, numberSize, align = Ink.Align.CENTER, maxWidth = r * 1.5f, inkTop = color)
        if (!wide) {
            if (cy + r - track / 2 - ny >= 18f) k.text(years(bio.delta), cx, ny + 16f, 12f, color, k.heading, Ink.Align.CENTER, r * 1.5f)
            return k.bitmap
        }
        k.text("${bio.chronological}", cx, cy + r + track / 2 + 2f, 10.5f, k.tertiary, k.body, Ink.Align.CENTER)
        // Wide: the years line, the change since last week, and each group's push.
        val x = k.pad + areaW + 18f
        val maxW = k.w - x - k.pad
        var y = k.top + 16f
        k.text(years(bio.delta), x, y, 15f, color, k.heading, maxWidth = maxW)
        if (change != null) {
            y += 22f
            weekPill(k, x, y, change, maxW)
        }
        val groups = bio.groups.filter { abs(it.second) >= 0.05 }.sortedByDescending { abs(it.second) }
        val rowH = 17f
        y += 12f
        groups.forEach { (label, yrs) ->
            if (y + rowH > k.h - k.pad + 2f) return@forEach
            y += rowH
            val c = ink(yrs)
            k.c.drawCircle(x + 3f, y - 4f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = c })
            k.text(label, x + 11f, y, 12f, k.secondary, maxWidth = maxW * 0.6f)
            k.text("${signed(yrs)} yrs", x + maxW, y, 12f, c, k.heading, Ink.Align.RIGHT)
        }
        return k.bitmap
    }

    /** "▲ +0.3 from last week" with the Biology tab's small rounded triangle. */
    private fun weekPill(k: Ink, x: Float, baseline: Float, change: Double, maxW: Float) {
        val up = change > 0.05
        val color = if (up) OLDER else YOUNGER
        val tw = 9f; val th = 8f
        val ty = baseline - 9f
        val path = Path().apply {
            if (up) { moveTo(x + tw / 2, ty); lineTo(x + tw, ty + th); lineTo(x, ty + th) } else { moveTo(x, ty); lineTo(x + tw, ty); lineTo(x + tw / 2, ty + th) }
            close()
        }
        k.c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; pathEffect = CornerPathEffect(1.8f); if (k.clear) glow(k, 2f, 0.5f, 0x80000000.toInt()) })
        k.text("${signed(change)} from last week", x + tw + 7f, baseline, 12f, k.primary, maxWidth = maxW - tw - 7f)
    }
}

class BioAgeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val bio = WidgetSync.currentBio(context)
            DrawnWidget("Biological age", openApp(context)) { ctx, w, h ->
                if (bio == null) Ink(ctx, w, h, style).calm("Biological age", Tints.bio, "Shows after a few days with your watch")
                else BioAgeArt.draw(ctx, w, h, bio, style)
            }
        }
    }
}

class BioAgeWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BioAgeWidget()
}
