package dev.watchtracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

private val EASE = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val EASE_LID = CubicBezierEasing(0.34f, 1.1f, 0.64f, 1f)
private val ACCENT = Color(0xFFFF5F2E)

private enum class DeleteStatus { IDLE, DELETED, KEPT }

/**
 * Two-step delete, after rare-ui's delete button: a tile with a bin; tap and the tile widens, the
 * lid tips back on its hinge, the bin sinks, and a recessed tray slides in with an orange ✓ and an
 * ✕. Confirming draws an orange check in the tile; cancelling gives the bin a little squish.
 * Haptic ticks on open, confirm and cancel.
 */
@Composable
fun DeleteButton(
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit = {},
    tile: Dp = 44.dp,
) {
    val haptics = LocalHapticFeedback.current
    var open by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(DeleteStatus.IDLE) }
    val panel = tile * 1.75f
    val width by animateDpAsState(if (open) tile + panel else tile, tween(620, easing = EASE), label = "width")
    val lid by animateFloatAsState(if (open) -35f else 0f, tween(600, easing = EASE_LID), label = "lid")
    val wallTop by animateFloatAsState(if (open) 13.5f else 6f, tween(560, easing = EASE), label = "wall")
    val settle = remember { Animatable(1f) }
    val check = remember { Animatable(0f) }
    val surface = if (Palette.isDark) Color(0xFF262626) else Color(0xFFF4F4F9)
    val recess = if (Palette.isDark) Color(0xFF1B1B1B) else Color(0xFFE7E7EF)
    val glyph = if (Palette.isDark) Color(0xFF9B9AA7) else Color(0xFF868593)

    LaunchedEffect(status) {
        when (status) {
            DeleteStatus.KEPT -> {
                settle.animateTo(0.86f, tween(180, easing = EASE)); settle.animateTo(1f, tween(270, easing = EASE))
                delay(150); status = DeleteStatus.IDLE
            }
            DeleteStatus.DELETED -> {
                check.snapTo(0f); check.animateTo(1f, tween(450, easing = EASE))
                delay(950); status = DeleteStatus.IDLE
            }
            DeleteStatus.IDLE -> Unit
        }
    }

    fun resolve(next: DeleteStatus) {
        open = false
        status = next
        haptics.performHapticFeedback(if (next == DeleteStatus.DELETED) HapticFeedbackType.Confirm else HapticFeedbackType.TextHandleMove)
        if (next == DeleteStatus.DELETED) onConfirm() else onCancel()
    }

    val shape = RoundedCornerShape(tile * 0.33f)
    Box(modifier.width(width).height(tile).clip(shape).background(surface)) {
        // The tray, sliding in from the left, with its little pointer toward the bin.
        AnimatedVisibility(
            open,
            Modifier.align(Alignment.CenterEnd),
            enter = fadeIn(tween(440, 140, EASE)) + slideInHorizontally(tween(440, 140, EASE)) { -it / 12 },
            exit = fadeOut(tween(300, easing = EASE)) + slideOutHorizontally(tween(300, easing = EASE)) { -it / 12 },
        ) {
            Box(Modifier.width(panel).fillMaxHeight().clip(shape).background(recess), contentAlignment = Alignment.Center) {
                Canvas(Modifier.align(Alignment.CenterStart).offset(x = (-5).dp).size(6.dp, 10.dp)) {
                    drawPath(Path().apply { moveTo(size.width, 0f); lineTo(0f, size.height / 2); lineTo(size.width, size.height); close() }, recess)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TrayCircle("Confirm delete", surface, index = 0, onClick = { resolve(DeleteStatus.DELETED) }) { drawCheck(ACCENT, 1f, 3.5f) }
                    TrayCircle("Cancel", surface, index = 1, onClick = { resolve(DeleteStatus.KEPT) }) {
                        val s = size.width / 24f
                        drawLine(glyph, Offset(6 * s, 6 * s), Offset(18 * s, 18 * s), 3.5f * s, StrokeCap.Round)
                        drawLine(glyph, Offset(18 * s, 6 * s), Offset(6 * s, 18 * s), 3.5f * s, StrokeCap.Round)
                    }
                }
            }
        }
        // The tile itself: the bin (or the check after deleting).
        val press = remember { MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val tap by animateFloatAsState(if (pressed) 0.94f else 1f, tween(200, easing = EASE), label = "tap")
        Box(
            Modifier.size(tile).scale(tap).clip(shape)
                .clickable(press, null, role = Role.Button) {
                    if (open) resolve(DeleteStatus.KEPT) else {
                        status = DeleteStatus.IDLE; open = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                .semantics { contentDescription = if (open) "Keep" else "Delete" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(tile * 0.42f).scale(settle.value)) {
                if (status == DeleteStatus.DELETED) drawCheck(ACCENT, check.value, 2.5f) else drawBin(glyph, wallTop, lid)
            }
        }
    }
}

@Composable
private fun TrayCircle(label: String, fill: Color, index: Int, onClick: () -> Unit, glyph: DrawScope.() -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.84f else 1f, spring(dampingRatio = 0.4f, stiffness = 520f), label = "press")
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(140L + index * 70L); shown = true }
    AnimatedVisibility(shown, enter = fadeIn(tween(440, easing = EASE)) + scaleIn(tween(440, easing = EASE), initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
        Box(
            Modifier.size(28.dp).scale(s).shadow(1.5.dp, CircleShape).clip(CircleShape).background(fill)
                .clickable(press, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Canvas(Modifier.size(14.dp), onDraw = glyph) }
    }
}

/** The bin in a 24-unit box: body walls start at [top] (they sink as it opens); the lid tips by [lid] degrees around its hinge. */
private fun DrawScope.drawBin(color: Color, top: Float, lid: Float) {
    val k = size.width / 24f
    val stroke = Stroke(2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    scale(1f, 1f, pivot = Offset.Zero) {
        val body = Path().apply {
            moveTo(19 * k, top * k); lineTo(19 * k, 20 * k)
            quadraticTo(19 * k, 22 * k, 17 * k, 22 * k); lineTo(7 * k, 22 * k)
            quadraticTo(5 * k, 22 * k, 5 * k, 20 * k); lineTo(5 * k, top * k)
        }
        drawPath(body, color, style = stroke)
        rotate(lid, pivot = Offset(3 * k, 6 * k)) {
            drawLine(color, Offset(3 * k, 6 * k), Offset(21 * k, 6 * k), 2f * k, StrokeCap.Round)
            val handle = Path().apply {
                moveTo(8 * k, 6 * k); lineTo(8 * k, 4 * k); quadraticTo(8 * k, 2 * k, 10 * k, 2 * k)
                lineTo(14 * k, 2 * k); quadraticTo(16 * k, 2 * k, 16 * k, 4 * k); lineTo(16 * k, 6 * k)
            }
            drawPath(handle, color, style = stroke)
        }
    }
}

/** A check mark drawn up to [progress] of its length, in a 24-unit box. */
private fun DrawScope.drawCheck(color: Color, progress: Float, width: Float) {
    val k = size.width / 24f
    val full = Path().apply { moveTo(4 * k, 12.5f * k); lineTo(9.5f * k, 18 * k); lineTo(20 * k, 7 * k) }
    val part = Path()
    PathMeasure().apply { setPath(full, false); getSegment(0f, length * progress, part, true) }
    drawPath(part, color, style = Stroke(width * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
