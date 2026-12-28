package dev.watchtracker.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.watchtracker.ChatMessage
import dev.watchtracker.ui.components.ReplyGlyphPlayback
import dev.watchtracker.ui.components.rememberReduceMotion

/** Check the actual chat window. A compact chat owns a dialog while its host window loses focus. */
@Composable
internal fun chatWindowMotion(allowed: Boolean, playback: ReplyGlyphPlayback, reply: ChatMessage? = null): Boolean {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = allowed && state == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused
    if (!active) {
        // Consume quiet updates even when the lazy list has disposed the row. Ghost has only stage 0.
        val stage = reply?.steps?.size ?: 0
        val writing = !reply?.text.isNullOrEmpty()
        SideEffect { playback.begin(stage, writing, enabled = false) }
    }
    return active
}

/** A draft may outlast the keyboard. Focus alone must also pause motion before the first edit. */
@Composable
internal fun chatMotionAllowed(
    focused: Boolean,
    hasDraft: Boolean,
    dictating: Boolean,
    covered: Boolean,
    hasAttachment: Boolean = false,
): Boolean = rememberChatMotion() && !rememberReduceMotion() &&
    !focused && !hasDraft && !dictating && !covered && !hasAttachment
