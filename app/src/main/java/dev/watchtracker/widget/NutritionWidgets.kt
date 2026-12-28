package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.FoodTotals
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class NutritionTile(val title: String) {
    MACROS("Macro balance"), NET("Net energy");

    fun emptyState(food: FoodTotals?, burn: Double?): EmptyWidget? = when {
        food == null -> if (this == MACROS) EmptyWidget.MACROS else EmptyWidget.NET
        !food.kcal.isFinite() || food.kcal < 0 -> EmptyWidget.INVALID
        this == NET && netCalories(food.kcal, burn) == null -> EmptyWidget.NO_BURN
        else -> null
    }

    fun draw(context: Context, w: Float, h: Float, style: WidgetStyle, food: FoodTotals?, burn: Double?): Bitmap {
        val k = Ink(context, w, h, style)
        emptyState(food, burn)?.let { return k.emptyWidget(it) }
        requireNotNull(food)
        val width = k.w - 2 * k.pad
        if (this == MACROS && width >= 206f && k.h >= 126f) return macroBreakdown(k, food, width)
        val small = width < 114f || k.h < 140f
        val titleSize = if (small) 12f else 14f
        k.text(if (small && this == MACROS) "Macros" else title, k.pad, k.pad + titleSize, titleSize, k.secondary, k.body, maxWidth = width)
        val value = when (this) {
            MACROS -> food.kcal.roundToInt()
            NET -> requireNotNull(netCalories(food.kcal, burn))
        }
        val baseline = min(k.h - k.pad, k.pad + (k.h * .275f).coerceIn(if (small) 36f else 43f, 56f))
        val number = when {
            this == NET && value > 0 -> "+${WidgetArt.fmtInt(value)}"
            else -> WidgetArt.fmtInt(value)
        }
        k.reading(number, "kcal", k.pad, baseline, if (small) 21f else 27f, maxWidth = width)
        if (k.h - baseline < 34f) return k.bitmap
        when {
            this == MACROS -> drawMacros(k, food, baseline)
            else -> drawBalance(k, food.kcal, burn!!, value, baseline)
        }
        return k.bitmap
    }

    /** Wide launchers have room for a single energy split and three legible gram values. */
    private fun macroBreakdown(k: Ink, food: FoodTotals, width: Float): Bitmap {
        val top = k.pad
        val height = k.h - 2 * top
        val divider = top + min(78f, height * .54f)
        val cy = (top + divider) / 2 - 3f
        val radius = min(24f, (divider - top - 19f) / 2)
        val cx = k.w - k.pad - radius - 6f
        val leftRoom = width - 2 * radius - 22f
        k.text(title, k.pad, cy - 5f, 14f, k.secondary, k.body, maxWidth = leftRoom)
        k.reading(WidgetArt.fmtInt(food.kcal.roundToInt()), "kcal", k.pad, cy + 21f,
            if (height < 116f) 24f else 27f, maxWidth = leftRoom)
        val grams = listOf(food.fat, food.carbs, food.protein)
        val names = listOf("Fat", "Carbs", "Protein")
        val hues = intArrayOf(0xFF6296F4.toInt(), 0xFFFFAB33.toInt(), 0xFFFD6D9A.toInt())
        val parts = macroFractions(food)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * .42f
        paint.color = k.track
        k.c.drawCircle(cx, cy, radius, paint)
        var start = -90f
        val column = width / 3
        val center = (divider + k.h - k.pad) / 2 + 1f
        for (i in grams.indices) {
            val color = hues[i]
            val sweep = (parts[i] * 360.0).toFloat()
            if (sweep > 0f) {
                val gap = if (sweep >= 360f) 0f else min(4f, sweep * .1f)
                paint.shader = LinearGradient(cx, cy - radius, cx, cy + radius,
                    ColorUtils.blendARGB(color, 0xFFFFFFFF.toInt(), .24f), color, Shader.TileMode.CLAMP)
                k.c.drawArc(cx - radius, cy - radius, cx + radius, cy + radius,
                    start + gap / 2, sweep - gap, false, paint)
                start += sweep
            }
            val mid = k.pad + (i + .5f) * column
            val label = ColorUtils.blendARGB(color, k.primary, if (k.light) .42f else .24f)
            k.text(names[i], mid, center - 5f, if (column < 76f) 12f else 13f,
                label, k.body, Ink.Align.CENTER, column - 5f)
            val amount = grams[i].takeIf { it.isFinite() && it >= 0 }?.roundToInt()
            k.reading(amount?.let(WidgetArt::fmtInt) ?: "—", if (amount == null) "" else "g", mid, center + 15f,
                if (column < 76f) 16f else 18f, align = Ink.Align.CENTER, maxWidth = column - 6f)
        }
        paint.shader = null
        paint.color = k.track
        paint.strokeWidth = 1f
        k.c.drawLine(k.pad, divider, k.w - k.pad, divider, paint)
        return k.bitmap
    }

    private fun drawMacros(k: Ink, food: FoodTotals, baseline: Float) {
        val colors = intArrayOf(0xFF719FFD.toInt(), 0xFFFFB13E.toInt(), 0xFFFF679F.toInt())
        val grams = doubleArrayOf(food.fat, food.carbs, food.protein)
        val counts = macroDots(food)
        val col = (k.w - 2 * k.pad) / 3
        val bottom = k.h - k.pad
        val names = if (col < 40f) listOf("Fat", "Carb", "Prot") else listOf("Fat", "Carbs", "Protein")
        val label = if (col < 44f) 10f else 11.5f
        val step = min(7f, min((col - 4) / 5f, (bottom - baseline - 35f) / 5f))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in grams.indices) {
            val x = k.pad + col * (i + .5f)
            if (step >= 2.5f) {
                for (j in 0 until 25) {
                    paint.color = if (j < counts[i]) colors[i] else k.track
                    k.c.drawCircle(x + (j % 5 - 2) * step, bottom - 30f - (j / 5 + .5f) * step, step * .355f, paint)
                }
            }
            if (bottom - baseline > 28f) k.text(names[i], x, bottom - 14f, label, colors[i], k.body, Ink.Align.CENTER, col)
            val amount = grams[i].takeIf { it.isFinite() && it >= 0 }?.let { "${it.roundToInt()}g" } ?: "—"
            k.text(amount, x, bottom, label, if (bottom - baseline > 28f) k.primary else colors[i], k.body, Ink.Align.CENTER, col)
        }
    }

    private fun drawBalance(k: Ink, eaten: Double, burn: Double, net: Int, baseline: Float) {
        val width = k.w - 2 * k.pad
        val orange = 0xFFFF9C37.toInt()
        val blue = 0xFF8883FF.toInt()
        val end = k.h - k.pad
        val limit = max(500L, (abs(net.toLong()) + 499) / 500 * 500)
        val bar = end - 21f
        if (bar - baseline > 37f && width >= 104f) {
            listOf("Burned" to burn, "Eaten" to eaten).forEachIndexed { i, (label, amount) ->
                val x = if (i == 0) k.pad else k.w - k.pad
                val align = if (i == 0) Ink.Align.LEFT else Ink.Align.RIGHT
                k.text(label, x, bar - 24f, 11f, k.secondary, k.body, align, width / 2)
                k.text(WidgetArt.fmtInt(amount.roundToInt()), x, bar - 10f, 13f, if (i == 0) orange else blue, k.body, align, width / 2)
            }
        }
        if (bar - baseline > 11f) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(k.pad, 0f, k.w - k.pad, 0f, intArrayOf(orange, k.track, blue), null, Shader.TileMode.CLAMP)
            k.c.drawRoundRect(k.pad, bar - 3f, k.w - k.pad, bar + 3f, 3f, 3f, p)
            p.shader = null
            val x = k.w / 2f + net.toFloat() / limit * (width / 2 - 4f)
            p.color = k.primary
            k.c.drawCircle(x, bar, 5f, p)
            p.color = if (k.light) 0xFFFFFFFF.toInt() else 0xFF202026.toInt()
            k.c.drawCircle(x, bar, 2.5f, p)
            k.text("−$limit", k.pad, end, 10f, k.secondary, maxWidth = width / 2)
            k.text("+$limit", k.w - k.pad, end, 10f, k.secondary, k.body, Ink.Align.RIGHT, width / 2)
            if (width >= 115f) k.text("0", k.w / 2, end, 10f, k.secondary, k.body, Ink.Align.CENTER)
        } else {
            k.text(if (net < 0) "Deficit" else if (net > 0) "Surplus" else "Balanced", k.pad, end, 12f, k.secondary)
        }
    }
}

internal fun netCalories(food: Double?, burn: Double?): Int? {
    if (food == null || burn == null || !food.isFinite() || food < 0 || !burn.isFinite() || burn <= 0) return null
    return (food - burn).roundToInt()
}

// Each dot represents four percent of the energy supplied by these macros.
internal fun macroFractions(food: FoodTotals): List<Double> {
    val energy = listOf(food.fat * 9, food.carbs * 4, food.protein * 4)
    val total = energy.sum()
    if (!total.isFinite() || total <= 0 || energy.any { it < 0 }) return listOf(0.0, 0.0, 0.0)
    return energy.map { it / total }
}

internal fun macroDots(food: FoodTotals): List<Int> = macroFractions(food).map { (it * 25).roundToInt() }

internal abstract class NutritionWidget(private val tile: NutritionTile) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = FoodStore(context)
        provideContent {
            val revision by WidgetSync.nutritionRevision.collectAsState()
            val entries by store.entries.collectAsState()
            val style = remember(revision) { WidgetSync.style(context) }
            val food = remember(entries, revision) {
                store.forDay(LocalDate.now()).takeIf { it.isNotEmpty() }?.let { FoodTotals.of(it) }
            }
            val burn = remember(revision) {
                if (tile == NutritionTile.NET) WidgetSync.load(context)?.forToday()?.totalKcal else null
            }
            val description = tile.emptyState(food, burn)?.let { "${it.caption}. ${it.prompt}." } ?: when {
                tile == NutritionTile.MACROS && food != null -> {
                    fun grams(value: Double) = if (value.isFinite() && value >= 0) "${value.roundToInt()} g" else "unavailable"
                    "Fat ${grams(food.fat)}, carbs ${grams(food.carbs)}, protein ${grams(food.protein)}"
                }
                else -> netCalories(food?.kcal, burn)?.let { "$it kcal" } ?: "No burn data"
            }
            DrawnWidget("${tile.title}. $description", openApp(context, "NUTRITION")) { ctx, w, h ->
                tile.draw(ctx, w, h, style, food, burn)
            }
        }
    }
}

internal class MacroWidget : NutritionWidget(NutritionTile.MACROS)
internal class NetWidget : NutritionWidget(NutritionTile.NET)

class MacroWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MacroWidget()
}

class NetWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NetWidget()
}
