package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiState
import dev.watchtracker.data.buddy.BuddyStore
import dev.watchtracker.domain.buddy.isConversation
import dev.watchtracker.domain.buddy.Cadence
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

internal data class SidebarStart(val search: String = "", val checkIns: Boolean = false)
internal val LocalSidebarStart = staticCompositionLocalOf { SidebarStart() }

private enum class ChatFilter(val label: String) {
    ALL("All"), CHECK_INS("Check-ins"), CONVERSATIONS("Conversations"), PINNED("Pinned"), GROUPS("Groups")
}

private val SidebarChat.title get() = thread?.title?.takeIf { it.isNotBlank() } ?: buddy?.name ?: "Group"
private val SidebarChat.hasCheckIns get() = thread?.isConversation != true && buddy?.routines?.any { it.nextRun(java.time.LocalDateTime.now()) != null } == true ||
    thread?.goal?.cadence?.let { it != Cadence.NONE } == true

private fun age(timestamp: Long): String {
    val minutes = (System.currentTimeMillis() - timestamp).coerceAtLeast(0L) / 60000
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 1440 -> "${minutes / 60}h ago"
        else -> "${minutes / 1440}d ago"
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun AtomSidebar(
    ai: AiState, actions: BuddyActions, close: () -> Unit,
    newBuddy: () -> Unit, newGroup: () -> Unit, settings: (() -> Unit)?,
    records: (() -> Unit)?, files: (() -> Unit)?, intelligence: (() -> Unit)?, onHistory: (() -> Unit)?, menu: (SidebarChat) -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val preview = dev.watchtracker.ui.screens.isAtomPreview()
    val history = if (preview) remember(ai.threads, ai.previews) {
        ai.threads.map { thread ->
            val items = listOfNotNull(ai.previews[thread.id]?.takeIf { it.isNotBlank() }?.let { line ->
                dev.watchtracker.data.buddy.ThreadMessage(thread.buddyIds.firstOrNull(),
                    dev.watchtracker.data.StoredMessage(line.startsWith("You: "), line.removePrefix("You: ")))
            })
            thread to items
        }
    } else remember(context) { BuddyStore.get(context).threads }.collectAsState().value
    val messages = remember(history) { history.associate { it.first.id to it.second } }
    val receipts = remember(context, preview) { if (preview) null else context.getSharedPreferences("buddy_reads", 0) }
    // Switching threads re-saves the old thread and changes updatedAt. Compare
    // incoming message counts instead so revisiting a chat never marks it unread.
    val incoming = remember(messages) {
        messages.mapValues { (_, saved) -> saved.count { !it.note && !it.message.fromUser } }
    }
    var seen by remember { mutableStateOf(receipts?.all.orEmpty()) }
    val start = LocalSidebarStart.current
    var query by remember { mutableStateOf(start.search) }
    var filter by rememberSaveable { mutableStateOf(if (start.checkIns) ChatFilter.CHECK_INS else ChatFilter.ALL) }
    var filtering by remember { mutableStateOf(false) }
    var composing by rememberSaveable { mutableStateOf(false) }
    var routines by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val chats = remember(ai.buddies, ai.threads) {
        val direct = ai.buddies.map { buddy ->
            val t = ai.threads.firstOrNull { it.id == "dm_${buddy.id}" }
            SidebarChat(t, buddy, listOf(buddy), buddy.pinned || t?.pinned == true)
        }
        val groups = ai.threads.filter { it.isGroup }.map { t ->
            SidebarChat(t, null, t.buddyIds.mapNotNull { ai.buddy(it) }, t.pinned)
        }
        val sessions = ai.threads.filter { it.isConversation }.mapNotNull { t ->
            ai.buddy(t.buddyIds.single())?.let { buddy -> SidebarChat(t, buddy, listOf(buddy), t.pinned) }
        }
        (direct + groups + sessions).sortedWith(compareByDescending<SidebarChat> { it.pinned }.thenByDescending { it.thread?.updatedAt ?: 0L })
    }
    fun read(rows: List<SidebarChat>) {
        if (receipts == null) {
            seen = seen + rows.associate { it.id to (incoming[it.id] ?: 0) }
            return
        }
        val editor = receipts.edit()
        rows.forEach { editor.putInt(it.id, incoming[it.id] ?: 0) }
        editor.apply()
        seen = receipts.all
    }
    fun open(row: SidebarChat) {
        focus.clearFocus()
        read(listOf(row))
        if (row.thread != null) actions.openThread(row.id) else row.buddy?.let { actions.openBuddy(it.id) }
        close()
    }
    LaunchedEffect(ai.threadId, incoming[ai.threadId]) {
        chats.firstOrNull { it.id == ai.threadId }?.let { read(listOf(it)) }
    }
    LaunchedEffect(filter, query) { list.scrollToItem(0) }
    BackHandler(query.isNotEmpty()) { query = ""; focus.clearFocus() }
    val search = query.trim()
    // Direct inboxes are created with the buddy, before the user writes a single message.
    // Keep unstarted buddies in the picker and search. A group or separate chat was explicitly created.
    val currentId = ai.threadId.takeIf { ai.chat.isNotEmpty() }
    val results = remember(chats, messages, search, filter, currentId) {
        chats.mapNotNull { row ->
            val saved = messages[row.id].orEmpty()
            val matches = when (filter) {
                ChatFilter.ALL -> search.isNotBlank() || saved.isNotEmpty() || row.id == currentId ||
                    row.thread?.let { it.isGroup || it.isConversation } == true
                ChatFilter.CHECK_INS -> row.hasCheckIns
                ChatFilter.CONVERSATIONS -> saved.any { !it.note && it.message.fromUser }
                ChatFilter.PINNED -> row.pinned
                ChatFilter.GROUPS -> row.buddy == null
            }
            if (!matches) return@mapNotNull null
            val hit = if (search.isBlank()) null else saved.lastOrNull { !it.note && it.message.text.contains(search, true) }?.message?.text
            if (search.isNotBlank() && hit == null && !row.title.contains(search, true) &&
                row.thread?.goal?.objective?.contains(search, true) != true &&
                row.members.none { member -> member.name.contains(search, true) || member.role.contains(search, true) ||
                    member.label.contains(search, true) || member.routines.any { it.title.contains(search, true) || it.task.contains(search, true) } }
            ) return@mapNotNull null
            val excerpt = hit?.let { it.drop((it.indexOf(search, ignoreCase = true) - 18).coerceAtLeast(0)).take(90).replace('\n', ' ') }
            row to excerpt
        }
    }
    val paper = if (Palette.isDark) Palette.background else Color(0xFFF7F8FC)
    Column(Modifier.fillMaxSize().background(paper).statusBarsPadding().padding(horizontal = 15.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.weight(1f).shadow(10.dp, CircleShape, ambientColor = Color.Black.copy(.08f), spotColor = Color.Black.copy(.08f))
                .background(Palette.surface).heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, Modifier.size(19.dp), tint = Palette.textMuted)
                Spacer(Modifier.width(7.dp))
                BasicTextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
                    cursorBrush = SolidColor(Palette.accent), textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                    decorationBox = { field ->
                        if (query.isEmpty()) Text("Search chats", color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge)
                        field()
                    })
                if (query.isNotEmpty()) IconButton({ query = "" }, Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.Cancel, "Clear search", Modifier.size(18.dp), tint = Palette.textMuted)
                }
            }
            GlassIconButton({ focus.clearFocus(); composing = true }, size = 48.dp) {
                Icon(Icons.Outlined.EditNote, "Choose a chat", Modifier.size(27.dp), tint = Palette.textPrimary)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(vertical = 12.dp)) {
            if (search.isBlank()) {
                item {
                    intelligence?.let { SidebarLink(null, "Atom Intelligence") { close(); it() } }
                    onHistory?.let { SidebarLink(Icons.Outlined.History, "History") { close(); it() } }
                    records?.let { SidebarLink(Icons.Outlined.Assignment, "Health Records") { close(); it() } }
                    files?.let { SidebarLink(Icons.Outlined.FolderOpen, "Files") { close(); it() } }
                    SidebarLink(Icons.Outlined.Schedule, "Check-ins") { focus.clearFocus(); routines = true }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (filter == ChatFilter.ALL) "Chats" else filter.label, Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                    Box {
                        GlassIconButton({ focus.clearFocus(); filtering = true }) {
                            Icon(Icons.Outlined.MoreHoriz, "Filter chats", tint = Palette.textSecondary)
                        }
                        GlassMenu(filtering, { filtering = false }) {
                            GlassMenuItem("Mark all as read", { read(chats); filtering = false }, icon = Icons.Outlined.DoneAll)
                            HorizontalDivider(color = Palette.hairline)
                            Text("Filter chats", Modifier.padding(start = 20.dp, top = 10.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
                            ChatFilter.entries.forEach { option ->
                                GlassMenuItem(option.label, { filter = option; filtering = false }, selected = filter == option)
                            }
                        }
                    }
                }
            }
            if (results.isEmpty()) item {
                if (search.isBlank() && filter == ChatFilter.ALL) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("No conversations yet", style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
                        Text("Choose a buddy to get started.", style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textSecondary)
                        Spacer(Modifier.height(2.dp))
                        GlassButton(onClick = { focus.clearFocus(); composing = true },
                            modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(Icons.Outlined.EditNote, null, Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("New chat", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Text(if (search.isNotEmpty()) "No chats match your search" else "No chats in this filter",
                        Modifier.padding(vertical = 20.dp), color = Palette.textSecondary)
                }
                if (filter != ChatFilter.ALL) TextButton({ filter = ChatFilter.ALL }) { Text("Show all chats") }
            }
            items(results, key = { it.first.id }) { (row, excerpt) ->
                val saved = messages[row.id].orEmpty()
                val unread = row.id != ai.threadId && saved.lastOrNull { !it.note }?.message?.fromUser == false &&
                    (incoming[row.id] ?: 0) > (seen[row.id] as? Int ?: 0)
                val time = row.thread?.takeIf { saved.isNotEmpty() }?.let { age(it.updatedAt) }
                val active = row.id == ai.threadId
                val color = row.members.firstOrNull()?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY
                Row(Modifier.fillMaxWidth().animateItem().clip(RoundedCornerShape(16.dp))
                    .background(if (active) Color(color.hex).copy(alpha = .19f) else Color.Transparent)
                    .semantics { selected = active }.pressSquish()
                    .combinedClickable(onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); open(row) },
                        onLongClickLabel = "Chat options", onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu(row) })
                    .padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.buddy != null) {
                        dev.watchtracker.ui.atom.Atom(size = 34.dp, color = color,
                            expression = faceFor(row.buddy, BuddyActivity.REST).first, appear = false, animated = false)
                    } else GroupAvatar(row.members, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(excerpt ?: time ?: row.buddy?.role ?: row.thread?.goal?.objective.orEmpty(),
                                Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall,
                                color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (filter != ChatFilter.CONVERSATIONS && row.hasCheckIns && excerpt == null) {
                                Row(Modifier.clip(CircleShape).background(Palette.surfaceHigh).padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = Palette.textSecondary)
                                    Text("Check-in", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                                }
                            }
                        }
                    }
                    if (active) Icon(Icons.Outlined.Check, "Selected", Modifier.size(17.dp), tint = Palette.textPrimary)
                    else if (row.pinned) Icon(Icons.Outlined.PushPin, "Pinned", Modifier.size(16.dp), tint = Palette.textMuted)
                    if (unread) Box(Modifier.padding(start = 5.dp).size(8.dp).background(Color(0xFFF44982), CircleShape).semantics { contentDescription = "Unread" })
                }
            }
        }
        settings?.let { SidebarLink(Icons.Outlined.Settings, "Settings", arrow = true) { close(); it() } }
    }
    if (routines) {
        CheckInSheet(ai.buddies, ai.consent, ai.thread?.buddyIds?.singleOrNull() ?: ai.threadId.removePrefix("dm_"), actions::saveBuddy,
            persistSort = !preview, close = { routines = false })
    }
    if (composing) {
        fun dismiss() { composing = false }
        OpenHealthBottomSheet(onDismissRequest = { dismiss() }, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.background) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Choose a chat", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    GlassIconButton({ dismiss() }) { Icon(Icons.Outlined.Close, "Close", tint = Palette.textSecondary) }
                }
                SidebarLink(Icons.Outlined.PersonAdd, "New buddy") { dismiss(); newBuddy() }
                SidebarLink(Icons.Outlined.GroupAdd, "New group") { dismiss(); newGroup() }
                ai.overheard?.let { fact ->
                    Text("Overheard", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(fact, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                chats.forEach { row ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        dismiss(); open(row)
                    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (row.buddy != null) BuddyAvatar(row.buddy, 38.dp) else GroupAvatar(row.members, 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            val detail = ai.previews[row.id]?.ifBlank { null } ?: row.buddy?.role ?: row.thread?.goal?.objective.orEmpty()
                            Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarLink(icon: ImageVector?, label: String, arrow: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).pressSquish().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon == null) {
            dev.watchtracker.ui.atom.Atom(size = 23.dp, appear = false, animated = false)
        } else Icon(icon, null, Modifier.size(21.dp), tint = Palette.textPrimary)
        Spacer(Modifier.width(14.dp))
        Text(label, Modifier.weight(1f), color = Palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (arrow) Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
    }
}
