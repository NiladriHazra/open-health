package dev.watchtracker.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import dev.watchtracker.R
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeStore
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Retain a stable place for each measurement, even during calibration or partial sync. */
internal fun visibleVitals(vitals: List<VitalSnap>, width: Float): List<VitalSnap> {
    val clean = vitals.map { v -> if (v.value?.isFinite() == false) v.copy(value = null) else v }
    val capacity = (width / 41f).toInt().coerceAtLeast(1)
    return if (capacity >= clean.size) clean else clean.filter { it.value != null }.take(capacity)
}

/** A logged zero-calorie item has totals. Only a day without entries needs a prompt. */
internal fun foodTileEmptyState(eaten: Double, totals: FoodTotals?): EmptyWidget? = when {
    !eaten.isFinite() || eaten < 0 -> EmptyWidget.INVALID
    totals == null && eaten == 0.0 -> EmptyWidget.FOOD
    else -> null
}

/** Drawing for the hydration, food and health monitor widgets. */
object MoreWidgetArt {
    private fun litres(ml: Double) = if (ml >= 1000) String.format(Locale.US, "%.2f", ml / 1000).trimEnd('0').trimEnd('.') to "L" else "${ml.roundToInt()}" to "ml"
    private fun goalText(goal: Double) = String.format(Locale.US, "%.1f L", goal / 1000).replace(".0 L", " L")

    /**
     * Water so far as an open gauge, with the share done; the + (drawn by Glance at the top right)
     * logs a glass, so the header keeps clear of it.
     */
    fun hydration(context: Context, wDp: Float, hDp: Float, ml: Double, goal: Double, glasses: Int, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val frac = if (goal > 0) (ml / goal).toFloat() else 0f
        val (num, unit) = litres(ml)
        val done = frac >= 1f
        val buttonRight = k.w - k.pad - 36f
        val headerY = k.pad + 17.5f
        val compact = k.h < 104f
        val wide = k.w > k.h * 1.45f
        k.header("Water", Tints.water, if (done && !compact) Status("Done", WidgetColors.GOOD) else null, baseline = headerY, right = buttonRight)
        val pct = "${(frac * 100).roundToInt()}%"
        when {
            compact -> {
                val by = k.h - k.pad - 5f
                val vy = by - 10f
                val vw = k.reading(num, unit, k.pad, vy, 24f)
                k.text("of ${goalText(goal)} · $pct", k.pad + vw + 10f, vy, 12f, k.tertiary, maxWidth = k.w - k.pad * 2 - vw - 10f)
                k.bar(k.pad, by, k.w - k.pad * 2, 5f, frac, WidgetColors.WATER)
            }
            wide -> {
                val top = headerY + 8f
                val size = min(k.h - top - k.pad, k.w * 0.4f)
                val cx = k.pad + size / 2
                val cy = top + size / 2 + size * 0.06f
                val stroke = size * 0.1f
                k.ring(cx, cy, size / 2 - stroke, stroke, frac, WidgetColors.WATER, startAngle = 135f, sweepAll = 270f)
                k.text(pct, cx, cy + size * 0.08f, size * 0.22f, k.primary, k.heading, Ink.Align.CENTER)
                val x = k.pad + size + 16f
                val maxW = k.w - x - k.pad
                val mid = cy
                k.reading(num, unit, x, mid + 4f, 30f, maxWidth = maxW)
                k.text("of ${goalText(goal)}", x, mid + 24f, 12.5f, k.secondary, maxWidth = maxW)
                if (k.h >= 140f) k.text(if (glasses == 1) "1 glass today" else "$glasses glasses today", x, mid + 42f, 11.5f, k.tertiary, maxWidth = maxW)
            }
            else -> {
                val top = headerY + 6f
                val size = min(k.w - k.pad * 2, k.h - top - k.pad + 4f)
                val cx = k.w / 2
                val cy = top + size / 2 + size * 0.04f
                val stroke = size * 0.095f
                k.ring(cx, cy, size / 2 - stroke, stroke, frac, WidgetColors.WATER, startAngle = 135f, sweepAll = 270f)
                k.reading(num, unit, cx, cy + size * 0.06f, size * 0.25f, align = Ink.Align.CENTER, maxWidth = size * 0.62f)
                k.text("of ${goalText(goal)}", cx, cy + size * 0.06f + size * 0.15f, (size * 0.085f).coerceAtLeast(10.5f), k.secondary, k.body, Ink.Align.CENTER)
                k.text(pct, cx, cy + size / 2 - stroke * 0.2f, (size * 0.085f).coerceAtLeast(10.5f), k.tertiary, k.heading, Ink.Align.CENTER)
            }
        }
        return k.bitmap
    }

    /** Eaten against what the body uses today (Samsung Health's total), filling a bar; amber past it. */
    fun energy(context: Context, wDp: Float, hDp: Float, eaten: Double, total: Double?, style: WidgetStyle, macros: FoodTotals? = null,
               drawActions: Boolean = true): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val shortcuts = hasMealActions(wDp, hDp)
        val empty = foodTileEmptyState(eaten, macros)
        if (empty != null && !shortcuts) return k.emptyWidget(empty)
        if (shortcuts || (k.light && macros != null && k.w >= 230f && k.h >= 116f)) {
            val end = if (shortcuts) k.h - MEAL_ACTION_HEIGHT else k.h - 4f
            if (empty != null) {
                k.emptyWidget(empty, bottom = end)
            } else {
                k.header("Today’s food", Tints.food)
                k.reading(WidgetArt.fmtInt(eaten.roundToInt()), "kcal", k.w - k.pad, k.pad + 14f, 19f,
                    align = Ink.Align.RIGHT, maxWidth = k.w - 2 * k.pad - 114f)
            }
            if (macros != null && empty == null) {
                val names = listOf("Fat", "Carbs", "Protein")
                val grams = listOf(macros.fat, macros.carbs, macros.protein)
                val counts = macroDots(macros)
                val colors = listOf(0xFF86A9F8.toInt(), 0xFFEEB451.toInt(), 0xFFF17B9F.toInt())
                val col = (k.w - 2 * k.pad) / 3
                val bottom = end - 24f
                val step = min(9f, min((bottom - k.top) / 5, (col - 12f) / 5))
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in names.indices) {
                    val x = k.pad + col * (i + .5f)
                    for (j in 0 until 25) {
                        paint.color = if (j < counts[i]) colors[i] else k.track
                        k.c.drawCircle(x + (j % 5 - 2) * step, bottom - (j / 5 + .5f) * step, step * .34f, paint)
                    }
                    val value = grams[i].takeIf { it.isFinite() && it >= 0 }?.let { "${it.roundToInt()}g" } ?: "—"
                    k.text("${names[i]} $value", x, bottom + 16f, 11.5f, k.secondary, k.body, Ink.Align.CENTER, col - 2f)
                }
            }
            if (shortcuts) {
                val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = k.track; strokeWidth = 1f }
                k.c.drawLine(k.pad, end, k.w - k.pad, end, rule)
                val slot = k.w / MealWidgetAction.entries.size
                MealWidgetAction.entries.forEachIndexed { i, action ->
                    if (i > 0) k.c.drawLine(i * slot, end + 12f, i * slot, k.h - 12f, rule)
                    if (drawActions) action.draw(k.c, slot * (i + .5f), (end + k.h) / 2, k.primary)
                }
            }
            return k.bitmap
        }
        val over = total != null && eaten > total
        k.header("Food", Tints.food, if (over) Status("Over", WidgetColors.FAIR) else null)
        val maxW = k.w - k.pad * 2
        val compact = k.h < 104f
        val caption = total?.let { t ->
            val gap = (t - eaten).roundToInt()
            if (gap >= 0) "${WidgetArt.fmtInt(gap)} left of ${WidgetArt.fmtInt(t.roundToInt())} kcal" else "${WidgetArt.fmtInt(-gap)} over ${WidgetArt.fmtInt(t.roundToInt())} kcal"
        } ?: "eaten today"
        if (compact) {
            val by = k.h - k.pad - 5f
            val vy = by - 10f
            val vw = k.reading(WidgetArt.fmtInt(eaten.roundToInt()), "kcal", k.pad, vy, 24f, maxWidth = maxW * 0.55f)
            k.text(caption, k.w - k.pad, vy, 12f, k.tertiary, align = Ink.Align.RIGHT, maxWidth = maxW - vw - 10f)
            if (total != null) k.bar(k.pad, by, maxW, 5f, (eaten / total).toFloat(), WidgetColors.FOOD, overColor = WidgetColors.FAIR)
            return k.bitmap
        }
        val by = k.h - k.pad - 22f
        k.reading(WidgetArt.fmtInt(eaten.roundToInt()), "kcal", k.pad, by - 14f, 32f, maxWidth = maxW)
        if (total != null) k.bar(k.pad, by, maxW, 6f, (eaten / total).toFloat(), WidgetColors.FOOD, overColor = WidgetColors.FAIR)
        k.text(caption, k.pad, k.h - k.pad, 12f, k.tertiary, maxWidth = maxW)
        return k.bitmap
    }

    /** Last night's vitals: each one's normal range as a soft capsule, the value as a dot (amber when outside). */
    fun health(context: Context, wDp: Float, hDp: Float, vitals: List<VitalSnap>, style: WidgetStyle): Bitmap {
        val k = Ink(context, wDp, hDp, style)
        val shown = visibleVitals(vitals, k.w - 2 * k.pad)
        if (shown.isEmpty()) return k.calm("Last night", Tints.health, "No readings for last night")
        fun spread(v: VitalSnap) = if (v.mean != null && v.sd != null) (1.5 * v.sd).coerceAtLeast(abs(v.mean) * 0.03).coerceAtLeast(0.05) else null
        fun inRange(v: VitalSnap): Boolean? = v.value?.let { x -> spread(v)?.let { abs(x - v.mean!!) <= it } }
        val unusual = vitals.count { it.value?.isFinite() == true && inRange(it) == false }
        k.header("Last night", Tints.health, when {
            unusual > 0 -> Status("$unusual unusual", WidgetColors.FAIR)
            vitals.all { inRange(it) == true } -> Status("In range", WidgetColors.GOOD)
            else -> null
        })
        fun valueOf(v: VitalSnap): String {
            val x = v.value ?: return "—"
            return when (v.unit) {
                "°C" -> String.format(Locale.US, "%+.1f°", x)
                "%" -> "${x.roundToInt()}%"
                "h" -> String.format(Locale.US, "%.1fh", x)
                else -> if (v.decimals == 0) "${x.roundToInt()}" else String.format(Locale.US, "%.1f", x)
            }
        }
        val top = k.top
        val colW = (k.w - k.pad * 2) / shown.size
        val showCapsules = k.h >= 128f
        val capH = k.h - top - k.pad - 34f
        shown.forEachIndexed { i, v ->
            val cx = k.pad + colW * i + colW / 2
            val ok = inRange(v)
            val mark = when (ok) { true -> WidgetColors.GOOD; false -> WidgetColors.FAIR; null -> WidgetColors.CALM }
            if (showCapsules) {
                val capW = 9f
                val rect = RectF(cx - capW / 2, top, cx + capW / 2, top + capH)
                k.c.drawRoundRect(rect, capW / 2, capW / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = k.track
                    if (k.clear) glow(k, 2f, 0.5f, 0x40000000)
                })
                val m = v.mean; val sp = spread(v); val x = v.value
                if (x != null && m != null && sp != null) {
                    val lo = minOf(m - sp * 2.2, x); val hi = maxOf(m + sp * 2.2, x)
                    fun y(t: Double) = (rect.bottom - (t - lo) / (hi - lo) * capH).toFloat()
                    k.c.drawRoundRect(RectF(rect.left, y(m + sp), rect.right, y(m - sp)), capW / 2, capW / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB32BC48A.toInt() })
                    val cy = y(x).coerceIn(rect.top + capW / 2, rect.bottom - capW / 2)
                    k.c.drawCircle(cx, cy, capW * 0.72f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFFFFFFF.toInt()
                        if (k.clear) glow(k, 2.5f, 0.6f, 0x66000000)
                    })
                    k.c.drawCircle(cx, cy, capW * 0.72f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.4f; color = mark })
                }
                k.text(valueOf(v), cx, top + capH + 18f, 14.5f, k.primary, k.heading, Ink.Align.CENTER, colW - 2f)
                k.text(v.label, cx, top + capH + 31f, 10.5f, k.tertiary, k.body, Ink.Align.CENTER, colW - 2f)
            } else {
                val vy = top + (k.h - top - k.pad) / 2 + 2f
                k.text(valueOf(v), cx, vy, 17f, k.primary, k.heading, Ink.Align.CENTER, colW - 2f)
                val lw = k.measure(v.label, 10.5f)
                k.c.drawCircle(cx - lw / 2 - 5f, vy + 14f - 3.5f, 2.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mark })
                k.text(v.label, cx + 2.5f, vy + 14f, 10.5f, k.tertiary, k.body, Ink.Align.CENTER, colW - 8f)
            }
        }
        return k.bitmap
    }
}

private fun todaysWater(entries: List<IntakeEntry>): List<IntakeEntry> {
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    return entries.filter { it.kind == Intake.WATER && it.time.atZone(zone).toLocalDate() == today }
}

// Hydration ------------------------------------------------------------------------------------

class HydrationWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        val store = IntakeStore.get(context)
        val profile = dev.watchtracker.data.ProfileStore(context).load()
        val goal = IntakeStore.waterGoal(profile?.weightKg)
        provideContent {
            // Read inside the composition so a + tap (or a log in the app) redraws with the new total.
            val entries by store.entries.collectAsState()
            val water = todaysWater(entries)
            val ml = water.sumOf { it.amount }
            Box(GlanceModifier.fillMaxSize()) {
                DrawnWidget("Water today", openApp(context)) { ctx, w, h -> MoreWidgetArt.hydration(ctx, w, h, ml, goal, water.size, style) }
                val inset = if (style == WidgetStyle.CLEAR) 9.dp else 11.dp
                Box(GlanceModifier.fillMaxSize().padding(top = inset, end = inset), contentAlignment = Alignment.TopEnd) {
                    Image(ImageProvider(R.drawable.widget_add_water), "Add 250 ml of water", GlanceModifier.size(32.dp).clickable(actionRunCallback<AddWaterAction>()))
                }
            }
        }
    }
}

/** The widget's + button: logs 250 ml now and redraws. */
class AddWaterAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        IntakeStore.get(context).add(IntakeEntry(kind = Intake.WATER, amount = Intake.WATER.quick))
        HydrationWidget().update(context, glanceId)
        runCatching { QuickLogWidget().updateAll(context) }
    }
}

class HydrationWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HydrationWidget()
}

// Food -----------------------------------------------------------------------------------------

class EnergyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = dev.watchtracker.data.food.FoodStore(context)
        provideContent {
            val revision by WidgetSync.nutritionRevision.collectAsState()
            val entries by store.entries.collectAsState()
            val style = androidx.compose.runtime.remember(revision) { WidgetSync.style(context) }
            val totals = androidx.compose.runtime.remember(entries, revision) {
                store.forDay(LocalDate.now()).takeIf { it.isNotEmpty() }?.let { FoodTotals.of(it) }
            }
            val total = androidx.compose.runtime.remember(revision) { WidgetSync.load(context)?.forToday()?.totalKcal }
            val size = LocalSize.current
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                val description = if (totals == null) "Food today. No meals yet. Log a meal." else "Food today"
                DrawnWidget(description, openApp(context, "NUTRITION")) { ctx, w, h ->
                    MoreWidgetArt.energy(ctx, w, h, totals?.kcal ?: 0.0, total, style, totals, drawActions = false)
                }
                if (hasMealActions(size.width.value, size.height.value)) {
                    MealWidgetActions(context, if (style == WidgetStyle.LIGHT) 0xFF181B22.toInt() else WidgetColors.TEXT)
                }
            }
        }
    }
}

class EnergyWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EnergyWidget()
}

// Health monitor -------------------------------------------------------------------------------

class HealthWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val style = WidgetSync.style(context)
        provideContent {
            val vitals = WidgetSync.currentDay(context)?.vitals.orEmpty()
            DrawnWidget("Last night's vitals", openApp(context, "HEALTH")) { ctx, w, h ->
                MoreWidgetArt.health(ctx, w, h, vitals, style)
            }
        }
    }
}

class HealthWidgetReceiver : OpenWatchReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HealthWidget()
}
