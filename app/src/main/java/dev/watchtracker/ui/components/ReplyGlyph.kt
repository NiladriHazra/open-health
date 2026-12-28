package dev.watchtracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.max

private const val columns = 19
private const val rows = 5

/** Keep the last event with its reply, even when the list disposes the row. No text or saved state. */
internal class ReplyGlyphPlayback {
    private var lastStage = -1
    private var wasWriting = false

    fun begin(stage: Int, writing: Boolean, enabled: Boolean): Boolean {
        val changed = lastStage != stage || wasWriting != writing
        // Quiet events are consumed too. Restoring focus must never queue a sweep.
        lastStage = stage
        wasWriting = writing
        return changed && enabled
    }
}

/** A short line of LEDs beside the speaker. A real change in reply state sends one crest across it. */
@Composable
internal fun ReplyGlyph(
    tint: Color, stage: Int, writing: Boolean, animate: Boolean,
    playback: ReplyGlyphPlayback = remember { ReplyGlyphPlayback() },
) {
    val moving = animate && !rememberReduceMotion()
    val phase = if (moving) remember(playback) { Animatable(1f) } else null
    if (phase == null) {
        // Record the latest event without launching a coroutine for each step while editing.
        SideEffect { playback.begin(stage, writing, enabled = false) }
    } else {
        LaunchedEffect(playback, stage, writing) {
            if (playback.begin(stage, writing, enabled = true)) {
                phase.snapTo(0f)
                phase.animateTo(1f, tween(if (writing) 1280 else 2350, easing = LinearEasing))
            }
        }
    }

    val dark = Palette.isDark
    // Palette interpolation converts color spaces. Cache it outside the frame loop.
    val inkRamp = remember(tint, dark) {
        val edge = if (dark) Color.White else Color.Black
        val base = lerp(tint, edge, if (dark) .21f else .28f)
        val light = lerp(tint, edge, if (dark) .55f else .10f)
        List(33) { lerp(base, light, it / 32f) }
    }
    Spacer(Modifier.size(72.dp, 19.dp).graphicsLayer().drawWithCache {
        val pitch = minOf(size.width / columns, size.height / rows)
        val radius = pitch * .345f
        val x0 = size.width * .5f - pitch * (columns - 1) / 2
        val y0 = size.height * .5f - pitch * (rows - 1) / 2
        val standing = FloatArray(columns) { ledCrest((it - (columns - 1) / 2) * .85f) }
        onDrawBehind {
            val head = if (phase != null) (columns + 12) * phase.value - 6f else 0f
            for (x in 0 until columns) {
                val crest = if (phase != null) ledCrest(x - head) else 0f
                val height = ledHeight(standing[x], crest, writing)
                val ink = inkRamp[(crest * inkRamp.lastIndex + .5f).toInt()]
                for (row in 0 until rows) {
                    val distance = abs(row - 2)
                    val energy = (1f + height * 2f - distance).coerceIn(0f, 1f)
                    val opacity = .095f + energy * (.34f + .39f * crest)
                    val point = Offset(x0 + pitch * x, y0 + pitch * row)
                    if (crest > .45f && energy > 0f) {
                        drawCircle(ink, radius * 1.7f, point, alpha = .13f * crest * energy)
                    }
                    drawCircle(ink, radius, point, alpha = opacity)
                }
            }
        }
    })
}

/** A first token changes only a moving sweep. At rest the LED pattern stays identical. */
internal fun ledHeight(standing: Float, crest: Float, writing: Boolean): Float =
    max(standing * .38f, if (writing) crest * .58f else crest)

/** A smooth compact pulse, quiet at either boundary. No random flicker or fake progress. */
internal fun ledCrest(distance: Float): Float {
    val t = (1f - abs(distance) / 4f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
