package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.watchtracker.AiState
import dev.watchtracker.ChatMessage
import dev.watchtracker.UiState
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.ui.buddies.LocalBuddyMotion
import dev.watchtracker.ui.buddies.threadName
import dev.watchtracker.ui.components.ReplyGlyphPlayback
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette

internal val LocalReplyClipboard = staticCompositionLocalOf<((String) -> Boolean)?> { null }
internal enum class ReplyNotice(val label: String) {
    COPIED("Message copied"), FAILED("Couldn’t copy"), DRAFT("Added to draft"),
    FEEDBACK("Saved on this device"), PREVIEW_FEEDBACK("Saved in preview"),
}
internal val LocalReplyNotice = staticCompositionLocalOf<((ReplyNotice) -> Unit)?> { null }

/** Only show turns from this presentation. The full chat, files and draft stay in their original thread. */
internal fun quickTurns(chat: List<ChatMessage>, start: Int): List<ChatMessage> =
    chat.filterNot { it.isError }.drop(start.coerceAtLeast(0)).let { turns ->
        if (turns.isNotEmpty() && chat.lastOrNull()?.isError == true) turns + chat.last() else turns
    }

@Composable
internal fun CompactCoach(
    ai: AiState, overview: UiState?, buddy: Buddy?, tint: Color, start: Int, suggest: Boolean,
    playback: ReplyGlyphPlayback,
    chatDraft: CoachDraft, photos: dev.watchtracker.data.SentPhotoPreviews, correct: ((Set<ReplyProblem>, String) -> Unit)?,
    history: (() -> Unit)?, restore: (() -> Unit)?, pick: (String) -> Unit, expand: () -> Unit, dismiss: () -> Unit, composer: @Composable () -> Unit,
) {
    val turns = remember(start, ai.chat) { quickTurns(ai.chat, start) }
    val offerToday = ai.ready && ai.thread?.isGroup == false && rememberAtomFollowUps()
    val suggestions = remember(overview?.selectedDate, overview?.days, overview?.goals,
        overview?.refreshing, overview?.syncFailed, buddy, offerToday) {
        buddySuggestions(overview, buddy, previous = null, offerToday = offerToday).take(3)
    }
    var notice by remember(ai.threadId) { mutableStateOf<ReplyNotice?>(null) }
    var event by remember(ai.threadId) { mutableIntStateOf(0) }
    LaunchedEffect(event) {
        if (notice != null) { kotlinx.coroutines.delay(3200); notice = null }
    }
    val list = rememberLazyListState()
    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) list.scrollToItem(turns.lastIndex)
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val motion = chatWindowMotion(LocalBuddyMotion.current, playback, turns.lastOrNull())
        // Keep the Home hierarchy visible under the conversation. Only the dialog's
        // background is blurred, and the dim layer still works on older devices.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val radius = with(LocalDensity.current) { 10.dp.roundToPx() }
        DisposableEffect(window, radius) {
            if (window != null) {
                val original = WindowManager.LayoutParams().apply { copyFrom(window.attributes) }
                window.setDimAmount(.43f)
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = radius }
                }
                onDispose { window.attributes = original }
            } else onDispose { }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 14.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderIcon(Icons.Outlined.Close, "Close", dismiss)
                if (history != null) {
                    Spacer(Modifier.width(10.dp))
                    HeaderIcon(Icons.Outlined.History, "History", history)
                }
                Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    val status = notice
                    if (status == null) {
                        GlassTextButton(expand) {
                            CompositionLocalProvider(LocalBuddyMotion provides motion) {
                                dev.watchtracker.ui.buddies.ThreadAvatar(ai, ai.thread, 24.dp)
                            }
                            Text(ai.threadName(ai.thread), Modifier.widthIn(max = 120.dp).padding(start = 8.dp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        }
                    } else {
                        Text(status.label, Modifier.clip(RoundedCornerShape(24.dp)).background(Palette.surface)
                            .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 14.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                }
                HeaderIcon(Icons.Outlined.OpenInFull, "Expand chat", expand)
            }
            LazyColumn(
                state = list, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, if (turns.isEmpty()) Alignment.Bottom else Alignment.Top),
            ) {
                if (turns.isEmpty() && suggest) itemsIndexed(suggestions) { _, (label, detail, question) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface.copy(.95f))
                        .clickable(role = Role.Button, onClickLabel = "Use as draft") { pick(question) }
                        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall,
                                color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.padding(start = 10.dp).size(32.dp)
                            .background(tint.copy(alpha = .18f), RoundedCornerShape(50)),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.ArrowUpward, null, Modifier.size(18.dp), tint = Palette.textPrimary)
                        }
                    }
                }
                itemsIndexed(turns) { index, message ->
                    if (message.fromUser) {
                        val images = photos.lookup(ai.threadId, start + index, message.text)
                        Column(Modifier.fillMaxWidth()) {
                            if (images.isNotEmpty()) SentPhotos(images)
                            val caption = if (images.isNotEmpty()) message.text.substringAfter('\n')
                                .takeUnless { it == "Summarize the important details in this file." } else message.text
                            if (!caption.isNullOrBlank()) UserMessage(caption, tint)
                        }
                    } else Box(
                        Modifier.fillMaxWidth(.91f).clip(RoundedCornerShape(22.dp)).background(Palette.surface.copy(.98f)).padding(14.dp),
                    ) {
                        CompositionLocalProvider(LocalReplyNotice provides { notice = it; event++ }, LocalBuddyMotion provides motion) {
                            CoachMessage(chatDraft, message, ai.replying && index == turns.lastIndex, showAtom = true,
                                playback = playback,
                                buddy = ai.buddy(message.author) ?: buddy, named = false,
                                correct = correct.takeIf { index == turns.lastIndex }, restore = restore.takeIf { index == turns.lastIndex })
                        }
                    }
                }
            }
            Box(Modifier.padding(bottom = 8.dp)) { composer() }
        }
    }
}
