package dev.watchtracker.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Scoring
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.oneDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal data class ShareField(
    val label: String, val value: String, val color: Int, val progress: Float? = null,
)

internal data class ShareChoices(
    val dark: Boolean, val vertical: Boolean = false, val date: Boolean = true,
    val hidden: Set<String> = emptySet(),
) : java.io.Serializable {
    fun snapshot(section: String, day: LocalDate, fields: List<ShareField>) = ShareSummary(
        section, day.takeIf { date }?.format(DateTimeFormatter.ofPattern("d MMMM yyyy")),
        vertical, dark, fields.filterNot { it.label in hidden },
    )
}

/** Only aggregate values cross into the renderer. No meal names, account, location or file metadata. */
internal fun shareSections(day: DayMetrics, entries: List<FoodEntry>, zone: ZoneId): Map<String, List<ShareField>> {
    val meals = entries.filter { it.time.atZone(zone).toLocalDate() == day.date }
    val food = FoodTotals.of(meals)
    val blue = 0xff4795ed.toInt()
    val green = 0xff35c593.toInt()
    val violet = 0xffa48bee.toInt()
    val amber = 0xfff4ab48.toInt()
    val pink = 0xffeb6e92.toInt()
    return linkedMapOf(
        "Overview" to listOfNotNull(
            day.strain?.let { ShareField("Strain", "${(it / Scoring.MAX_STRAIN * 100).roundToInt()}%", 0xfff7931e.toInt(), (it / Scoring.MAX_STRAIN).toFloat()) },
            day.recovery?.let { ShareField("Recovery", "$it%", green, it / 100f) },
            day.sleep?.let { ShareField("Sleep", "${it.performance}%", violet, it.performance / 100f) }),
        "Nutrition" to if (meals.isEmpty()) emptyList() else listOf(
            ShareField("Calories", food.kcal.roundToInt().toString(), violet),
            ShareField("Fat", "${food.fat.roundToInt()} g", blue),
            ShareField("Carbs", "${food.carbs.roundToInt()} g", amber),
            ShareField("Protein", "${food.protein.roundToInt()} g", pink)),
        "Activity" to listOfNotNull(day.steps?.let { ShareField("Steps", it.toString(), blue) },
            day.activeKcal?.let { ShareField("Active kcal", it.roundToInt().toString(), amber) },
            day.workouts.takeIf { it.isNotEmpty() }?.let { ShareField("Workouts", it.size.toString(), green) }),
        "Vitals" to listOfNotNull(day.hrv?.let { ShareField("HRV", "${it.roundToInt()} ms", green) },
            day.restingHr?.let { ShareField("Resting HR", "$it bpm", pink) },
            day.stress?.let { ShareField("Stress", it.average.oneDecimal(), amber, (it.average / 3).toFloat()) }),
        "Sleep" to day.sleep?.let { listOf(
            ShareField("Asleep", it.asleep.formatHm(), violet), ShareField("In bed", it.inBed.formatHm(), blue),
            ShareField("Sleep score", "${it.performance}%", violet, it.performance / 100f)) }.orEmpty()
    ).filterValues { it.isNotEmpty() }
}

internal data class ShareSummary(
    val section: String, val date: String?, val vertical: Boolean, val dark: Boolean, val fields: List<ShareField>,
) {
    /** Draws the card: raised rings or plain readings over a grey footer strip. [face] is the app's heading font. */
    fun render(face: Typeface? = null): Bitmap {
        val rows = (fields.size + 1) / 2
        val rings = fields.all { it.progress != null }
        val stacked = vertical
        val width = if (stacked) 820 else 1280
        val foot = 116f
        val top = if (stacked) 236f else if (rings) 60f else 170f
        val rowHigh = if (fields.size <= 2) 372f else 300f
        val body = when {
            stacked && rings -> fields.size * rowHigh
            stacked -> rows * 200f
            rings -> 400f
            else -> 230f
        }
        val height = (top + body + foot).toInt()
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val ink = if (dark) 0xfff5f6fa.toInt() else 0xff1b1c21.toInt()
        val quiet = if (dark) 0xffa3a6b1.toInt() else 0xff74777f.toInt()
        val fill = if (dark) 0xff1a1b1e.toInt() else 0xffffffff.toInt()
        val strip = if (dark) 0xff26272b.toInt() else 0xfff1f1f4.toInt()
        val groove = if (dark) 0xff2b2c31.toInt() else 0xffe9eaee.toInt()
        val font = face ?: Typeface.DEFAULT_BOLD
        fun text(value: String, x: Float, y: Float, size: Float, max: Float, color: Int = ink, align: Paint.Align = Paint.Align.CENTER) {
            p.reset(); p.isAntiAlias = true
            p.typeface = font; p.textSize = size; p.color = color; p.textAlign = align; p.letterSpacing = -.02f
            val measured = p.measureText(value)
            if (measured > max) p.textSize = size * max / measured
            canvas.drawText(value, x, y, p)
        }
        val outline = android.graphics.Path().apply {
            addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 64f, 64f, android.graphics.Path.Direction.CW)
        }
        p.color = fill
        canvas.drawPath(outline, p)
        canvas.save()
        canvas.clipPath(outline)
        p.color = strip
        canvas.drawRect(0f, height - foot, width.toFloat(), height.toFloat(), p)
        canvas.restore()

        fun ring(field: ShareField, x: Float, y: Float, radius: Float) {
            val wide = radius * .2f
            p.reset(); p.isAntiAlias = true
            // A raised disc, a groove cut into it, the reading's arc, then the raised centre.
            p.color = fill
            p.setShadowLayer(radius * .22f, 0f, radius * .1f, if (dark) 0x66000000 else 0x24202544)
            canvas.drawCircle(x, y, radius + wide, p)
            p.clearShadowLayer()
            p.style = Paint.Style.STROKE
            p.strokeWidth = wide
            p.color = groove
            canvas.drawCircle(x, y, radius, p)
            val sweep = (field.progress ?: 0f).coerceIn(0f, 1f) * 360f
            if (sweep > 0f) {
                val pale = androidx.core.graphics.ColorUtils.blendARGB(field.color, 0xffffffff.toInt(), if (dark) .12f else .34f)
                p.shader = android.graphics.SweepGradient(x, y, intArrayOf(pale, field.color, pale), floatArrayOf(0f, (sweep / 360f).coerceIn(.01f, .98f), 1f))
                p.strokeCap = if (sweep >= 359f) Paint.Cap.BUTT else Paint.Cap.ROUND
                p.strokeWidth = wide * .78f
                canvas.save()
                canvas.rotate(-90f, x, y)
                canvas.drawArc(x - radius, y - radius, x + radius, y + radius, 0f, sweep, false, p)
                canvas.restore()
            }
            p.reset(); p.isAntiAlias = true
            p.color = fill
            p.setShadowLayer(radius * .1f, 0f, radius * .04f, if (dark) 0x55000000 else 0x1f202544)
            canvas.drawCircle(x, y, radius - wide * .62f, p)
            p.clearShadowLayer()
        }

        if (stacked) {
            text(section, width / 2f, 118f, 62f, width - 120f)
            date?.let { text(it, width / 2f, 178f, 38f, width - 120f, quiet) }
        } else if (!rings) text(section, 56f, 106f, 50f, width - 112f, align = Paint.Align.LEFT)

        fields.forEachIndexed { i, field ->
            if (rings) {
                val cell = width / fields.size.toFloat()
                val x = if (stacked) 220f else cell * (i + .5f)
                val y = top + if (stacked) rowHigh * (i + .5f) - 14f else 162f
                val radius = if (!stacked) 112f else if (fields.size <= 2) 122f else 96f
                ring(field, x, y, radius)
                text(field.value, x, y + 18f, radius * .48f, radius * 1.36f)
                if (stacked) text(field.label, 420f, y + 18f, 54f, width - 470f, align = Paint.Align.LEFT)
                else text(field.label, x, top + 366f, 42f, cell - 30f, quiet)
            } else {
                val columns = if (stacked) 2 else fields.size
                val cell = (width - 112f) / columns
                val x = 56f + cell * (i % columns)
                val y = top + if (stacked) 200f * (i / 2) else 0f
                p.reset(); p.isAntiAlias = true
                p.color = field.color
                canvas.drawCircle(x + 11f, y + 38f, 11f, p)
                text(field.label, x + 36f, y + 51f, 38f, cell - 56f, quiet, Paint.Align.LEFT)
                text(field.value, x, y + 126f, 64f, cell - 24f, align = Paint.Align.LEFT)
            }
        }

        val line = height - foot / 2 + 12f
        if (!stacked) date?.let { text(it, 56f, line, 35f, width - 430f, quiet, Paint.Align.LEFT) }
        if (stacked) text("Open Health", width / 2f, line, 37f, width - 112f, quiet)
        else text("Open Health", width - 56f, line, 37f, 300f, ink, Paint.Align.RIGHT)
        return result
    }
}
