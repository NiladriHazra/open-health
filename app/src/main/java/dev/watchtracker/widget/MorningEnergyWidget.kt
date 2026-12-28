package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.EnergyModel
import dev.watchtracker.domain.EnergySource
import dev.watchtracker.domain.SamsungMerge
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.min

/** No intraday level is available. Preserve gaps and never mix estimates with device scores. */
data class MorningHistory(val source: EnergySource, val week: List<Int?>) {
    init {
        require(week.size == 7 && week.last() != null && week.all { it == null || it in 0..100 })
    }
    val today: Int get() = requireNotNull(week.last())
    val delta: Int? get() = week[5]?.let { today - it }
    val label: String get() = if (source == EnergySource.SAMSUNG) "Samsung Health" else "Estimated"
}

internal fun morningHistory(days: List<DayMetrics>, today: LocalDate, zone: ZoneId): MorningHistory? {
    fun reading(date: LocalDate) = SamsungMerge.energy(
        runCatching { EnergyModel.forDay(days, date, zone) }.getOrNull(), days, date,
    )?.takeIf { it.score in 0..100 }
    val current = reading(today) ?: return null
    val previous = (6L downTo 1L).map { ago ->
        reading(today.minusDays(ago))?.takeIf { it.source == current.source }?.score
    }
    return MorningHistory(current.source, previous + current.score)
}

internal object MorningEnergyArt {
    fun draw(context: Context, w: Float, h: Float, snap: WidgetSnapshot?, style: WidgetStyle): Bitmap {
        val k = Ink(context, w, h, style)
        val width = k.w - 2 * k.pad
        val wide = width >= 225f
        val column = if (wide) width * .45f else width
        val accent = if (k.light) 0xFF11835E.toInt() else 0xFF7DE7AF.toInt()
        if (k.light) {
            val corner = min(26f, min(k.w, k.h) * .28f)
            k.c.drawRoundRect(0f, 0f, k.w, k.h, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, k.w * .3f, k.h, 0xB295E4BD.toInt(), 0x12FCFAB8, Shader.TileMode.CLAMP)
            })
        }
        val bank = snap?.morning ?: return k.emptyWidget(EmptyWidget.MORNING)
        val titleY = k.pad + 12f
        k.text("Energy Bank", k.pad, titleY, if (width < 95f) 12f else 14f, k.primary, k.heading, maxWidth = column)
        val size = if (wide) (k.h * .30f).coerceIn(26f, 46f) else (k.h * .21f).coerceIn(22f, 37f)
        val baseline = titleY + size + 4f
        k.reading(bank.today.toString(), "%",
            k.pad, baseline, size, maxWidth = column)
        val label = when {
            bank.source == EnergySource.SAMSUNG && column < 94f -> "Samsung"
            else -> bank.label
        }
        k.text(label, k.pad, baseline + 15f, 11.5f, k.secondary, maxWidth = column)
        val delta = bank.delta
        if (delta != null && wide && baseline + 38f <= k.h - k.pad) {
            val points = if (delta == 0) "Same as yesterday" else (if (delta > 0) "+" else "") + "$delta pts vs yesterday"
            k.text(points, k.pad, baseline + 37f, 11f, k.secondary, maxWidth = column)
        }
        val left = if (wide) k.pad + column + 4f else k.pad
        val slot = (k.w - k.pad - left) / 7f
        val top = if (wide) k.pad + 4f else baseline + 25f
        val labels = k.h - k.pad - top >= 33f
        val bottom = k.h - k.pad - if (labels) 14f else 0f
        if (bottom - top < 6f) return k.bitmap
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = min(6f, slot * .43f) }
        bank.week.forEachIndexed { index, score ->
            val x = left + (index + .5f) * slot
            val last = index == 6
            if (score == null) {
                paint.color = k.track
                k.c.drawPoint(x, bottom, paint)
            } else {
                val y = bottom - (bottom - top) * (score / 100f)
                paint.color = accent
                paint.alpha = if (last) 255 else 118
                if (score == 0) k.c.drawPoint(x, bottom, paint) else k.c.drawLine(x, bottom, x, y, paint)
            }
            if (labels) {
                val day = snap.date.minusDays(6L - index).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
                k.text(day, x, k.h - k.pad + 1f, 10f, if (last) k.primary else k.secondary, k.body, Ink.Align.CENTER, slot)
            }
        }
        return k.bitmap
    }
}

class MorningEnergyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val snap = WidgetSync.currentDay(context)
            val label = snap?.morning?.let { "${it.today} percent, ${it.label}" } ?: "No score yet. View energy."
            DrawnWidget("Energy Bank. Morning score. $label", openApp(context, "ENERGY")) { app, w, h ->
                MorningEnergyArt.draw(app, w, h, snap, style)
            }
        }
    }
}

class MorningEnergyWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MorningEnergyWidget()
}
