package dev.watchtracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.sin

/** Decorative wheel. Its center follows the draft value when returning from the manual editor. */
@Composable
internal fun SleepTimePreview(minutes: Int) {
    val measure = rememberTextMeasurer()
    val paper = if (Palette.isDark) Palette.surfaceHigh else Palette.surface
    val ink = Palette.textPrimary
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val unit = minOf(size.width / 144, size.height / 74)
        val style = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = (28 * unit).toSp())
        for (row in -1..1) {
            val value = minutes + row * 15
            if (value !in 360..600) continue
            val label = measure.measure("${value / 60}:${(value % 60).toString().padStart(2, '0')}", style)
            val y = center.y + row * 27 * unit
            drawText(label, color = ink.copy(alpha = if (row == 0) 1f else .28f),
                topLeft = Offset(center.x - label.size.width / 2f, y - label.size.height / 2f))
        }
        drawRect(Brush.verticalGradient(
            0f to paper, .31f to paper.copy(alpha = 0f),
            .69f to paper.copy(alpha = 0f), 1f to paper,
        ))
        for (side in listOf(-1, 1)) {
            val at = center + Offset(side * 55 * unit, 0f)
            val shadow = at + Offset(0f, 2 * unit)
            drawCircle(Brush.radialGradient(listOf(Color.Black.copy(.10f), Color.Transparent), shadow, 15 * unit),
                radius = 15 * unit, center = shadow)
            drawCircle(paper, radius = 10 * unit, center = at)
            val line = ink.copy(alpha = .26f)
            val dx = Offset(4 * unit, 0f)
            val dy = Offset(0f, 4 * unit)
            drawLine(line, at - dx, at + dx, 1.4f * unit, StrokeCap.Round)
            if (side > 0) drawLine(line, at - dy, at + dy, 1.4f * unit, StrokeCap.Round)
        }
    }
}

@Composable
internal fun SleepGoalMedallion() {
    val dark = Palette.isDark
    val ink = Palette.textPrimary
    Canvas(Modifier.fillMaxSize()) {
        val unit = minOf(size.width / 144, size.height / 74)
        // Circuit traces and the dial share the same center even on short or narrow displays.
        scale(unit, pivot = center) {
            val traces = Brush.radialGradient(
                .48f to ink.copy(alpha = if (dark) .30f else .18f),
                .72f to ink.copy(alpha = if (dark) .15f else .10f),
                1f to ink.copy(alpha = 0f), center = center, radius = 73f,
            )
            fun point(x: Float, y: Float) = center + Offset(x, y)
            fun wire(x: Float, y: Float, vararg ends: Float, filled: Boolean = false) {
                val start = point(x, y)
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    for (i in ends.indices step 2) lineTo(center.x + ends[i], center.y + ends[i + 1])
                }
                drawPath(path, traces, style = Stroke(.9f))
                drawCircle(traces, radius = 1.55f, center = start,
                    style = if (filled) androidx.compose.ui.graphics.drawscope.Fill else Stroke(.9f))
            }
            wire(-44f, -15f, -56f, -15f, -60f, -19f, -60f, -35f)
            wire(-44f, -10f, -57f, -10f, -64f, -17f, -64f, -33f, filled = true)
            wire(-43f, 24f, -32f, 36f, filled = true)
            wire(-44f, 30f, -38f, 36f)
            wire(-20f, 36f, -40f, 16f, -40f, 3f, -44f, -1f, -72f, -1f)
            for (x in -65..-46 step 6) wire(x.toFloat(), 5f, x.toFloat(), 23f)
            wire(43f, -12f, 43f, 8f, 55f, 8f, 68f, 21f, filled = true)
            wire(47f, -17f, 47f, 3f, 58f, 3f, 67f, 12f)
            wire(52f, -19f, 52f, -3f, 60f, -3f, 67f, 4f)
            repeat(3) { row ->
                val y = 13f + row * 5f
                wire(43f, y, 55f - row * 2f, y, 65f - row * 2f, y + 10f)
            }
            sleepDial(dark)
        }
    }
}

private fun DrawScope.sleepDial(dark: Boolean) {
    val face = if (dark) Color(0xFF414246) else Color.White
    val edge = if (dark) Color(0xFF1E1F21) else Color(0xFFE2E2E4)
    val ring = if (dark) Color(0xFF37373B) else Color(0xFFF9F9FA)
    val bevel = Brush.radialGradient(
        .69f to edge, .77f to edge, .86f to ring, .96f to edge, 1f to ring,
        center = center, radius = 35f,
    )
    drawCircle(bevel, 35f)
    drawCircle(Brush.verticalGradient(listOf(face, ring), center.y - 26, center.y + 26), 26f)
    drawCircle(Color.White.copy(if (dark) .14f else .9f), 25.5f, style = Stroke(.8f))
    fun star(x: Float, y: Float, radius: Float) {
        val cx = center.x + x
        val cy = center.y + y
        val path = Path().apply {
            moveTo(cx, cy - radius)
            quadraticTo(cx, cy, cx + radius, cy)
            quadraticTo(cx, cy, cx, cy + radius)
            quadraticTo(cx, cy, cx - radius, cy)
            quadraticTo(cx, cy, cx, cy - radius)
            close()
        }
        drawPath(path, Color(0xFF59CECA))
    }
    star(-1.5f, -14f, 5.2f)
    star(3.8f, -17.7f, 2.6f)
    star(3.8f, -10.5f, 2.5f)
    val sun = center + Offset(0f, 13.5f)
    val gold = Color(0xFFFFCC19)
    drawCircle(gold, 2.5f, sun)
    repeat(8) { i ->
        val angle = i * Math.PI / 4
        val ray = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        drawLine(gold, sun + ray * 4.1f, sun + ray * 5.5f, 1.3f, StrokeCap.Round)
    }
}
