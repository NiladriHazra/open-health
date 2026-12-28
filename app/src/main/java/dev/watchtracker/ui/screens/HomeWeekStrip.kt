package dev.watchtracker.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sunday is 0, Saturday 6. */
private fun LocalDate.column(): Int = dayOfWeek.value % 7

/**
 * Home's week, Sunday to Saturday. Each date sits inside a thin ring filled to that day's
 * recovery in its colour. A soft white disc sits under the day being shown and glides with the
 * page as you swipe between days ([drift] is how far the page has been dragged, in days). Tap a
 * day to go to it, swipe the strip itself to move a week.
 */
@Composable
internal fun HomeWeekStrip(
    shown: LocalDate,
    today: LocalDate,
    drift: () -> Float,
    recovery: (LocalDate) -> Pair<Float, Color>?,
    hasData: (LocalDate) -> Boolean,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val weekStart = shown.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    AnimatedContent(
        targetState = weekStart,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(shown, today) {
                var dx = 0f
                detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
                    // Finger right goes back a week, like the pages below; never past today.
                    val target = when {
                        dx > 60f -> shown.minusWeeks(1)
                        dx < -60f -> minOf(shown.plusWeeks(1), today).takeIf { it != shown }
                        else -> null
                    }
                    if (target != null) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(target)
                    }
                }) { change, d -> dx += d; change.consume() }
            },
        transitionSpec = {
            val newer = targetState > initialState
            (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { w -> if (newer) w / 3 else -w / 3 } + fadeIn(tween(220)))
                .togetherWith(slideOutHorizontally(tween(200)) { w -> if (newer) -w / 3 else w / 3 } + fadeOut(tween(140)))
        },
        label = "week",
    ) { start ->
        val inThisWeek = shown.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)) == start
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = maxWidth / 7
            val cellPx = with(LocalDensity.current) { cell.toPx() }
            // Where the selection is, in columns; follows the drag between whole days.
            val position: () -> Float = {
                if (inThisWeek) (shown.column() + drift()).coerceIn(0f, 6f) else -1f
            }
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    for (i in 0 until 7) {
                        val date = start.plusDays(i.toLong())
                        val cover: () -> Float = {
                            val p = position()
                            if (p < 0f) 0f else (1f - abs(p - i)).coerceIn(0f, 1f)
                        }
                        DayLabel(
                            text = if (date == today) "Today" else date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US),
                            future = date.isAfter(today),
                            cover = cover,
                            modifier = Modifier.width(cell),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(DAY_SIZE + 8.dp), contentAlignment = Alignment.CenterStart) {
                    // A soft white disc under the day being shown, gliding with the swipe.
                    if (inThisWeek) {
                        Box(
                            Modifier
                                .offset { IntOffset((position() * cellPx + (cellPx - DAY_SIZE.toPx() - 8.dp.toPx()) / 2).roundToInt(), 0) }
                                .size(DAY_SIZE + 8.dp)
                                .shadow(10.dp, CircleShape, ambientColor = Palette.ink.copy(alpha = 0.14f), spotColor = Palette.ink.copy(alpha = 0.14f))
                                .clip(CircleShape)
                                .background(Palette.surface),
                        )
                    }
                    Row(Modifier.fillMaxWidth()) {
                        for (i in 0 until 7) {
                            val date = start.plusDays(i.toLong())
                            val future = date.isAfter(today)
                            val cover: () -> Float = {
                                val p = position()
                                if (p < 0f) 0f else (1f - abs(p - i)).coerceIn(0f, 1f)
                            }
                            DayDisc(
                                date = date,
                                isToday = date == today,
                                future = future,
                                cover = cover,
                                ring = if (future) null else recovery(date),
                                hasData = !future && hasData(date),
                                modifier = Modifier.width(cell),
                            ) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSelect(date)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val DAY_SIZE = 36.dp

@Composable
private fun DayLabel(
    text: String,
    future: Boolean,
    cover: () -> Float,
    modifier: Modifier,
) {
    val bold by remember(cover) { derivedStateOf { cover() > 0.5f } }
    Text(
        text,
        modifier.graphicsLayer { alpha = if (future) 0.3f else 0.55f + 0.45f * cover() },
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium),
        color = Palette.textPrimary,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 1,
    )
}

/**
 * One day: its date inside a thin ring that fills to the day's recovery in its colour. A day
 * with data but no recovery has only the faint track; one without data, just the date.
 */
@Composable
private fun DayDisc(
    date: LocalDate,
    isToday: Boolean,
    future: Boolean,
    cover: () -> Float,
    ring: Pair<Float, Color>?,
    hasData: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val sweep = animateFloatAsState(ring?.first ?: 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "ring")
    val track = Palette.ink.copy(alpha = 0.1f)
    val covered by remember(cover) { derivedStateOf { cover() >= 0.5f } }
    val bold by remember(cover) { derivedStateOf { cover() > 0.5f } }
    val ink = if (!future && isToday && !covered) Palette.accent else Palette.textPrimary
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(DAY_SIZE)
                .clip(CircleShape)
                .clickable(enabled = !future, role = Role.Button, onClickLabel = "Show ${date.dayOfMonth}", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.matchParentSize()) {
                if (ring == null && !hasData) return@Canvas
                val w = 2.6.dp.toPx()
                val topLeft = Offset(w / 2, w / 2)
                val arc = Size(size.width - w, size.height - w)
                drawArc(track, 0f, 360f, false, topLeft, arc, style = Stroke(w))
                val shownSweep = sweep.value
                if (ring != null && shownSweep > 0f) drawArc(ring.second, -90f, 360f * shownSweep, false, topLeft, arc, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text(
                "${date.dayOfMonth}",
                Modifier.graphicsLayer {
                    alpha = when {
                        future -> 0.3f
                        isToday && !covered -> 1f
                        else -> 0.78f + 0.22f * cover()
                    }
                },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isToday || bold) FontWeight.SemiBold else FontWeight.Medium),
                color = ink,
                maxLines = 1,
            )
        }
    }
}
