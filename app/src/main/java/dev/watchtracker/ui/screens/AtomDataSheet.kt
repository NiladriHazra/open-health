package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.watchtracker.AtomData
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The combined action is deliberately limited to these three stores, even if more are added. */
internal enum class AtomReset(
    val title: String, val detail: String, val confirmation: String, vararg targets: AtomData,
) {
    CHATS("Delete chats", "Messages and drafts for all buddies",
        "This removes every message and draft on this phone. Buddies, groups, goals and check-ins stay.",
        AtomData.CHATS),
    FILES("Delete saved replies", "Files saved in this profile",
        "This removes replies saved in this profile on this phone. Chats and exported copies stay.",
        AtomData.FILES),
    MEMORIES("Delete memories", "Facts Atom remembers about you",
        "This removes all memories on this phone. Atom can learn new facts from future chats.",
        AtomData.MEMORIES),
    ALL("Delete all three", "Chats, saved replies and memories",
        "This removes chats, drafts, saved replies for this profile and memories on this phone. Buddies, check-ins and health records stay.",
        AtomData.CHATS, AtomData.MEMORIES, AtomData.FILES);

    private val categories = targets.toList()
    fun pending(cleared: Set<AtomData>) = categories.filterNot { it in cleared }
    fun available(cleared: Set<AtomData>, replying: Boolean): Boolean {
        val remaining = pending(cleared)
        return remaining.isNotEmpty() && (!replying || remaining.all { it == AtomData.FILES })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AtomDataSheet(replying: Boolean, preview: Boolean, erase: suspend (AtomData) -> Unit, close: () -> Unit) {
    var selection by remember { mutableStateOf<AtomReset?>(null) }
    var busy by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(setOf<AtomData>()) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    OpenHealthBottomSheet(
        onDismissRequest = { if (!busy) close() },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        IntelligenceHeader("Data controls") { if (!busy) close() }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 24.dp)) {
            IntelligenceCard {
                listOf(AtomReset.CHATS, AtomReset.FILES, AtomReset.MEMORIES).forEachIndexed { index, item ->
                    if (index > 0) IntelligenceDivider()
                    val done = item.pending(cleared).isEmpty()
                    val waiting = !done && !item.available(cleared, replying)
                    val icon = when (item) {
                        AtomReset.CHATS -> Icons.Outlined.ChatBubbleOutline
                        AtomReset.FILES -> Icons.Outlined.FolderOpen
                        AtomReset.MEMORIES -> Icons.Outlined.Psychology
                        AtomReset.ALL -> Icons.Outlined.DeleteOutline
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, enabled = !waiting && !busy && !done) {
                            failed = false
                            selection = item
                        }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(icon, null, Modifier.size(36.dp).background(Palette.surfaceHigh, RoundedCornerShape(11.dp))
                            .padding(7.dp), tint = Palette.textSecondary)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.title, style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
                            Text(when {
                                done -> "Cleared"
                                waiting -> "Wait for the reply to finish"
                                else -> item.detail
                            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        Icon(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.DeleteOutline, null,
                            tint = when {
                                done -> Palette.accent
                                waiting -> Palette.textMuted
                                else -> Palette.critical
                            })
                    }
                }
            }
            val reset = AtomReset.ALL
            val remaining = reset.pending(cleared)
            if (cleared.isEmpty() || remaining.size > 1) GlassButton({
                failed = false
                selection = reset
            }, Modifier.ownRow().padding(top = 14.dp).heightIn(min = 42.dp),
                enabled = !busy && reset.available(cleared, replying), ink = Palette.critical) {
                Text(when {
                    cleared.isEmpty() -> reset.title
                    else -> "Delete both remaining categories"
                })
            }
            Text(if (preview) "Sample data only. Your records are unchanged."
                else "These controls affect this phone only. Health records and past uploads stay unchanged.",
                Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
    selection?.let { item ->
        val canErase = item.available(cleared, replying)
        AlertDialog(onDismissRequest = { if (!busy) selection = null },
            title = { Text(if (item == AtomReset.ALL) "Delete local Atom data?" else "${item.title}?") },
            text = {
                Text(when {
                    !canErase -> "Wait for the current reply to finish."
                    failed -> "Couldn’t finish. Check your storage and retry. Items already cleared will stay deleted."
                    preview -> "This removes sample data only. Your records stay unchanged."
                    else -> item.confirmation + " This can’t be undone."
                })
            },
            dismissButton = { TextButton({ selection = null }, enabled = !busy) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = !busy && canErase, onClick = {
                    if (busy || !item.available(cleared, replying)) return@TextButton
                    busy = true
                    scope.launch {
                        try {
                            // Separate local stores can fail independently. Only mark acknowledged erases.
                            withContext(NonCancellable) {
                                for (target in item.pending(cleared)) {
                                    erase(target)
                                    cleared = cleared + target
                                }
                            }
                            selection = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                }, destructive = true) {
                    StatusText(when {
                        busy -> "Deleting…"
                        failed -> "Retry"
                        else -> "Delete"
                    })
                }
            })
    }
}
