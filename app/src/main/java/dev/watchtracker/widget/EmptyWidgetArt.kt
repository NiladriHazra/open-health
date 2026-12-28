package dev.watchtracker.widget

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import dev.watchtracker.R
import kotlin.math.roundToInt

/** These are prompts for the widget's existing single tap destination, never independent buttons. */
internal enum class EmptyWidget(
    val title: String, val prompt: String, val caption: String, val shortTitle: String = title,
) {
    MORNING("Energy Bank", "View energy", "No score yet"),
    GOALS("Nutrition goals", "Log a meal", "No meals today"),
    FOOD("Today’s food", "Log a meal", "No meals today", "Food"),
    MACROS("Macro balance", "Log a meal", "No meals today", "Macros"),
    NET("Net energy", "Log a meal", "No meals today"),
    NO_BURN("Net energy", "View food", "No burn data"),
    INVALID("Today’s food", "Review food", "No reading", "Food"),
}

private fun Ink.promptText(prompt: String, x: Float, y: Float, room: Float, size: Float, center: Boolean) {
    val chevron = room >= 99f
    val space = room - if (chevron) 16f else 0f
    val font = minOf(size, size * space / measure(prompt, size, heading))
    val total = measure(prompt, font, heading) + if (chevron) 16f else 0f
    val left = if (center) x - total / 2 else x
    val advance = text(prompt, left, y, font, primary, heading)
    if (chevron) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = primary
            if (clear) setShadowLayer(3f, 0f, .5f, 0x99000000.toInt())
        }
        val tip = left + advance + 12f
        val middle = y - font * .34f
        c.drawPath(Path().apply {
            moveTo(tip - 4f, middle - 4f)
            lineTo(tip, middle)
            lineTo(tip - 4f, middle + 4f)
        }, ink)
    }
}

private fun Ink.illustration(kind: EmptyWidget, centerX: Float, centerY: Float, width: Float) {
    if (width < 28f) return
    val resource = if (kind == EmptyWidget.MORNING) R.drawable.widget_empty_morning else R.drawable.widget_empty_meal
    val icon = context.getDrawable(resource) ?: return
    val half = width / 2
    val rise = half * 5 / 6
    icon.setBounds((centerX - half).roundToInt(), (centerY - rise).roundToInt(),
        (centerX + half).roundToInt(), (centerY + rise).roundToInt())
    icon.draw(c)
}

/** Fit the same vector to a tall 2×2 tile, a wide launcher row, or the space above meal actions. */
internal fun Ink.emptyWidget(kind: EmptyWidget, bottom: Float = h): Bitmap {
    val room = (w - 2 * pad).coerceAtLeast(1f)
    val inset = minOf(pad, bottom * .12f)
    val height = bottom - 2 * inset
    val wide = (room >= 190f && room >= height * 1.25f) || (room >= 140f && height < 74f)
    val title = if (room < 118f) kind.shortTitle else kind.title
    if (wide) {
        val width = minOf(room * .44f, height * 1.2f, 166f)
        val textRoom = room - width - 10f
        val mid = bottom / 2
        val showCaption = height >= 74f
        val titleSize = if (textRoom < 116f || height < 60f) 12f else 14f
        val actionSize = if (!showCaption) 17f else if (textRoom < 149f || height < 96f) 19f else 24f
        val gap = (height * .19f).coerceIn(18f, 25f)
        text(if (textRoom < 92f) kind.shortTitle else title, pad, mid - if (showCaption) gap else 7f,
            titleSize, secondary, body, maxWidth = textRoom)
        promptText(kind.prompt, pad, mid + if (showCaption) 7f else 14f, textRoom, actionSize, false)
        if (showCaption) text(kind.caption, pad, mid + gap + 8f, 12f, secondary, body, maxWidth = textRoom)
        illustration(kind, w - pad - width / 2, mid, width)
    } else {
        val center = w / 2
        val titleSize = if (room < 112f || height < 90f) 12f else 14f
        val showCaption = height >= 118f || (height >= 90f && kind == EmptyWidget.NO_BURN)
        val action = if (height < 60f) 14f else if (room < 115f) 16f else 19f
        val foot = bottom - inset - 2f
        val artTop = inset + titleSize + 5f
        val artEnd = foot - action - if (showCaption) 22f else 3f
        val small = height < 70f
        text(title, center, if (small) bottom / 2 - 3f else inset + titleSize, titleSize,
            primary, heading, Ink.Align.CENTER, room)
        if (!small) illustration(kind, center, (artTop + artEnd) / 2, minOf(room, (artEnd - artTop) * 1.2f, 172f))
        if (showCaption) text(kind.caption, center, foot - action - 3f, 12f, secondary, body, Ink.Align.CENTER, room)
        promptText(kind.prompt, center, if (small) bottom / 2 + 15f else foot, room, action, true)
    }
    return bitmap
}

/** Today is blank, but a previous day still has a real value in the weekly chart above. */
internal fun Ink.foodPromptBelowHistory(top: Float) {
    val room = w - 2 * pad
    val height = h - pad - top
    if (height < 20f) return
    val width = minOf(96f, (height - 4f) * 1.2f, room * .38f)
    val mid = top + height / 2
    promptText("Log a meal", pad, mid + 6f, room - width - 10f, 18f, false)
    illustration(EmptyWidget.GOALS, w - pad - width / 2, mid, width)
}
