package dev.watchtracker.widget

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.util.Log
import dev.watchtracker.data.meds.Dose
import dev.watchtracker.data.meds.Medicine
import dev.watchtracker.domain.AiPlan
import dev.watchtracker.ui.food.Macro
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Test-only: draws every widget with sample data (never shipped) at launcher sizes, on a light, a
 * mid-tone and a dark wallpaper, and writes contact sheets plus picker previews as PNGs to
 * /sdcard/Android/data/dev.watchtracker/files/widget-renders.
 */
class WidgetRenderInstrumentation : Instrumentation() {
    // -e only morning,goals renders a focused set without re-drawing every wallpaper.
    private var only: Set<String>? = null
    private var pin: String? = null
    private var refresh = false
    private var clearStyle = false
    private var setStyle: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        only = arguments?.getString("only")?.split(',')?.toSet()
        pin = arguments?.getString("pin")
        refresh = arguments?.getString("refresh") != null
        clearStyle = arguments?.getString("clearStyle") != null
        setStyle = arguments?.getString("style")
        start()
    }

    override fun onStart() {
        val result = Bundle()
        if (refresh) {
            // Test-only: forget the stored style (to see the default) and redraw every placed widget.
            if (clearStyle) targetContext.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().remove("style").commit()
            setStyle?.let { kotlinx.coroutines.runBlocking { WidgetSync.setStyle(targetContext, WidgetStyle.valueOf(it)) } }
            kotlinx.coroutines.runBlocking { WidgetSync.refreshAll(targetContext) }
            result.putString("style", WidgetSync.style(targetContext).name)
            finish(Activity.RESULT_OK, result)
            return
        }
        pin?.let { name ->
            // Asks the launcher to place one widget (the launcher shows its own Add prompt).
            val ok = android.appwidget.AppWidgetManager.getInstance(targetContext)
                .requestPinAppWidget(android.content.ComponentName(targetContext, "dev.watchtracker.widget.$name"), null, null)
            result.putString("pinned", ok.toString())
            finish(Activity.RESULT_OK, result)
            return
        }
        try {
            render(targetContext)
            result.putString("result", "ok")
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            Log.e("WidgetRender", "failed", e)
            result.putString("error", Log.getStackTraceString(e))
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun render(context: Context) {
        val out = File(context.getExternalFilesDir(null), "widget-renders").apply { deleteRecursively(); mkdirs() }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val bed = today.minusDays(1).atTime(23, 18).atZone(zone).toInstant().toEpochMilli()
        val wake = today.atTime(6, 52).atZone(zone).toInstant().toEpochMilli()
        val stages = listOf(
            0 to 6 to "AWAKE", 6 to 32 to "LIGHT", 32 to 88 to "DEEP", 88 to 140 to "LIGHT", 140 to 168 to "REM", 168 to 175 to "AWAKE",
            175 to 230 to "LIGHT", 230 to 262 to "DEEP", 262 to 310 to "REM", 310 to 360 to "LIGHT", 360 to 402 to "REM", 402 to 430 to "LIGHT", 430 to 454 to "AWAKE",
        ).map { (r, s) -> StageBlock(r.first, r.second, s) }
        val stress = (7 * 4 until 15 * 4).map { q ->
            val m = q * 15
            StressDot(m, (0.6 + 0.9 * kotlin.math.sin(q / 3.0) * kotlin.math.sin(q / 7.0) + if (q in 44..50) 1.1 else 0.0).coerceIn(0.1, 2.9))
        }.filterNot { it.minute in 12 * 60..12 * 60 + 50 }
        val full = WidgetSnapshot(
            date = today, recovery = 72, strain = 11.4, sleepPerformance = 86, sleepMinutes = 412, hrv = 61, restingHr = 54, steps = 8463,
            updatedAtMillis = System.currentTimeMillis(), activeKcal = 412.0, totalKcal = 2310.0,
            morning = MorningHistory(dev.watchtracker.domain.EnergySource.ESTIMATE, listOf(62, 77, 58, 67, 84, 72, 79)),
            vitals = listOf(
                VitalSnap("Breath", "rpm", 14.2, 14.0, 0.4, 1), VitalSnap("RHR", "bpm", 54.0, 55.0, 2.0, 0), VitalSnap("HRV", "ms", 61.0, 55.0, 6.0, 0),
                VitalSnap("SpO2", "%", 96.0, 97.0, 0.5, 0), VitalSnap("Temp", "°C", 0.6, 0.0, 0.2, 1), VitalSnap("Sleep", "h", 6.9, 7.2, 0.5, 1),
            ),
            sleepStartMillis = bed, sleepEndMillis = wake, sleepNeedMinutes = 465,
            stageMinutes = mapOf("DEEP" to 88L, "REM" to 122L, "LIGHT" to 202L, "AWAKE" to 37L), hypnogram = stages,
            stressNow = stress.last().level, stressAtMillis = today.atTime(14, 40).atZone(zone).toInstant().toEpochMilli(), stressAvg = 1.1, stressLine = stress,
            distanceM = 6230.0, workouts = 1, baselineRhr = 56.0, baselineHrv = 53.0,
            history = mapOf(
                Trend.RECOVERY to wave(30, 58.0, 14.0, 72.0), Trend.HRV to wave(30, 54.0, 6.0, 61.0), Trend.RHR to wave(30, 56.0, 2.0, 54.0),
                Trend.SLEEP to wave(30, 7.0, 0.6, 6.9), Trend.STEPS to wave(30, 8200.0, 2400.0, 8463.0), Trend.STRAIN to wave(30, 10.0, 3.0, 11.4),
            ),
        )
        val bio = BioSnap(30, 30.4, 30.7, 62, today, listOf("Sleep" to -0.8, "Activity" to 0.9, "Fitness" to 0.5, "Lifestyle" to -0.2))
        val bioYoung = BioSnap(34, 31.6, 31.9, 74, today, listOf("Sleep" to -1.2, "Activity" to -0.9, "Fitness" to -0.4, "Lifestyle" to 0.1))
        val morning = WidgetSnapshot(today, null, 0.4, null, null, null, null, 312, System.currentTimeMillis(), calibrating = false)
        val empty = WidgetSnapshot(today, null, null, null, null, null, null, null, System.currentTimeMillis())
        val plan = AiPlan(
            headline = "Recovery is solid at 72%, so a moderate session fits today.",
            strainTarget = 10.0..13.0, strainWhy = null, bedtime = LocalTime.of(23, 0), wakeTime = LocalTime.of(7, 0), sleepWhy = null,
            recoveryInsight = null, strainInsight = null, sleepInsight = null, stressInsight = null,
            focus = listOf("Zone 2 ride for 40 minutes before 6 PM", "Two litres of water by dinner", "Lights out by 11 PM"), healthFlags = emptyList(),
        )
        val med = Medicine(name = "Vitamin D", dose = "1000 IU", times = listOf(LocalTime.of(9, 0), LocalTime.of(21, 0)), color = 0xFF3B82F6)
        val nextDose = DailyWidgetArt.Meds.Next(Dose(med, today, LocalTime.of(21, 0)), taken = 1, total = 2, due = DailyWidgetArt.Due.NOW, canMark = true)

        val square = 170f to 170f
        val wide1 = 350f to 82f
        val wide2 = 350f to 170f
        val big = 350f to 350f
        val small1 = 170f to 82f
        val sizes = listOf(square, wide2, wide1, big)
        data class W(val name: String, val sizes: List<Pair<Float, Float>>, val draw: (Context, Float, Float, WidgetStyle) -> Bitmap)
        val sampleMacros = dev.watchtracker.data.food.FoodTotals(1480.0, 80.0, 155.0, 60.0, 0.0, 0.0, 0.0)
        val targets = NutritionTargets(2100, mapOf(Macro.FAT to 55, Macro.CARBS to 240, Macro.PROTEIN to 110))
        val foodWeek = listOf(1740.0, 1520.0, null, 2150.0, 1840.0, 1710.0, 1480.0)
            .map { kcal -> kcal?.let { sampleMacros.copy(kcal = it) } }
        val widgets = listOf(
            W("today", listOf(wide2, wide1, square, big)) { c, w, h, s -> WidgetArt.today(c, w, h, full, s) },
            W("today_morning", listOf(wide2, square)) { c, w, h, s -> WidgetArt.today(c, w, h, morning, s) },
            W("morning", listOf(square, 110f to 120f, wide2)) { c, w, h, s -> MorningEnergyArt.draw(c, w, h, full, s) },
            W("morning_empty", listOf(square, 110f to 120f, 170f to 220f, wide2)) { c, w, h, s -> MorningEnergyArt.draw(c, w, h, empty, s) },
            W("goals", listOf(wide2, 240f to 130f)) { c, w, h, s -> NutritionGoalsArt.draw(c, w, h, s, today, foodWeek, targets) },
            W("goals_empty", listOf(wide2, 240f to 130f, 350f to 220f)) { c, w, h, s -> NutritionGoalsArt.draw(c, w, h, s, today, List(7) { null }, targets) },
            W("goals_recent", listOf(wide2, 240f to 130f)) { c, w, h, s ->
                NutritionGoalsArt.draw(c, w, h, s, today, foodWeek.dropLast(1) + listOf(null), targets)
            },
            W("recovery", listOf(square, wide2, big)) { c, w, h, s -> WidgetArt.recovery(c, w, h, full, s) },
            W("recovery_empty", listOf(square, wide1)) { c, w, h, s -> WidgetArt.recovery(c, w, h, empty, s) },
            W("stats", listOf(wide1, wide2, square)) { c, w, h, s -> WidgetArt.stats(c, w, h, full, s, 10_000) },
            W("hydration", listOf(square, wide2, wide1, small1)) { c, w, h, s ->
                overlay(c, MoreWidgetArt.hydration(c, w, h, 1250.0, 2300.0, 5, s), w) { cv -> icon(c, cv, dev.watchtracker.R.drawable.widget_add_water, w - inset(s) - 32f, inset(s), 32f) }
            },
            W("macro", listOf(square, 110f to 120f, wide2)) { c, w, h, s -> NutritionTile.MACROS.draw(c, w, h, s, sampleMacros, null) },
            W("net", listOf(square, 110f to 120f, wide2)) { c, w, h, s -> NutritionTile.NET.draw(c, w, h, s, sampleMacros, 1725.0) },
            W("macro_empty", listOf(square, 110f to 120f, wide2)) { c, w, h, s -> NutritionTile.MACROS.draw(c, w, h, s, null, null) },
            W("net_empty", listOf(square, 110f to 120f, wide2)) { c, w, h, s -> NutritionTile.NET.draw(c, w, h, s, sampleMacros, null) },
            W("net_no_meals", listOf(square, wide2)) { c, w, h, s -> NutritionTile.NET.draw(c, w, h, s, null, 1725.0) },
            W("energy", listOf(wide1, wide2, square)) { c, w, h, s -> MoreWidgetArt.energy(c, w, h, 1480.0, 2310.0, s, sampleMacros) },
            W("energy_empty", listOf(110f to 60f, small1, wide1, 240f to 140f, wide2)) { c, w, h, s -> MoreWidgetArt.energy(c, w, h, 0.0, 2310.0, s) },
            W("health_partial", listOf(wide2, square)) { c, w, h, s ->
                MoreWidgetArt.health(c, w, h, full.vitals.map { if (it.label == "Sleep") it else it.copy(value = null) }, s)
            },
            W("health", listOf(wide2, wide1, big)) { c, w, h, s -> MoreWidgetArt.health(c, w, h, full.vitals, s) },
            W("sleep", listOf(square, wide2, wide1, big)) { c, w, h, s -> DailyWidgetArt.sleep(c, w, h, full, s) },
            W("sleep_empty", listOf(square, wide1)) { c, w, h, s -> DailyWidgetArt.sleep(c, w, h, empty, s) },
            W("stress", listOf(square, wide2, wide1)) { c, w, h, s -> DailyWidgetArt.stress(c, w, h, full, s) },
            W("stress_empty", listOf(wide2)) { c, w, h, s -> DailyWidgetArt.stress(c, w, h, empty, s) },
            W("stress_partial", listOf(wide2)) { c, w, h, s ->
                DailyWidgetArt.stress(c, w, h, full.copy(stressLine = stress.filterNot { it.minute in 540..720 }), s)
            },
            W("activity", listOf(square, wide2, wide1, big)) { c, w, h, s -> DailyWidgetArt.activity(c, w, h, full, 10_000, s) },
            W("atom", listOf(wide1, wide2, square)) { c, w, h, s -> DailyWidgetArt.atom(c, w, h, plan, s) },
            W("atom_empty", listOf(wide1)) { c, w, h, s -> DailyWidgetArt.atom(c, w, h, null, s) },
            W("quicklog", listOf(wide1, wide2, 260f to 82f)) { c, w, h, s ->
                overlay(c, DailyWidgetArt.quickLog(c, w, h, 1250.0, 2300.0, 150.0, java.time.Instant.now().minusSeconds(7200), s), w) { cv ->
                    val e = inset(s) + 3f
                    icon(c, cv, dev.watchtracker.R.drawable.widget_add_water, w / 2 - e - 34f, h / 2 - 17f, 34f)
                    icon(c, cv, dev.watchtracker.R.drawable.widget_add_caffeine, w - e - 34f, h / 2 - 17f, 34f)
                }
            },
            W("medicine", listOf(square, wide1, wide2)) { c, w, h, s ->
                overlay(c, DailyWidgetArt.medicine(c, w, h, nextDose, s), w) { cv ->
                    val e = inset(s) + 3f
                    val b = DailyWidgetArt.takenButton(c, med.color.toInt())
                    val x = if (h < 104f) w - e - DailyWidgetArt.MED_BUTTON_W else e
                    cv.drawBitmap(b, null, RectF(x, h - e - DailyWidgetArt.MED_BUTTON_H, x + DailyWidgetArt.MED_BUTTON_W, h - e), Paint(Paint.FILTER_BITMAP_FLAG))
                }
            },
            W("bioage", listOf(square, wide2, wide1, big)) { c, w, h, s -> BioAgeArt.draw(c, w, h, bio, s) },
            W("bioage_young", listOf(square, wide2)) { c, w, h, s -> BioAgeArt.draw(c, w, h, bioYoung, s) },
            W("medicine_done", listOf(square, wide1)) { c, w, h, s -> DailyWidgetArt.medicine(c, w, h, DailyWidgetArt.Meds.AllDone(2, 2, Dose(med, today.plusDays(1), LocalTime.of(9, 0))), s) },
        )
        val density = context.resources.displayMetrics.density
        widgets.filter { only?.contains(it.name) != false }.forEach { wd ->
            listOf(WidgetStyle.LIGHT, WidgetStyle.CLEAR, WidgetStyle.GLASS, WidgetStyle.TEXTURE).forEach { style ->
                val walls = if (style == WidgetStyle.CLEAR) listOf("light", "mid", "dark") else if (style == WidgetStyle.LIGHT) listOf("light", "dark") else listOf("dark")
                val gap = 16f
                val sheetW = wd.sizes.sumOf { it.first.toDouble() }.toFloat() + gap * (wd.sizes.size + 1)
                val rowH = wd.sizes.maxOf { it.second } + gap
                val sheet = Bitmap.createBitmap((sheetW * density).toInt(), ((rowH * walls.size + gap) * density).toInt(), Bitmap.Config.ARGB_8888)
                val c = Canvas(sheet)
                walls.forEachIndexed { row, wall ->
                    val top = gap + row * rowH
                    wallpaper(c, RectF(0f, if (row == 0) 0f else (top - gap / 2) * density, sheet.width.toFloat(), (top + rowH - gap / 2) * density), wall)
                    var x = gap
                    wd.sizes.forEach { (w, h) ->
                        val b = wd.draw(context, w, h, style)
                        c.drawBitmap(b, null, RectF(x * density, top * density, (x + w) * density, (top + h) * density), Paint(Paint.FILTER_BITMAP_FLAG))
                        // Hairline showing the widget's bounds.
                        c.drawRect(RectF(x * density, top * density, (x + w) * density, (top + h) * density), Paint().apply { this.style = Paint.Style.STROKE; color = 0x40FF00FF; strokeWidth = 1f })
                        x += w + gap
                    }
                }
                File(out, "${wd.name}_${style.name.lowercase()}.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        // Picker previews: the default (light) look with sample data at each widget's target size.
        val previews = listOf(
            Triple("today", wide2) { c: Context, w: Float, h: Float -> WidgetArt.today(c, w, h, full, WidgetStyle.LIGHT) },
            Triple("recovery", square) { c: Context, w: Float, h: Float -> WidgetArt.recovery(c, w, h, full, WidgetStyle.LIGHT) },
            Triple("stats", wide1) { c: Context, w: Float, h: Float -> WidgetArt.stats(c, w, h, full, WidgetStyle.LIGHT, 10_000) },
            Triple("hydration", square) { c: Context, w: Float, h: Float -> MoreWidgetArt.hydration(c, w, h, 1250.0, 2300.0, 5, WidgetStyle.LIGHT) },
            Triple("macro", square) { c: Context, w: Float, h: Float -> NutritionTile.MACROS.draw(c, w, h, WidgetStyle.LIGHT, sampleMacros, null) },
            Triple("net", square) { c: Context, w: Float, h: Float -> NutritionTile.NET.draw(c, w, h, WidgetStyle.LIGHT, sampleMacros, 1725.0) },
            Triple("energy", wide2) { c: Context, w: Float, h: Float -> MoreWidgetArt.energy(c, w, h, 1480.0, 2310.0, WidgetStyle.LIGHT, sampleMacros) },
            Triple("morning", square) { c: Context, w: Float, h: Float -> MorningEnergyArt.draw(c, w, h, full, WidgetStyle.LIGHT) },
            Triple("goals", wide2) { c: Context, w: Float, h: Float -> NutritionGoalsArt.draw(c, w, h, WidgetStyle.LIGHT, today, foodWeek, targets) },
            Triple("health", wide2) { c: Context, w: Float, h: Float -> MoreWidgetArt.health(c, w, h, full.vitals, WidgetStyle.LIGHT) },
            Triple("sleep", square) { c: Context, w: Float, h: Float -> DailyWidgetArt.sleep(c, w, h, full, WidgetStyle.LIGHT) },
            Triple("stress", square) { c: Context, w: Float, h: Float -> DailyWidgetArt.stress(c, w, h, full, WidgetStyle.LIGHT) },
            Triple("activity", square) { c: Context, w: Float, h: Float -> DailyWidgetArt.activity(c, w, h, full, 10_000, WidgetStyle.LIGHT) },
            Triple("atom", wide1) { c: Context, w: Float, h: Float -> DailyWidgetArt.atom(c, w, h, plan, WidgetStyle.LIGHT) },
            Triple("quicklog", wide1) { c: Context, w: Float, h: Float -> DailyWidgetArt.quickLog(c, w, h, 1250.0, 2300.0, 150.0, java.time.Instant.now().minusSeconds(7200), WidgetStyle.LIGHT) },
            Triple("bioage", square) { c: Context, w: Float, h: Float -> BioAgeArt.draw(c, w, h, bio, WidgetStyle.LIGHT) },
            Triple("medicine", square) { c: Context, w: Float, h: Float -> DailyWidgetArt.medicine(c, w, h, nextDose, WidgetStyle.LIGHT) },
        )
        val previewDir = File(out, "previews").apply { mkdirs() }
        previews.filter { only?.contains(it.first) != false }.forEach { (name, size, draw) ->
            val b = draw(context, size.first, size.second)
            File(previewDir, "widget_preview_${name}_art.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Sample 30-day series ending at [last], gently varying around [mid]. */
    private fun wave(n: Int, mid: Double, amp: Double, last: Double): List<Double?> =
        (0 until n).map { i -> if (i == n - 1) last else if (i % 9 == 4) null else mid + amp * kotlin.math.sin(i / 2.3) * kotlin.math.cos(i / 5.1) }

    private fun inset(style: WidgetStyle) = if (style == WidgetStyle.CLEAR) 9f else 11f

    /** Draws the Glance-laid buttons over a widget bitmap, in dp. */
    private fun overlay(context: Context, b: Bitmap, wDp: Float, draw: (Canvas) -> Unit): Bitmap {
        val out = b.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        c.scale(out.width / wDp, out.width / wDp)
        draw(c)
        return out
    }

    private fun icon(context: Context, c: Canvas, res: Int, x: Float, y: Float, size: Float) {
        val d = context.getDrawable(res)!!
        val scale = 4
        val bm = Bitmap.createBitmap((size * scale).toInt(), (size * scale).toInt(), Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, bm.width, bm.height)
        d.draw(Canvas(bm))
        c.drawBitmap(bm, null, RectF(x, y, x + size, y + size), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }

    /** Stand-in wallpapers: a pale sky, a busy mid-tone, and a dark night. */
    private fun wallpaper(c: Canvas, r: RectF, kind: String) {
        val (a, b, blobs) = when (kind) {
            "light" -> Triple(0xFFEAF1FA.toInt(), 0xFFF8E9D8.toInt(), intArrayOf(0xFFFFFFFF.toInt(), 0xFFDDE8F7.toInt(), 0xFFFFF4E0.toInt()))
            "mid" -> Triple(0xFF6E8F72.toInt(), 0xFFC98B5A.toInt(), intArrayOf(0xFFE7C89A.toInt(), 0xFF3F5C48.toInt(), 0xFFA9C4D8.toInt()))
            else -> Triple(0xFF1B2735.toInt(), 0xFF07080C.toInt(), intArrayOf(0xFF2A3B55.toInt(), 0xFF101820.toInt(), 0xFF3A2A4A.toInt()))
        }
        c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.top, r.right, r.bottom, a, b, Shader.TileMode.CLAMP) })
        blobs.forEachIndexed { i, color ->
            val cx = r.left + r.width() * (0.15f + 0.35f * i)
            val cy = r.top + r.height() * (if (i % 2 == 0) 0.3f else 0.75f)
            val rad = r.height() * 0.7f
            c.drawCircle(cx, cy, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(cx, cy, rad, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP) })
        }
    }
}
