package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.watchtracker.AiState
import dev.watchtracker.domain.buddy.*
import dev.watchtracker.ui.buddies.BuddyActions
import dev.watchtracker.ui.buddies.threadName
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal enum class HistoryPage { LIST, MENU, EDIT, DELETE }
internal val LocalHistoryPage = staticCompositionLocalOf<HistoryPage?> { null }

internal fun AiState.savedChats(): List<BuddyThread> =
    threads.filter { t ->
        !t.isGroup && buddy(t.buddyIds.singleOrNull()) != null &&
            (t.isConversation || !previews[t.id].isNullOrBlank() || (t.id == threadId && chat.isNotEmpty()))
    }.sortedByDescending { it.updatedAt }

private fun chatDate(millis: Long): String {
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (today.year == day.year) "MMM d" else "MMM d, yyyy"))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ConversationHistory(
    ai: AiState, tint: Color, actions: BuddyActions, settings: (() -> Unit)?,
    onDelete: (String) -> Unit, opened: () -> Unit, dismiss: () -> Unit,
) {
    val threads = remember(ai.threads, ai.previews, ai.buddies, ai.threadId, ai.chat.isEmpty()) { ai.savedChats() }
    val initial = LocalHistoryPage.current
    var page by remember { mutableStateOf(initial ?: HistoryPage.LIST) }
    var selectedId by remember { mutableStateOf(threads.firstOrNull()?.id) }
    val selected = threads.firstOrNull { it.id == selectedId }
    val buddy = ai.thread?.buddyIds?.singleOrNull() ?: Buddies.ATOM
    fun title(t: BuddyThread) = conversationTitle(t.title, ai.previews[t.id]?.removePrefix("You: "), "New chat")
    fun choose(t: BuddyThread) { selectedId = t.id; page = HistoryPage.MENU }
    fun reset() { page = HistoryPage.LIST }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Palette.background)
            .background(Brush.verticalGradient(listOf(tint.copy(.15f), Color.Transparent), endY = 680f))
            .safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderIcon(Icons.Outlined.Close, "Close history", dismiss)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("History", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                }
                if (settings != null) HeaderIcon(Icons.Outlined.Settings, "Settings") { dismiss(); settings() }
                else Spacer(Modifier.width(38.dp))
            }
            GlassButton(onClick = { actions.startConversation(buddy); opened() },
                enabled = !ai.replying, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
                Text("Start new chat")
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Outlined.EditNote, null, Modifier.size(20.dp))
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (threads.isEmpty()) item {
                    Text("Your conversations will appear here.", Modifier.padding(12.dp), color = Palette.textSecondary)
                }
                items(threads, key = { it.id }) { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface)
                        .combinedClickable(enabled = !ai.replying, role = Role.Button, onLongClickLabel = "Chat options",
                            onLongClick = { choose(t) }, onClick = { actions.openThread(t.id); opened() })
                        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${chatDate(t.updatedAt)} · ${ai.threadName(t)}", color = Palette.textSecondary,
                                style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(title(t), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Box {
                            IconButton({ choose(t) }, enabled = !ai.replying) {
                                Icon(Icons.Outlined.MoreHoriz, "Options for ${title(t)}", tint = Palette.textSecondary)
                            }
                            GlassMenu(page == HistoryPage.MENU && selectedId == t.id, ::reset) {
                                GlassMenuItem("Edit title", { page = HistoryPage.EDIT }, icon = Icons.Outlined.Edit)
                                GlassMenuItem("Delete", { page = HistoryPage.DELETE }, icon = Icons.Outlined.DeleteOutline, destructive = true)
                            }
                        }
                    }
                }
            }
        }
        if (selected != null && page == HistoryPage.DELETE) {
            AlertDialog(onDismissRequest = ::reset, title = { Text("Delete this chat?") },
                text = { Text("This removes the messages and draft from this device. Saved memories stay separate.") },
                dismissButton = { TextButton(::reset) { Text("Cancel") } },
                confirmButton = { TextButton({ reset(); onDelete(selected.id) }, enabled = !ai.replying, destructive = true) {
                    Text("Delete chat")
                } })
        }
        if (selected != null && page == HistoryPage.EDIT) {
            var input by remember(selected.id) { mutableStateOf(title(selected)) }
            AlertDialog(onDismissRequest = ::reset, title = { Text("Edit title") },
                text = { TextField(input, { input = it.take(80) }, singleLine = true, label = { Text("Chat title") }) },
                dismissButton = { TextButton(::reset) { Text("Cancel") } },
                confirmButton = { TextButton({ actions.renameConversation(selected.id, input.trim()); reset() },
                    enabled = !ai.replying && input.isNotBlank()) { Text("Save") } })
        }
    }
}
