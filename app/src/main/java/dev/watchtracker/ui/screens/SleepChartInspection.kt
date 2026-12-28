package dev.watchtracker.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import dev.watchtracker.domain.StageSpan
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToLong

internal fun sleepPlotFraction(x: Float, width: Float, left: Float, right: Float): Float =
    ((x - left) / (width - left - right).coerceAtLeast(1f)).coerceIn(0f, 1f)

/** Match the chart's half-open intervals, including the final pixel only if the last stage reaches wake time. */
internal fun nightStageAt(stages: List<StageSpan>, start: Instant, end: Instant, fraction: Float): Int? {
    if (stages.isEmpty() || end <= start || !fraction.isFinite()) return null
    val from = start.toEpochMilli()
    val span = end.toEpochMilli() - from
    if (span <= 0) return null
    val elapsed = (fraction.coerceIn(0f, 1f).toDouble() * span).roundToLong().coerceAtMost(span - 1)
    val at = Instant.ofEpochMilli(from + elapsed)
    val index = stages.binarySearchBy(at) { it.start }
    val candidate = if (index >= 0) index else -index - 2
    return candidate.takeIf { it >= 0 && at < stages[it].end }
}

/** A tap pins a sample. Horizontal scrubbing keeps the final reading, vertical scrolling restores the old one. */
@Composable
internal fun Modifier.sleepInspector(
    series: List<*>, description: String, readout: String, selected: Int?,
    left: Dp, right: Dp, locate: (Float) -> Int?, select: (Int?) -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(selected)
    val resolve by rememberUpdatedState(locate)
    val update by rememberUpdatedState(select)
    return semantics {
        contentDescription = description
        stateDescription = readout
        customActions = buildList {
            if (selected == null || selected > 0) add(CustomAccessibilityAction("Previous reading") {
                update(selected?.minus(1) ?: series.lastIndex)
                true
            })
            if (selected == null || selected < series.lastIndex) add(CustomAccessibilityAction("Next reading") {
                update(selected?.plus(1) ?: 0)
                true
            })
            if (selected != null) add(CustomAccessibilityAction("Clear selection") {
                update(null)
                true
            })
        }
    }.pointerInput(series, left, right) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val previous = current
            val slop = viewConfiguration.touchSlop
            val leftPx = left.toPx()
            val rightPx = right.toPx()
            fun index(x: Float) = resolve(sleepPlotFraction(x, size.width.toFloat(), leftPx, rightPx))
            var active = index(down.position.x)
            update(active)
            var scrubbing = false
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed) {
                    update(previous)
                    break
                }
                val dx = abs(change.position.x - down.position.x)
                val dy = abs(change.position.y - down.position.y)
                if (!scrubbing && maxOf(dx, dy) >= slop) {
                    if (dy > dx) {
                        update(previous)
                        break
                    }
                    scrubbing = true
                }
                if (!change.pressed) {
                    if (!scrubbing && previous == active) update(null)
                    break
                }
                if (scrubbing) {
                    change.consume()
                    val next = index(change.position.x)
                    if (active != next) {
                        active = next
                        update(active)
                        if (next != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
        }
    }
}
