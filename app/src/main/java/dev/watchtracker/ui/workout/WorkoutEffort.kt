package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val effortWords = listOf("Very easy", "Easy", "Light", "Moderate", "Tiring",
    "Somewhat hard", "Hard", "Very hard", "Extremely hard", "Maximum effort")

internal fun effortColor(value: Int) = when (value) {
    in 1..3 -> Color(0xFF72A1FB)
    in 4..5 -> Color(0xFFF4B54B)
    in 6..7 -> Color(0xFFF49050)
    else -> Color(0xFFF46253)
}

/** The dial runs clockwise from the lower left, leaving a gap for the two endpoint labels. */
internal fun effortFromPoint(x: Float, y: Float): Int {
    val angle = (Math.toDegrees(atan2(y, x).toDouble()) - 140 + 360) % 360
    val bounded = if (angle > 310) 0.0 else angle.coerceAtMost(260.0)
    return 1 + (bounded * 9 / 260).roundToInt()
}

@Composable
internal fun EffortDial(rating: Int?, enabled: Boolean, select: (Int) -> Unit) {
    val tint by animateColorAsState(rating?.let(::effortColor) ?: Palette.textMuted, label = "Effort tint")
    val progress by animateFloatAsState(if (rating == null) 0f else (rating - 1) / 9f, label = "Perceived effort")
    val current by rememberUpdatedState(rating)
    val onSelect by rememberUpdatedState(select)
    val haptics = LocalHapticFeedback.current
    val track = Palette.track
    val dot = Palette.surface
    fun choose(score: Int) {
        if (enabled && score != current) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelect(score)
        }
    }
    Box(Modifier.widthIn(max = 282.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()
            .semantics {
                contentDescription = "Perceived effort"
                stateDescription = rating?.let { "$it out of 10, " + effortWords[it - 1] } ?: "Unrated"
                progressBarRangeInfo = ProgressBarRangeInfo((rating ?: 5).toFloat(), 1f..10f, 8)
                if (enabled) setProgress { choose(it.roundToInt().coerceIn(1, 10)); true } else disabled()
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    if ((down.position - center).getDistance() < size.width * .24f) return@awaitEachGesture
                    down.consume()
                    choose(effortFromPoint(down.position.x - center.x, down.position.y - center.y))
                    drag(down.id) { event ->
                        event.consume()
                        choose(effortFromPoint(event.position.x - center.x, event.position.y - center.y))
                    }
                }
            }) {
            val d = size.minDimension
            val r = d * .43f
            val origin = Offset(center.x - r, center.y - r)
            val arc = Size(2 * r, 2 * r)
            val style = Stroke(d * .062f, cap = StrokeCap.Round)
            fun point(position: Float): Offset {
                val angle = Math.toRadians(140.0 + position * 260)
                return center + Offset(cos(angle).toFloat() * r, sin(angle).toFloat() * r)
            }
            drawArc(track, 140f, 260f, false, origin, arc, style = style)
            if (rating != null) {
                val fill = Brush.sweepGradient(
                    0f to Color(0xFFF48355), .11f to effortColor(10), .39f to effortColor(1),
                    .63f to Color(0xFFFFD97A), .86f to effortColor(6), 1f to Color(0xFFF48355),
                    center = center,
                )
                drawArc(fill, 140f, 260f * progress, false, origin, arc, style = style)
            }
            repeat(10) { drawCircle(dot, d * .009f, point(it / 9f)) }
            if (rating != null) {
                drawCircle(tint.copy(alpha = .3f), d * .06f, point(progress))
                drawCircle(dot, d * .044f, point(progress))
                drawCircle(tint, d * .029f, point(progress))
            }
        }
        Text(rating?.toString() ?: "–", color = if (Palette.isDark || rating == null) tint else Palette.textPrimary,
            fontSize = with(LocalDensity.current) { minOf(54.sp.toDp(), 68.dp).toSp() }, fontWeight = FontWeight.SemiBold)
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(.66f).padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("1", color = Palette.textSecondary)
            Text("10", color = Palette.textSecondary)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton({ choose((rating ?: 5) - 1) }, enabled = enabled && rating != 1) {
            Icon(Icons.Filled.Remove, "Lower effort")
        }
        Text(rating?.let { effortWords[it - 1] } ?: "Rate your effort", Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary, textAlign = TextAlign.Center)
        GlassIconButton({ choose((rating ?: 5) + 1) }, enabled = enabled && rating != 10) {
            Icon(Icons.Filled.Add, "Raise effort")
        }
    }
    Text(when (rating ?: 0) {
        0 -> "Tap or drag the dial from 1 (very easy) to 10 (your maximum)."
        in 1..3 -> "Easy to keep going and hold a conversation."
        in 4..6 -> "Takes effort. You could still speak in phrases."
        in 7..9 -> "Challenging. Only a few words at a time."
        else -> "As hard as you could go."
    }, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutEffortSheet(live: LiveSession, vm: WorkoutViewModel, watch: WatchAccess, cancel: () -> Unit) {
    val state by vm.saveState.collectAsState()
    val saving = state.busy
    val savingNow by rememberUpdatedState(saving)
    val tint by animateColorAsState((live.effort?.let(::effortColor) ?: Palette.surface).copy(alpha = .14f), label = "Effort wash")
    val elapsed = live.elapsed(requireNotNull(live.reviewAtMs))
    OpenHealthBottomSheet(onDismissRequest = cancel, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true, confirmValueChange = { !savingNow || it != SheetValue.Hidden })) {
        if (saving) {
            WorkoutTransition(saving = true, completedSets = live.doneSets, savedOnPhone = state == WorkoutSaveState.SAVED_ON_PHONE)
            return@OpenHealthBottomSheet
        }
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, tint, Color.Transparent))).navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("How was the workout?", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
                Text(clock(elapsed) + " active · " + live.doneSets + if (live.doneSets == 1) " set completed" else " sets completed",
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                EffortDial(live.effort, !saving, vm::rateEffort)
                if (live.effort != null) TextButton({ vm.rateEffort(null) }, enabled = !saving) { Text("Clear rating") }
                if (state == WorkoutSaveState.FAILED) Text("Couldn’t save the workout. Your sets are still here. Try again.",
                    color = Palette.critical, textAlign = TextAlign.Center)
            }
            Button({ vm.finishWithReceipt(watch.notifySaved) }, Modifier.ownRow().heightIn(min = 42.dp), enabled = !saving, busy = saving) {
                StatusText(when {
                    saving -> "Saving…"
                    live.effort == null -> "Save without rating"
                    else -> "Save and end workout"
                })
            }
            GlassTextButton(cancel, enabled = !saving, modifier = Modifier.padding(top = 8.dp).ownRow()) {
                Text("Back to workout")
            }
        }
    }
}

@Composable
internal fun SessionTiming(s: StrengthSession) {
    val elapsed = s.activeDuration ?: return
    val total = s.totalDuration ?: return
    val pause = total.minus(elapsed)
    if (s.effort == null && pause == Duration.ZERO) return
    SoftCard {
        if (pause > Duration.ZERO) {
            Text("Total time " + clock(total) + " · Paused " + clock(pause),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        s.effort?.takeIf { it in 1..10 }?.let {
            Text("Effort $it/10 · " + effortWords[it - 1], style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        }
    }
}
