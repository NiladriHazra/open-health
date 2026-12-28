package dev.watchtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.journal.EnergyCheckIn
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Explicit check-ins only. No extrapolation before the first check-in, into long gaps or
 * after the last one. The time scale aligns with the pulse and event lanes below. */
@Composable
internal fun EnergyRatingPlot(
    checks: List<EnergyCheckIn>, axis: EnergyAxis, clock: EnergyClock, gutter: Dp, edit: (EnergyCheckIn?) -> Unit,
    pulseTime: () -> Instant?, onInspect: (Instant) -> Unit,
) {
    val positions = remember(axis, checks) { checks.map { axis.position(it.at) } }
    var selected by remember(checks) { mutableIntStateOf(checks.lastIndex) }
    val current = checks[selected]
    val haptics = LocalHapticFeedback.current
    val inspect by rememberUpdatedState(onInspect)
    fun select(fraction: Float) {
        val index = positions.indices.minBy { abs(positions[it] - fraction) }
        inspect(checks[index].at)
        if (selected != index) {
            selected = index
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    val label = "${clock.reading(current.at)} · ${energyLevels[current.level - 1]} · ${current.level}/5"
    val ink = Palette.textPrimary
    val base = Palette.background
    val grid = Palette.textSecondary.copy(.18f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
            color = energyLevelColor(current.level))
        IconButton({ edit(current) }) {
            Icon(Icons.Outlined.Edit, "Edit selected check-in", Modifier.size(19.dp), tint = ink)
        }
    }
    Box(Modifier.fillMaxWidth().height(120.dp)) {
        Canvas(Modifier.matchParentSize().padding(end = gutter).grain(.07f)
            .pointerInput(positions, checks) { detectTapGestures { select(it.x / size.width) } }
            .pointerInput(positions, checks) {
                detectHorizontalDragGestures(onDragStart = { select(it.x / size.width) }) { move, _ ->
                    select(move.position.x / size.width)
                }
            }
            .semantics {
                contentDescription = "Self-reported energy. $label"
                customActions = buildList {
                    if (selected > 0) add(CustomAccessibilityAction("Previous check-in") {
                        selected--
                        inspect(checks[selected].at)
                        true
                    })
                    if (selected < checks.lastIndex) add(CustomAccessibilityAction("Next check-in") {
                        selected++
                        inspect(checks[selected].at)
                        true
                    })
                }
            }) {
            fun y(level: Int) = size.height * (.9f - (level - 1) * .2f)
            fun point(i: Int) = Offset(positions[i] * size.width, y(checks[i].level))
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            for (tick in axis.ticks) {
                val x = axis.position(tick) * size.width
                drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            for (i in 1..5) drawLine(grid, Offset(0f, y(i)), Offset(size.width, y(i)), 1.dp.toPx(), pathEffect = dash)
            checks.forEachIndexed { i, rating ->
                val dot = point(i)
                val tint = energyLevelColor(rating.level)
                if (i > 0 && Duration.between(checks[i - 1].at, rating.at) <= Duration.ofHours(6)) {
                    val previous = point(i - 1)
                    val gradient = Brush.linearGradient(listOf(energyLevelColor(checks[i - 1].level), tint), previous, dot)
                    drawLine(gradient, previous, dot, 1.8.dp.toPx(), StrokeCap.Round, pathEffect = dash)
                }
                val band = if (i == selected) 14.dp.toPx() else 7.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(tint.copy(.26f), Color.Transparent), dot.y, size.height),
                    Offset(dot.x - band / 2f, dot.y), Size(band, size.height - dot.y))
                drawCircle(base, 5.5.dp.toPx(), dot)
                drawCircle(tint, 3.5.dp.toPx(), dot)
            }
            val active = point(selected)
            drawCircle(energyLevelColor(current.level).copy(.24f), 11.dp.toPx(), active)
            drawCircle(base, 7.dp.toPx(), active)
            drawCircle(energyLevelColor(current.level), 5.dp.toPx(), active)
        }
        // Move the time guide separately from the rating artwork when scrubbing a dense pulse trace.
        Canvas(Modifier.matchParentSize().padding(end = gutter)) {
            val instant = pulseTime() ?: return@Canvas
            val x = axis.position(instant) * size.width
            drawLine(ink.copy(.52f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
        if (gutter > 0.dp) Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp),
            horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween) {
            for (level in listOf(5, 3, 1)) Text(level.toString(), color = Palette.textSecondary, style = MaterialTheme.typography.labelSmall)
        }
    }
    Spacer(Modifier.height(12.dp))
}
