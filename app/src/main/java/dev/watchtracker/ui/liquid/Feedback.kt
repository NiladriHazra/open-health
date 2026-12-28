package dev.watchtracker.ui.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

/** A light tap as an action lands. AppHaptics merges it with any other tick at the same moment. */
@Composable
internal fun tapFeedback(onClick: () -> Unit): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val action by rememberUpdatedState(onClick)
    return remember(haptics) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            action()
        }
    }
}

/** Rows and cards darken while held and let go slowly, like a UIKit cell. Nothing spreads from the finger. */
internal object RowHighlight : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1

    private class Node(source: InteractionSource) : PressNode(source) {
        override fun ContentDrawScope.draw() {
            drawContent()
            val held = pressed.value
            if (held > 0f) {
                val ink = if (Palette.isDark) Color.White.copy(alpha = .10f) else Color.Black.copy(alpha = .07f)
                drawRect(ink, alpha = held)
            }
        }
    }
}

/** Borderless text and icon actions fade under the finger. */
internal object FadeHighlight : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 2

    private class Node(source: InteractionSource) : PressNode(source) {
        private val paint = Paint()
        override fun ContentDrawScope.draw() {
            val held = pressed.value
            if (held <= 0f) {
                drawContent()
                return
            }
            paint.alpha = 1f - held * .68f
            drawContext.canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
            drawContent()
            drawContext.canvas.restore()
        }
    }
}

private abstract class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    protected val pressed = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            val held = mutableListOf<PressInteraction.Press>()
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> held.add(event)
                    is PressInteraction.Release -> held.remove(event.press)
                    is PressInteraction.Cancel -> held.remove(event.press)
                    else -> return@collect
                }
                val down = held.isNotEmpty()
                launch {
                    // Even the quickest tap shows the highlight before it fades.
                    if (down) pressed.animateTo(1f, tween(40)) else {
                        if (pressed.value < 1f) pressed.snapTo(1f)
                        pressed.animateTo(0f, tween(280))
                    }
                }
            }
        }
    }
}
