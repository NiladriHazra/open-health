package dev.watchtracker.ui.cycle

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.ui.theme.Palette

/** The same marks identify a choice, saved entry and summary. Labels carry the accessible names. */
internal val cycleFlowInk get() = if (Palette.isDark) Color(0xFFFF8DB8) else Color(0xFFBD386E)
internal val cycleSymptomInk get() = if (Palette.isDark) Color(0xFFA7BEFF) else Color(0xFF4860B2)

@Composable
internal fun FlowGlyph(level: Flow, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension * .435f
        when (level) {
            Flow.NONE -> {
                drawCircle(ink, r, style = Stroke(r * .13f))
                val d = Offset(r * .7f, r * .7f)
                drawLine(ink, center - d, center + d, r * .14f)
            }
            Flow.SPOTTING -> spotting(ink, r)
            else -> {
                repeat(16) { i ->
                    rotate(i * 22.5f) { drawCircle(ink, r * .089f, center - Offset(0f, r * .93f)) }
                }
                val radius = r * when (level) {
                    Flow.LIGHT -> .31f
                    Flow.MEDIUM -> .54f
                    else -> .76f
                }
                drawCircle(Brush.radialGradient(listOf(ink, ink.copy(.66f)), center, radius), radius)
            }
        }
    }
}

private fun DrawScope.spotting(ink: Color, radius: Float) {
    drawCircle(ink, radius, style = Stroke(radius * .15f))
    val inset = radius * .74f
    drawArc(ink, 315f, 180f, useCenter = false, topLeft = center - Offset(inset, inset), size = Size(inset * 2, inset * 2))
}

@Composable
internal fun SymptomGlyph(symptom: Symptom, ink: Color, modifier: Modifier) {
    val symbol = when (symptom) {
        Symptom.CHILLS -> Icons.Filled.AcUnit
        Symptom.HOT_FLASHES -> Icons.Filled.LocalFireDepartment
        Symptom.APPETITE -> Icons.Filled.Restaurant
        Symptom.HEADACHE -> Icons.Filled.Psychology
        Symptom.TENDER_BREASTS -> Icons.Filled.FavoriteBorder
        Symptom.BACKACHE -> Icons.Filled.AccessibilityNew
        Symptom.ACNE -> Icons.Filled.Grain
        Symptom.FATIGUE -> Icons.Filled.BatteryAlert
        Symptom.CRAVINGS -> Icons.Filled.Icecream
        Symptom.POOR_SLEEP -> Icons.Filled.Bedtime
        else -> null
    }
    if (symbol != null) {
        Icon(symbol, null, modifier, tint = ink)
        return
    }
    Canvas(modifier) {
        val r = size.minDimension * .44f
        val line = r * .15f
        fun at(x: Float, y: Float) = center + Offset(x * r, y * r)
        fun segment(x: Float, y: Float, x2: Float, y2: Float) =
            drawLine(ink, at(x, y), at(x2, y2), line, StrokeCap.Round)
        when (symptom) {
            Symptom.SPOTTING -> spotting(ink, r)
            Symptom.CRAMPS -> {
                drawCircle(ink, r * .41f)
                repeat(12) { i -> rotate(i * 30f) { segment(0f, -.63f, 0f, if (i % 2 == 0) -1f else -.83f) } }
            }
            Symptom.BLOATING -> {
                drawCircle(ink, r * .98f, style = Stroke(line * .85f))
                repeat(2) { i ->
                    rotate(i * 180f) {
                        segment(0f, 0f, .6f, 0f)
                        segment(.36f, -.24f, .6f, 0f)
                        segment(.36f, .24f, .6f, 0f)
                    }
                }
            }
            Symptom.NAUSEA -> {
                val spiral = Path()
                repeat(65) { i ->
                    val angle = i * Math.PI / 16
                    val radius = r * (1f - i / 72f)
                    val point = center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * radius
                    if (i == 0) spiral.moveTo(point.x, point.y) else spiral.lineTo(point.x, point.y)
                }
                drawPath(spiral, ink, style = Stroke(line * 1.26f, cap = StrokeCap.Round))
            }
            Symptom.CONSTIPATION -> {
                // The slow and fast digestive symptoms have distinct tortoise and hare silhouettes.
                drawArc(ink, 180f, 180f, false, at(-.92f, -.55f), Size(1.42f * r, 1.42f * r))
                drawCircle(ink, .25f * r, at(.8f, -.05f))
                drawCircle(Palette.surface, .045f * r, at(.86f, -.12f))
                segment(-.78f, .35f, .44f, .35f)
                segment(-.55f, .35f, -.67f, .56f)
                segment(.2f, .35f, .33f, .56f)
            }
            Symptom.DIARRHEA -> {
                drawOval(ink, at(-.78f, -.23f), Size(1.36f * r, .74f * r))
                drawCircle(ink, .32f * r, at(.55f, -.16f))
                drawCircle(Palette.surface, .05f * r, at(.63f, -.2f))
                drawCircle(ink, .15f * r, at(-.87f, -.12f))
                segment(.46f, -.32f, -.18f, -.75f)
                segment(.34f, -.26f, -.54f, -.48f)
                segment(-.29f, .35f, -.92f, .62f)
                segment(.18f, .36f, .85f, .62f)
            }
            else -> Unit
        }
    }
}

@Composable
internal fun PillGlyph(modifier: Modifier) {
    val ink = cycleSymptomInk
    Canvas(modifier) {
        val r = size.minDimension * .43f
        rotate(-42f) {
            val start = center - Offset(r, r * .5f)
            val corners = CornerRadius(r * .5f)
            drawRoundRect(ink, start, Size(r * 2, r), corners, style = Stroke(r * .15f))
            drawArc(ink, 90f, 180f, false, start, Size(r, r))
            drawRect(ink, start + Offset(.5f * r, 0f), Size(.5f * r, r))
        }
    }
}
