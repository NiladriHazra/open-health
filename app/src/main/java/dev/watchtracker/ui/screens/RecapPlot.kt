package dev.watchtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.trackBarDrag
import dev.watchtracker.ui.theme.Palette
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** A slot is always one calendar day or month. A dash is missing, a short bar is a recorded zero. */
@Composable
internal fun RecapPlot(
    series: RecapSeries, yearly: Boolean, color: Color, inspection: MutableState<Int?>,
) {
    val points = series.points
    val primary = Palette.textPrimary
    val axis = MaterialTheme.typography.labelMedium.copy(color = Palette.textSecondary)
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    // Input can arrive more than once per frame. Read the most recent selection immediately.
    var cursor by inspection
    val pointer = remember(points, inspection) { mutableFloatStateOf(Float.NaN) }
    val surface = Palette.surface
    val highest = remember(points) { points.maxOf { it.average ?: 0.0 }.coerceAtLeast(.001) }
    val fill = remember(color, surface) { Brush.verticalGradient(listOf(color, lerp(color, surface, .26f))) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Tile a fine ruled pattern with one shader pass per bar, even during chart scrubbing.
    val bands = remember(surface, density) {
        val clear = surface.copy(alpha = 0f)
        Brush.verticalGradient(
            0f to clear, .4f to clear, .5f to surface.copy(alpha = .24f), .6f to clear, 1f to clear,
            endY = with(density) { 4.dp.toPx() }, tileMode = TileMode.Repeated,
        )
    }
    val ticks = remember(points, yearly, measurer, axis) {
        points.map { point ->
            val label = if (yearly) point.start.month.getDisplayName(TextStyle.SHORT, Locale.US) else point.start.dayOfMonth.toString()
            measurer.measure(label, axis)
        }
    }
    val tickHeight = remember(ticks) { ticks.maxOf { it.size.height } }
    val tickWidth = remember(ticks) { ticks.maxOf { it.size.width } }
    fun select(index: Int?) {
        if (cursor == index) return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        cursor = index
    }
    fun indexAt(x: Float, width: Int) = (x / width.coerceAtLeast(1) * points.size).toInt().coerceIn(points.indices)
    Canvas(Modifier.fillMaxWidth().height(172.dp)
        .semantics {
            contentDescription = "${series.metric.label} by " + if (yearly) "month" else "day"
            val highlighted = cursor?.let { points.getOrNull(it) }
            stateDescription = if (highlighted == null) "Period average, ${series.metric.full(requireNotNull(series.current.average))}"
                else {
                    val date = if (yearly) highlighted.start.month.getDisplayName(TextStyle.FULL, Locale.US) else highlighted.start.toString()
                    "$date, " + (highlighted.average?.let(series.metric::full) ?: "No reading")
                }
            progressBarRangeInfo = ProgressBarRangeInfo(((cursor ?: -1) + 1).toFloat(), 0f..points.size.toFloat(), points.size - 1)
            setProgress { value ->
                select((value.roundToInt().coerceIn(0, points.size) - 1).takeIf { it >= 0 })
                true
            }
        }
        .onKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (it.key) {
                Key.DirectionRight -> select(((cursor ?: -1) + 1).coerceAtMost(points.lastIndex))
                Key.DirectionLeft -> select(((cursor ?: 0) - 1).takeIf { index -> index >= 0 })
                else -> return@onKeyEvent false
            }
            true
        }.focusable()
        .pointerInput(points, inspection) {
            detectTapGestures { tap -> select(indexAt(tap.x, size.width).takeUnless { it == cursor }) }
        }
        .trackBarDrag(pointer) { x, width -> select(indexAt(x, width)) }) {
        val inspected = cursor
        val bottom = size.height - tickHeight - 10.dp.toPx()
        val slot = size.width / points.size
        val width = (slot * .69f).coerceAtMost(26.dp.toPx())
        val dim = color.copy(alpha = .36f)
        val track = primary.copy(alpha = .12f)
        val labelStep = ((tickWidth + 16.dp.toPx()) / slot).let { kotlin.math.ceil(it).toInt().coerceAtLeast(1) }
        for (i in 0..3) {
            val y = bottom * i / 3
            drawLine(track, Offset(0f, y), Offset(size.width, y), .75.dp.toPx())
        }
        points.forEachIndexed { index, pt ->
            val x = (index + .5f) * slot
            val on = index == inspected
            val value = pt.average
            if (value != null) {
                val h = ((bottom - 10.dp.toPx()) * (value / highest)).toFloat().coerceAtLeast(4.dp.toPx())
                val pos = Offset(x - width / 2f, bottom - h)
                val bar = Size(width, h)
                val corners = CornerRadius(minOf(width, h) * .4f)
                when {
                    on -> drawRoundRect(primary, pos, bar, corners)
                    inspected != null -> drawRoundRect(dim, pos, bar, corners)
                    else -> drawRoundRect(fill, pos, bar, corners)
                }
                drawRoundRect(bands, pos, bar, corners)
            } else {
                val y = bottom - 2.dp.toPx()
                drawLine(if (on) primary else primary.copy(alpha = .36f),
                    Offset(x - width * .25f, y), Offset(x + width * .25f, y),
                    1.5.dp.toPx(), StrokeCap.Round)
            }
            if (on) {
                val tip = pointer.floatValue
                val r = 3.dp.toPx().coerceAtMost(size.width / 2)
                val marker = if (tip.isFinite()) tip.coerceIn(r, size.width - r) else x
                drawCircle(primary, r, Offset(marker, r))
            }
            if (index % labelStep == 0 && points.lastIndex - index >= labelStep || index == points.lastIndex) {
                val label = ticks[index]
                val left = (x - label.size.width / 2f).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f))
                drawText(label, topLeft = Offset(left, bottom + 8.dp.toPx()))
            }
        }
    }
}
