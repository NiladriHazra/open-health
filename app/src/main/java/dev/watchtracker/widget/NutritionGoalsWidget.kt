package dev.watchtracker.widget

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.runtime.*
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.food.Macro
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

internal data class NutritionTargets(val calories: Int, val grams: Map<Macro, Int>) {
    companion object {
        fun read(prefs: SharedPreferences): NutritionTargets = NutritionTargets(
            prefs.getInt("calorie_goal", 0).coerceAtLeast(0),
            Macro.entries.associateWith { prefs.getInt(it.name, 0) }.filterValues { it > 0 },
        )
    }
}

/** A missing log is different from a logged day with zero energy. */
internal fun nutritionWeek(entries: List<FoodEntry>, today: LocalDate, zone: ZoneId): List<FoodTotals?> {
    val start = today.minusDays(6)
    val first = start.atStartOfDay(zone).toInstant()
    val byDate = entries.asSequence().filter { it.time >= first }
        .groupBy { it.time.atZone(zone).toLocalDate() }
    return List(7) { i -> byDate[start.plusDays(i.toLong())]?.let { FoodTotals.of(it) } }
}

internal fun goalBalance(value: Double?, goal: Int, unit: String): String {
    if (value == null || !value.isFinite() || value < 0) return "No logs"
    if (goal <= 0) return "${WidgetArt.fmtInt(value.roundToInt())} $unit"
    val diff = (value - goal).roundToInt()
    return if (diff == 0) "Reached" else "${WidgetArt.fmtInt(abs(diff))} $unit ${if (diff < 0) "left" else "over"}"
}

internal object NutritionGoalsArt {
    fun draw(context: Context, w: Float, h: Float, style: WidgetStyle, today: LocalDate,
             week: List<FoodTotals?>, goals: NutritionTargets): Bitmap {
        val k = Ink(context, w, h, style)
        val width = k.w - k.pad * 2
        val food = week.lastOrNull()
        if (week.none { it != null }) return k.emptyWidget(EmptyWidget.GOALS)
        val top = k.pad + 13f
        val leftRoom = width * .51f
        k.text(if (goals.calories > 0) "Calories" else "Calories logged", k.pad, top,
            14f, k.primary, k.heading, maxWidth = leftRoom)
        val balance = if (food == null) "No meals today" else goalBalance(food.kcal, goals.calories, "kcal")
        val titleSize = min(22f, leftRoom / k.measure(balance, 22f, k.heading) * 22f)
        k.text(balance, k.pad, top + 24f, titleSize, k.primary, k.heading, maxWidth = leftRoom)
        val x = k.pad + leftRoom + 8f
        val step = (width - leftRoom - 8f) / 7
        val cap = maxOf(1.0, goals.calories.toDouble(), week.mapNotNull { it?.kcal }.maxOrNull() ?: 0.0)
        val barHeight = min(41f, k.h * .215f)
        val bottom = k.pad + barHeight
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val tint = if (k.light) 0xFF756CCE.toInt() else 0xFFAEA6FF.toInt()
        week.forEachIndexed { i, row ->
            val cx = x + step * (i + .5f)
            val amount = row?.kcal?.takeIf { it.isFinite() && it >= 0 }
            paint.color = if (amount == null) k.track else tint
            if (amount == null || amount == 0.0) k.c.drawCircle(cx, bottom, 1.6f, paint)
            else {
                paint.alpha = if (i == 6) 255 else 105
                k.c.drawRoundRect(cx - step * .32f, bottom - (amount / cap).toFloat() * barHeight,
                    cx + step * .32f, bottom, 2f, 2f, paint)
            }
            val day = today.minusDays(6L - i).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault())
            k.text(day, cx, bottom + 12f, 9.5f, k.secondary, k.body, Ink.Align.CENTER, step)
        }
        if (goals.calories > 0) {
            val targetY = bottom - (goals.calories / cap).toFloat() * barHeight
            paint.color = tint
            paint.strokeWidth = 1f
            paint.pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
            k.c.drawLine(x, targetY, k.w - k.pad, targetY, paint)
        }
        val divider = bottom + 20f
        k.c.drawLine(k.pad, divider, k.w - k.pad, divider, Paint().apply { color = k.track; strokeWidth = .9f })
        if (food == null) {
            k.foodPromptBelowHistory(divider)
            return k.bitmap
        }
        val available = k.h - k.pad - divider
        val column = width / 3
        // Reserve the full two text baselines below the gauge even in a 2-row launcher slot.
        val radius = minOf(24f, (column - 12f) / 2, available - 36f)
        val showArcs = radius >= 15f && goals.grams.values.any { it > 0 }
        val axisY = divider + (available + radius - 27f) / 2
        Macro.entries.reversed().forEachIndexed { i, macro ->
            val cx = k.pad + column * (i + .5f)
            val value = macro.total(food).takeIf { it.isFinite() && it >= 0 }
            val target = goals.grams[macro] ?: 0
            val color = when (macro) {
                Macro.FAT -> 0xFF669FEF.toInt()
                Macro.CARBS -> 0xFFF2AA36.toInt()
                Macro.PROTEIN -> 0xFFF2799E.toInt()
            }
            if (showArcs && target > 0) {
                k.ring(cx, axisY, radius, 4.5f, value?.let { (it / target).toFloat() } ?: 0f,
                    intArrayOf(color, androidx.core.graphics.ColorUtils.blendARGB(color, 0xFFFFFFFF.toInt(), .27f)),
                    startAngle = 180f, sweepAll = 180f)
            }
            val y = if (showArcs) axisY + 13f else divider + available / 2 - 3f
            k.text(macro.label, cx, y, 11f, k.secondary, k.body, Ink.Align.CENTER, column)
            k.text(goalBalance(value, target, "g"), cx, y + 14f, if (column < 84f) 11f else 13f,
                k.primary, k.heading, Ink.Align.CENTER, column - 1f)
        }
        return k.bitmap
    }
}

class NutritionGoalsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = FoodStore(context)
        val prefs = context.getSharedPreferences("nutrition_goals", Context.MODE_PRIVATE)
        provideContent {
            val revision by WidgetSync.nutritionRevision.collectAsState()
            val entries by store.entries.collectAsState()
            val style = remember(revision) { WidgetSync.style(context) }
            var goals by remember(prefs, revision) { mutableStateOf(NutritionTargets.read(prefs)) }
            DisposableEffect(prefs, revision) {
                val change = SharedPreferences.OnSharedPreferenceChangeListener { settings, _ ->
                    goals = NutritionTargets.read(settings)
                }
                prefs.registerOnSharedPreferenceChangeListener(change)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(change) }
            }
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val history = remember(entries, revision, today) { nutritionWeek(entries.orEmpty(), today, zone) }
            val summary = history.last()?.let { goalBalance(it.kcal, goals.calories, "kcal") }
                ?: "No meals today. Log a meal."
            DrawnWidget("Nutrition goals. $summary", openApp(context, "NUTRITION")) { app, w, h ->
                NutritionGoalsArt.draw(app, w, h, style, today, history, goals)
            }
        }
    }
}

class NutritionGoalsWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NutritionGoalsWidget()
}
