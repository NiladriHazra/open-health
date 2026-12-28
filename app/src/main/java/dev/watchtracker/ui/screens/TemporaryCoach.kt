package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import dev.watchtracker.domain.ATOM_VISUAL_GUIDE
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.AiGatewayClient.Turn
import dev.watchtracker.ui.buddies.LocalBuddyMotion
import dev.watchtracker.ui.components.ReplyGlyph
import dev.watchtracker.ui.components.ReplyGlyphPlayback
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** A separate composition owns every turn. No saved state, agent tools, or chat store. */
@Composable
internal fun TemporaryCoach(client: AiGatewayClient?, buddyName: String, buddy: dev.watchtracker.domain.buddy.Buddy?, tint: Color, close: () -> Unit) {
    key(client, buddyName) {
        val scope = rememberCoroutineScope()
        val focus = LocalFocusManager.current
        val turns = remember { mutableStateListOf<Turn>() }
        var dictating by remember { mutableStateOf(false) }
        var recordingKey by remember { mutableIntStateOf(0) }
        val draftState = remember { mutableStateOf("") }
        var draft by draftState
        val hasDraft by remember { derivedStateOf { draft.isNotEmpty() } }
        val hasText by remember { derivedStateOf { draft.isNotBlank() } }
        var typing by remember { mutableStateOf(false) }
        var partial by remember { mutableStateOf("") }
        var job by remember { mutableStateOf<Job?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var menu by remember { mutableStateOf(false) }
        var info by remember { mutableStateOf(false) }
        var confirmClear by remember { mutableStateOf(false) }
        val history = remember { LazyListState() }
        val available = client?.isConfigured == true
        val thinking = job != null
        val playback = remember(job) { ReplyGlyphPlayback() }
        val allowed = chatMotionAllowed(typing, hasDraft, dictating, covered = menu || info || confirmClear)
        val motion = chatWindowMotion(allowed, playback)
        val name = buddyName.ifBlank { "Atom" }
        val surface = if (Palette.isDark) Color(0xFF232630) else Color.White.copy(.88f)
        val sky = if (Palette.isDark) listOf(Color(0xFF141823), Color(0xFF101219), Color(0xFF1A1D26))
            else listOf(Color(0xFFF8F9FC), Color(0xFFF0F2FA), Color(0xFFF8F9FC))

        fun clear() {
            recordingKey++
            job?.cancel()
            job = null
            turns.clear()
            partial = ""
            draft = ""
            error = null
        }
        fun leave() {
            focus.clearFocus()
            clear()
            close()
        }
        fun stop() {
            job?.cancel()
            job = null
            if (partial.isNotBlank()) turns.add(Turn(false, partial))
            else if (turns.lastOrNull()?.fromUser == true) draft = turns.removeAt(turns.lastIndex).text
            partial = ""
        }
        fun send() {
            val prompt = draft.trim()
            if (client == null || !available || prompt.isEmpty() || job != null) return
            turns.add(Turn(true, prompt))
            draft = ""
            error = null
            focus.clearFocus()
            val system = "You are a health and fitness coach in a temporary conversation. Your display name is " +
                name.take(64).replace('\n', ' ') + ". Use only what the user shares in this chat. " +
                "You have no personal records, saved memory or tools. Never claim to log, schedule or change anything. " +
                buddy?.personality?.prompt(includeCustom = false).orEmpty() + ATOM_VISUAL_GUIDE
            job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    client.stream(system, turns.toList()).collect { ensureActive(); partial += it }
                    if (partial.isBlank()) error = "No reply arrived. Send again to retry."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    ensureActive()
                    error = "The reply was interrupted. Check your connection and try again."
                }
                // Cancellation skips this block, so an old stream cannot repopulate a cleared session.
                if (partial.isNotBlank()) turns.add(Turn(false, partial))
                else draft = turns.removeAt(turns.lastIndex).text
                partial = ""
                job = null
            }
            job?.start()
        }

        DisposableEffect(Unit) { onDispose { clear() } }
        BackHandler { leave() }
        LaunchedEffect(turns.size, thinking) {
            if (turns.isNotEmpty()) history.scrollToItem(0)
        }
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(sky)).buddySky(tint, Palette.isDark, turns.isEmpty())
                .pointerInput(focus) { detectTapGestures { focus.clearFocus() } }
                .statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    GhostAction(Icons.AutoMirrored.Filled.Sort, "Ghost mode options") { menu = true }
                    GlassMenu(menu, { menu = false }) {
                        GlassMenuItem("About ghost mode", { menu = false; info = true })
                        GlassMenuItem("Clear chat", { menu = false; confirmClear = true }, enabled = turns.isNotEmpty() || hasDraft)
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (turns.isNotEmpty()) Text("Ghost mode", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                }
                GhostAction(Icons.Outlined.ChatBubbleOutline, "Return to saved chat") { leave() }
                Spacer(Modifier.width(10.dp))
                GhostAction(Icons.Outlined.Close, "Close ghost mode") { leave() }
            }
            if (turns.isEmpty()) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(30.dp))
                    CompositionLocalProvider(LocalBuddyMotion provides motion) {
                        dev.watchtracker.ui.buddies.BuddyAvatar(buddy, 100.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Ghost mode", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text("This chat clears when you leave.\nMessages go to the AI provider.",
                        Modifier.padding(top = 4.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                        color = Palette.textSecondary, lineHeight = 21.sp)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostPrompt(Icons.Outlined.CalendarMonth, "Check in with me", "Reflect on how you feel", surface, tint) {
                        draft = "Help me check in with how I’m feeling today. Ask me one question at a time."
                    }
                    GhostPrompt(Icons.Outlined.Assignment, "Create a plan", "Build a routine together", surface, tint) {
                        draft = "Help me plan a routine. Start by asking about my goals and schedule."
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = history, reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom)) {
                    if (thinking) item(key = "reply") {
                        CompositionLocalProvider(LocalBuddyMotion provides motion) {
                            if (partial.isBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("$name is replying", color = Palette.textSecondary)
                                Spacer(Modifier.width(8.dp))
                                ReplyGlyph(tint, stage = 0, writing = false, animate = motion, playback = playback)
                            } else AgentMarkdown(partial, true, tint)
                        }
                    }
                    items(turns.size) { index ->
                        val turn = turns[turns.lastIndex - index]
                        if (turn.fromUser) Box(Modifier.fillMaxWidth().padding(start = 40.dp), contentAlignment = Alignment.CenterEnd) {
                            UserMessage(turn.text, tint)
                        } else AgentMarkdown(turn.text, false, tint)
                    }
                }
            }
            (error ?: if (!available) "AI replies aren’t available here." else null)?.let {
                Text(it, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            val card = RoundedCornerShape(26.dp)
            Column(Modifier.fillMaxWidth().shadow(12.dp, card, ambientColor = Color.Black.copy(.1f),
                spotColor = Color.Black.copy(.1f)).background(surface).padding(horizontal = 12.dp, vertical = 10.dp)) {
                GhostEditor(draftState, name, thinking, { typing = it }) { error = null }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (!dictating) GlassCapsule({ info = true }, minHeight = 40.dp, gap = 6.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = Palette.textSecondary)
                        Text("Temporary", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.weight(1f))
                    if (!thinking && available) key(recordingKey) {
                        VoiceDraft(tint, { dictating = it }) { draft = voiceDraft(draft, it) }
                    }
                    val enabled = thinking || (available && hasText)
                    if (!dictating) IconButton({ if (thinking) stop() else send() }, Modifier.size(42.dp)
                        .background(Palette.textPrimary.copy(alpha = if (enabled) 1f else .44f), CircleShape), enabled = enabled) {
                        Icon(if (thinking) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward,
                            if (thinking) "Stop reply" else "Send", tint = Palette.background)
                    }
                }
            }
        }
        if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("Ghost mode") },
            text = { Text("This conversation stays out of your saved chats. Sending a message shares this chat with the AI provider, whose own retention policy applies. $name can’t read your health records, save memories or run actions here.") },
            confirmButton = { TextButton({ info = false }) { Text("Got it") } })
        if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear this chat?") },
            text = { Text("Your messages and any draft will disappear from this session.") },
            confirmButton = { TextButton({ clear(); confirmClear = false }, destructive = true) { Text("Clear") } },
            dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
    }
}

@Composable
private fun GhostEditor(
    state: MutableState<String>,
    name: String,
    readOnly: Boolean,
    onFocus: (Boolean) -> Unit,
    onEdit: () -> Unit,
) {
    BasicTextField(
        state.value, { state.value = it; onEdit() },
        Modifier.fillMaxWidth().graphicsLayer().onFocusChanged { onFocus(it.isFocused) }.padding(6.dp),
        readOnly = readOnly, maxLines = 5, cursorBrush = SolidColor(Palette.accent),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
        decorationBox = { field ->
            if (state.value.isEmpty()) Text("Ask $name anything", color = Palette.textMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            field()
        },
    )
}

@Composable
private fun GhostAction(icon: ImageVector, label: String, click: () -> Unit) =
    GlassIconButton(click, size = 46.dp) { Icon(icon, label, Modifier.size(22.dp)) }

@Composable
private fun GhostPrompt(icon: ImageVector, title: String, detail: String, surface: Color, tint: Color, click: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(.08f), spotColor = Color.Black.copy(.08f))
        .background(surface).clickable(onClick = click).pressSquish().padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(32.dp), tint = tint)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}
