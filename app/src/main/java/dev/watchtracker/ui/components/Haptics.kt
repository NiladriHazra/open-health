package dev.watchtracker.ui.components

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The app's haptics, provided as LocalHapticFeedback by the theme so every existing call gets it.
 *
 * Compose's default maps TextHandleMove (used across the app for ticks) to a feedback many phones
 * barely play; here every type gets the crispest constant the OS has, with fallbacks for older
 * versions. Light ticks closer than [MIN_GAP_MS] apart are dropped so a fast scrub or a press that
 * also selects never turns into a buzz; deliberate ones (confirm, reject, toggles, long press,
 * thresholds) always play. The system's touch-feedback setting is respected by the View.
 */
class AppHaptics(private val view: View) : HapticFeedback {
    private var lastTickAt = 0L

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val deliberate = hapticFeedbackType in DELIBERATE
        val now = SystemClock.uptimeMillis()
        if (!deliberate) {
            if (now - lastTickAt < MIN_GAP_MS) return
            lastTickAt = now
        }
        view.performHapticFeedback(constant(hapticFeedbackType))
    }

    private fun constant(type: HapticFeedbackType): Int {
        val api34 = Build.VERSION.SDK_INT >= 34
        val api30 = Build.VERSION.SDK_INT >= 30
        return when (type) {
            // Value ticks: pickers, scrubbing, tabs, segments.
            HapticFeedbackType.TextHandleMove, HapticFeedbackType.SegmentTick ->
                if (api34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.SegmentFrequentTick ->
                if (api34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.ToggleOn -> if (api34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
            HapticFeedbackType.ToggleOff -> if (api34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.GestureThresholdActivate ->
                if (api34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.CONTEXT_CLICK
            HapticFeedbackType.Confirm -> if (api30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            HapticFeedbackType.Reject -> if (api30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            HapticFeedbackType.GestureEnd -> if (api30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CLOCK_TICK
            HapticFeedbackType.LongPress -> HapticFeedbackConstants.LONG_PRESS
            HapticFeedbackType.VirtualKey -> HapticFeedbackConstants.VIRTUAL_KEY
            HapticFeedbackType.ContextClick -> HapticFeedbackConstants.CONTEXT_CLICK
            else -> HapticFeedbackConstants.KEYBOARD_TAP
        }
    }

    private companion object {
        const val MIN_GAP_MS = 45L
        val DELIBERATE = setOf(
            HapticFeedbackType.Confirm, HapticFeedbackType.Reject, HapticFeedbackType.LongPress,
            HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff, HapticFeedbackType.GestureThresholdActivate,
        )
    }
}

/**
 * Wraps the app's press highlight so every clickable that uses the default indication also gives a light
 * tap as it's released. A press that turns into a scroll is cancelled, not released, so
 * scrolling past cards stays silent; pressSquish ticks at the same moment, so the two merge.
 */
class HapticIndication(private val highlight: IndicationNodeFactory) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, highlight)

    override fun equals(other: Any?) = other is HapticIndication && other.highlight == highlight
    override fun hashCode() = highlight.hashCode() * 31 + 7

    private class Node(private val source: InteractionSource, highlight: IndicationNodeFactory) :
        DelegatingNode(), CompositionLocalConsumerModifierNode {
        init {
            delegate(highlight.create(source))
        }

        override fun onAttach() {
            coroutineScope.launch {
                source.interactions.collect {
                    if (it is PressInteraction.Release) currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.KeyboardTap)
                }
            }
        }
    }
}

/**
 * The platform's overscroll, plus a soft bump when a drag or fling runs into the top or bottom of
 * a list. One bump per gesture.
 */
class HapticOverscrollFactory(private val platform: OverscrollFactory, private val haptics: HapticFeedback) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = Effect(platform.createOverscrollEffect(), haptics)

    override fun equals(other: Any?) = other is HapticOverscrollFactory && other.platform == platform && other.haptics == haptics
    override fun hashCode() = platform.hashCode() * 31 + haptics.hashCode()

    private class Effect(private val inner: OverscrollEffect, private val haptics: HapticFeedback) : OverscrollEffect {
        /** Set once the edge has been felt; cleared as soon as the list moves again. */
        private var bumped = false

        override val isInProgress: Boolean get() = inner.isInProgress
        override val node: DelegatableNode get() = inner.node

        override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset =
            inner.applyToScroll(delta, source) { available ->
                val consumed = performScroll(available)
                val left = available - consumed
                if (abs(consumed.x) + abs(consumed.y) > 0.5f) {
                    bumped = false
                } else if (source == NestedScrollSource.UserInput && abs(left.x) + abs(left.y) > 1f) {
                    bump()
                }
                consumed
            }

        override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
            inner.applyToFling(velocity) { v ->
                val left = performFling(v)
                // The fling ran out of list with speed to spare: it hit the edge.
                if (abs(left.x) + abs(left.y) > 400f) bump()
                left
            }
            bumped = false
        }

        private fun bump() {
            if (bumped) return
            bumped = true
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        }
    }
}
