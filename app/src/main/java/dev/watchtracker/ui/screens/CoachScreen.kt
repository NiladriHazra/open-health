package dev.watchtracker.ui.screens

import androidx.compose.ui.layout.layout
import androidx.compose.material3.minimumInteractiveComponentSize
import dev.watchtracker.ui.components.LocalGlassBackdrop
import dev.watchtracker.ui.components.LocalPageBackdrop
import dev.watchtracker.ui.components.ReplyGlyph
import dev.watchtracker.ui.components.ReplyGlyphPlayback
import dev.watchtracker.ui.buddies.LocalBuddyMotion
import dev.watchtracker.ui.components.recordGlassBackdrop
import dev.watchtracker.ui.components.rememberGlassBackdrop
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.failedDraft
import androidx.compose.runtime.derivedStateOf
import dev.watchtracker.ui.buddies.behindDrawer
import dev.watchtracker.ui.buddies.buddyDrawerSwipe
import dev.watchtracker.ui.buddies.threadName
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiState
import dev.watchtracker.ChatMessage
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.frostedGlass
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

/** Agent-panel tokens, matched to the Klipeo agent UI, in light and dark. */
private object Agent {
    val ground get() = Palette.background
    val composer get() = if (Palette.isDark) Color(0xFF202227) else Color.White
    val line get() = Palette.ink.copy(alpha = 0.08f)
    val lineStrong get() = Palette.ink.copy(alpha = 0.16f)
    /** Primary button fill and its icon colour (inverted per mode). */
    val light get() = if (Palette.isDark) Color(0xFFF5F5F5) else Color(0xFF111318)
    val dark get() = if (Palette.isDark) Color(0xFF0A0A0A) else Color.White
    val accent get() = if (Palette.isDark) Color(0xFFBAE6FD) else Color(0xFF1F6FD6)
    val easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
}

private val body get() = TextStyle(fontFamily = Body, fontSize = 16.sp, lineHeight = 25.sp, letterSpacing = 0.1.sp)

@Composable
fun CoachScreen(
    ai: AiState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onConsent: () -> Unit,
    onSaveKey: (String) -> Unit,
    onOpened: () -> Unit,
    onClose: () -> Unit = {},
    buddyActions: dev.watchtracker.ui.buddies.BuddyActions? = null,
    overview: dev.watchtracker.UiState? = null,
    ghostClient: dev.watchtracker.data.AiGatewayClient? = null,
    sendFile: ((String, String, CoachAttachment, (String?) -> Unit) -> Unit)? = null,
    settings: (() -> Unit)? = null,
    records: (() -> Unit)? = null,
    intelligence: (() -> Unit)? = null,
    previewSetup: Boolean? = null,
    initialHistoryOpen: Boolean = false,
    initialAttachmentsOpen: Boolean = false,
    compactStart: Int? = null,
    onExpand: () -> Unit = {},
) {
    val context = LocalContext.current
    val showFollowUps = rememberAtomFollowUps()
    val acceptsFiles = ai.ready && ai.thread?.isGroup != true && sendFile != null
    val files: CoachFileSession = androidx.lifecycle.viewmodel.compose.viewModel()
    val current = remember(files, ai.threadId, overview?.account?.sub, ai.ready) {
        files.draft(overview?.account?.sub, ai.threadId)
    }
    var draft by current.text
    // Observe transitions here. Only the editor needs the string on every keystroke.
    val emptyDraft by remember(current) { derivedStateOf { draft.isEmpty() } }
    val blankDraft by remember(current) { derivedStateOf { draft.isBlank() } }
    val prepared = current.file.takeIf { acceptsFiles }
    val loadingFile = current.loading
    val issue = current.issue
    val pick = rememberCoachPicker(files, current)
    val pickFile = pick.takeIf { acceptsFiles && !loadingFile && !ai.replying }
    LaunchedEffect(ai.consent, ai.threadId, ai.chat.isEmpty()) {
        if (!ai.consent) files.clearSession()
        else if (ai.chat.isEmpty()) files.sent.forget(ai.threadId)
    }
    var typing by remember(ai.threadId) { mutableStateOf(false) }
    val dictating = remember(current, ai.threadName(ai.thread)) { mutableStateOf(false) }
    val attachmentsOpen = remember(current) { mutableStateOf(initialAttachmentsOpen) }
    val initialHistory = LocalHistoryPage.current
    var conversations by remember { mutableStateOf(initialHistory != null) }
    var filesOpen by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(initialHistoryOpen) }
    var detailsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingBuddy by rememberSaveable { mutableStateOf(false) }
    var creatingGroup by rememberSaveable { mutableStateOf(false) }
    var editingGoal by rememberSaveable { mutableStateOf(false) }
    val thread = ai.thread
    val soloBuddy = ai.buddy(thread?.buddyIds?.singleOrNull()?.takeIf { thread.goal == null })
    val drawer = dev.watchtracker.ui.buddies.rememberBuddyDrawerState(historyOpen) { historyOpen = it }
    val drawerVisible by remember(drawer) { derivedStateOf { drawer.dragging || drawer.progress > 0f } }

    val pageBackdrop = LocalPageBackdrop.current
    val introPrefs = remember(context) { context.getSharedPreferences("atom_intelligence", 0) }
    var showSetup by rememberSaveable {
        mutableStateOf(previewSetup ?: (!ai.interviewDone && ai.chat.isEmpty() && !introPrefs.getBoolean("personaChosen", false)))
    }
    if (compactStart == null && showSetup && ai.ready && soloBuddy?.id == dev.watchtracker.domain.buddy.Buddies.ATOM && buddyActions != null) {
        Box(Modifier.fillMaxSize().recordGlassBackdrop(pageBackdrop)) {
            dev.watchtracker.ui.buddies.BuddyPersonalitySetup(soloBuddy, buddyActions,
                initialPage = if (previewSetup == true) 2 else 0) { example ->
                if (example != null && draft.isBlank() && prepared == null) draft = example
                if (previewSetup == null) introPrefs.edit().putBoolean("personaChosen", true).apply()
                showSetup = false
            }
        }
        return
    }
    // Keep the first chat open for starter questions. Existing threads can receive a daily check-in.
    LaunchedEffect(ai.consent, ai.configured) { if (compactStart == null && ai.chat.isNotEmpty()) onOpened() }
    var temporary by remember(ai.threadId) { mutableStateOf(false) }
    var ghostHintHidden by rememberSaveable {
        mutableStateOf(previewSetup == null && introPrefs.getBoolean("ghostHintHidden", false))
    }
    fun hideGhostHint() {
        ghostHintHidden = true
        if (previewSetup == null) introPrefs.edit().putBoolean("ghostHintHidden", true).apply()
    }
    fun ghostMode() {
        hideGhostHint()
        temporary = true
    }
    val activeBuddy = soloBuddy ?: ai.buddy(thread?.buddyIds?.firstOrNull() ?: dev.watchtracker.domain.buddy.Buddies.ATOM)
    val hue by animateColorAsState(Color((activeBuddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY).hex), tween(380), label = "Buddy color")
    if (temporary && ai.ready) {
        Box(Modifier.fillMaxSize().recordGlassBackdrop(pageBackdrop)) {
            TemporaryCoach(ghostClient, ai.threadName(thread), activeBuddy, hue) { temporary = false }
        }
        return
    }
    val correct: ((Set<ReplyProblem>, String) -> Unit)? =
        if (!loadingFile && !ai.replying) ({ reasons, note -> draft = correctionDraft(draft, reasons, note) }) else null
    val restore = ai.chat.failedDraft()?.takeIf {
        emptyDraft && !loadingFile && prepared == null && current.homeSummary == null && !ai.replying
    }?.let { text -> { draft = text } }
    val retry = ai.chat.failedDraft()?.takeIf { text ->
        restore != null && !ai.interviewDone && thread?.isGroup != true &&
            activeBuddy?.id == dev.watchtracker.domain.buddy.Buddies.ATOM &&
            dev.watchtracker.data.agent.chatRoute(text, interviewDone = false, atom = true) ==
                dev.watchtracker.data.agent.ChatRoute.INTERVIEW
    }?.let { text -> { onSend(text) } }
    val editor: @Composable () -> Unit = {
        val focus = androidx.compose.ui.platform.LocalFocusManager.current
        Composer(
            threadId = ai.threadId, tint = hue, draftState = current.text,
            empty = emptyDraft, hasText = !blankDraft,
            attachmentsOpen = attachmentsOpen, dictationState = dictating,
            replying = ai.replying,
            onSend = {
                if (prepared != null && sendFile != null) {
                    val outgoing = draft
                    val visible = if (previewSetup != null) outgoing.ifBlank { "Review attachment" }
                        else prepared.label + "\n" + outgoing.trim().ifBlank { "Summarize the important details in this file." }
                    val finish = current.beginSend(files.sent, ai.threadId, ai.chat.count { !it.isError }, visible)
                    sendFile(ai.threadId, outgoing, prepared, finish)
                } else {
                    onSend(questionWithContext(draft, current.homeSummary.takeIf { acceptsFiles }))
                    current.reset()
                }
                focus.clearFocus()
            },
            media = current.takeIf { acceptsFiles },
            onTyping = { typing = it },
            onStop = onStop,
            hasFile = prepared != null || (acceptsFiles && current.homeSummary != null), preparing = loadingFile, pickFile = pickFile,
            name = ai.threadName(thread),
            group = thread?.isGroup == true,
            snapshot = remember(overview?.selectedDate, overview?.days) { overview?.let(::homeContext) },
            compact = compactStart != null,
        )
    }
    val history: @Composable () -> Unit = {
        if (conversations && buddyActions != null) {
            ConversationHistory(ai, hue, buddyActions, settings,
                onDelete = { id -> files.forget(id); buddyActions.deleteThread(id) },
                opened = { conversations = false; if (compactStart != null) onExpand() },
                dismiss = { conversations = false })
        }
    }
    val allowed = chatMotionAllowed(
        focused = typing, hasDraft = !emptyDraft, dictating = dictating.value,
        hasAttachment = prepared != null || loadingFile || current.homeSummary != null,
        covered = attachmentsOpen.value || current.feedback != null || historyOpen || drawerVisible ||
            conversations || filesOpen || detailsFor != null || creatingBuddy || creatingGroup || editingGoal,
    )
    val playback = remember(ai.threadId, ai.chat.size, ai.replying) { ReplyGlyphPlayback() }
    if (compactStart != null && ai.ready) {
        androidx.compose.runtime.CompositionLocalProvider(LocalBuddyMotion provides allowed) {
            CompactCoach(ai, overview, activeBuddy, hue, compactStart,
                playback = playback,
                suggest = !typing && blankDraft && prepared == null && !loadingFile && current.homeSummary == null,
                chatDraft = current, photos = files.sent, correct = correct, restore = restore,
                history = if (buddyActions != null) ({ conversations = true }) else null,
                pick = { draft = it }, expand = onExpand, dismiss = onClose, composer = editor)
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalBuddyMotion provides false) { history() }
        return
    }
    val motion = chatWindowMotion(allowed, playback, ai.chat.lastOrNull())
    val welcome = ai.chat.isEmpty() && thread?.isGroup != true && ai.ready
    var composerHeight by remember { mutableIntStateOf(0) }
    var headerHeight by remember(welcome) { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val ground = Agent.ground
    // A dark "desk" under the chat, only seen around its edges while it recedes for the sidebar.
    // Let the IME consume just the inset above the navigation bar throughout its animation.
    Box(
        Modifier.fillMaxSize()
            .drawBehind {
                val progress = if (buddyActions == null) 0f else drawer.progress
                drawRect(if (progress == 0f) ground else lerp(ground, Color(0xFF0E0F12), progress))
            }
            .navigationBarsPadding()
            .imePadding()
            .then(if (buddyActions != null) Modifier.buddyDrawerSwipe(drawer) else Modifier),
    ) {
        // The chat itself, which recedes and blurs while the sidebar is open.
        Box(Modifier.fillMaxSize().background(Agent.ground).then(if (buddyActions != null) Modifier.behindDrawer(drawer) else Modifier)) {
            val listState = rememberLazyListState()
            val composerBackdrop = pageBackdrop ?: rememberGlassBackdrop(ai.consent && ai.configured)
            // Include the opaque chat canvas in the sample. A transparent area below the
            // last message otherwise becomes charcoal under refraction in light mode.
            androidx.compose.runtime.CompositionLocalProvider(LocalBuddyMotion provides motion) {
                Box(Modifier.fillMaxSize().recordGlassBackdrop(composerBackdrop).background(Agent.ground)) {
                    Box(Modifier.fillMaxSize().buddySky(hue, Palette.isDark, welcome))
                    LaunchedEffect(ai.threadId, ai.chat.size) {
                        if (ai.chat.isNotEmpty()) {
                            val lastItem = ai.chat.lastIndex + if (thread?.goal != null && buddyActions != null) 1 else 0
                            if (motion) listState.animateScrollToItem(lastItem) else listState.scrollToItem(lastItem)
                        }
                    }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 16.dp,
                            top = if (headerHeight == 0) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 92.dp
                                else with(density) { headerHeight.toDp() } + 8.dp,
                            // Messages scroll under the floating composer.
                            bottom = with(density) { composerHeight.toDp() } + 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp,
                            if (welcome) Alignment.CenterVertically else Alignment.Top),
                    ) {
                        thread?.goal?.let { goal -> if (buddyActions != null) item(key = "goal") { dev.watchtracker.ui.buddies.GoalCard(goal, buddyActions, onEdit = { editingGoal = true }) } }
                        when {
                            !ai.consent -> item { ConsentCard(onConsent) }
                            !ai.configured -> item { KeyCard(onSaveKey) }
                            welcome -> item {
                                BuddyWelcome(ai.threadName(thread), overview?.profile?.name.orEmpty().trim().substringBefore(" "), activeBuddy) {
                                    detailsFor = ai.threadId
                                }
                            }
                            else -> itemsIndexed(ai.chat, key = { i, _ -> i }) { i, message ->
                                val streaming = ai.replying && i == ai.chat.lastIndex
                                Appear {
                                    Column {
                                        val author = ai.buddy(message.author) ?: soloBuddy ?: ai.buddy(dev.watchtracker.domain.buddy.Buddies.ATOM)
                                        // Name the speaker whenever it isn't this thread's own buddy (groups, buddy-to-buddy).
                                        val named = message.author != null && message.author != soloBuddy?.id
                                        if (message.note) NoteLine(message.text, author)
                                        else if (message.fromUser) {
                                            val photos = if (acceptsFiles) files.sent.lookup(ai.threadId, i, message.text) else emptyList()
                                            if (photos.isNotEmpty()) SentPhotos(photos)
                                            val caption = if (photos.isNotEmpty() && previewSetup == null) {
                                                message.text.substringAfter('\n').takeUnless { it == "Summarize the important details in this file." }
                                            } else message.text
                                            if (caption != null) UserMessage(caption, hue)
                                        }
                                        else key(ai.threadId) {
                                            CoachMessage(current, message, streaming, showAtom = i == ai.chat.lastIndex || named,
                                                playback = playback,
                                                buddy = author, named = named, correct = correct.takeIf { i == ai.chat.lastIndex },
                                                restore = restore.takeIf { i == ai.chat.lastIndex },
                                                retry = retry.takeIf { i == ai.chat.lastIndex },
                                                minutes = if (i == ai.chat.lastIndex && thread?.isGroup != true) {
                                                    ai.chat.getOrNull(i - 1)?.takeIf { it.fromUser }?.let { fullBodyMinutes(it.text) }
                                                } else null,
                                                recovery = overview?.selectedDay?.recovery,
                                                receipts = { ReplyReceipts(message.actions, ai, author, buddyActions, hue) })
                                        }
                                        if (!message.fromUser && i == ai.chat.lastIndex && !message.isError && !ai.replying) {
                                            if (showFollowUps && message.quickReplies.isNotEmpty() && !typing &&
                                                blankDraft && prepared == null && current.homeSummary == null && !loadingFile) {
                                                QuickReplies(message.quickReplies) { draft = it }
                                            }
                                            if (!ghostHintHidden && !ai.interviewDone && ai.chat.size == 1 &&
                                                soloBuddy?.id == dev.watchtracker.domain.buddy.Buddies.ATOM && !typing &&
                                                emptyDraft && prepared == null && current.homeSummary == null && !loadingFile
                                            ) GhostShortcut(::ghostMode, ::hideGhostHint)
                                            if (!ai.interviewDone && message.steps.isNotEmpty() && message.quickReplies.isNotEmpty() &&
                                                activeBuddy?.id == dev.watchtracker.domain.buddy.Buddies.ATOM && thread?.isGroup != true &&
                                                !typing && emptyDraft && prepared == null && current.homeSummary == null && !loadingFile
                                            ) ExpandedStepsPrompt()
                                        }
                                    }
                                }
                            }
                        }
                        // Next steps follow the reply in the conversation, so they never cover it.
                        val last = ai.chat.lastOrNull()
                        if (!welcome && showFollowUps && last != null && !last.fromUser && !last.isError && !last.note &&
                            last.quickReplies.isEmpty() && !ai.replying && !typing && emptyDraft && prepared == null &&
                            current.homeSummary == null && !loadingFile && issue == null
                        ) item(key = "next") {
                            Box(Modifier.layout { measurable, constraints ->
                                // The row runs to both screen edges, past the list's own margins.
                                val start = 20.dp.roundToPx()
                                val wide = constraints.maxWidth + start + 16.dp.roundToPx()
                                val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
                                layout(constraints.maxWidth, placeable.height) { placeable.place(-start, 0) }
                            }) {
                                BuddyStarters(overview, soloBuddy, hue, ai.chat.lastOrNull { it.fromUser }?.text, offerToday = false) { draft = it }
                            }
                        }
                    }
                }
            }

            if (ai.consent && ai.configured) {
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { composerHeight = it.height },
                ) {
                    if (!typing && welcome && emptyDraft && prepared == null && current.homeSummary == null && !loadingFile && issue == null) {
                        key(ai.threadId, ai.chat.size) {
                            BuddyStarters(overview, soloBuddy, hue, ai.chat.lastOrNull { it.fromUser }?.text,
                                offerToday = showFollowUps) { draft = it }
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 8.dp)) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides composerBackdrop) { editor() }
                    }
                }
            }
            // Once the goal card scrolls away, the goal stays pinned under the header.
            val goal = thread?.goal
            if (goal != null && buddyActions != null) {
                val pinned by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
                androidx.compose.animation.AnimatedVisibility(
                    pinned,
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 92.dp, start = 24.dp, end = 24.dp).zIndex(2f),
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it / 2 } + androidx.compose.animation.scaleIn(initialScale = 0.92f),
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { -it / 2 } + androidx.compose.animation.scaleOut(targetScale = 0.92f),
                ) { dev.watchtracker.ui.buddies.GoalBar(goal, buddyActions, onEdit = { editingGoal = true }) }
            }
            if (welcome) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=16.dp,vertical=10.dp),
                    horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    HeaderIcon(Icons.AutoMirrored.Filled.Sort,"Buddies") { historyOpen = true }
                    Spacer(Modifier.weight(1f))
                    ChatActions(::ghostMode, onClose)
                }
            } else TopBar(
                listState = listState, modifier = Modifier.onSizeChanged { headerHeight = it.height },
                ghost = if (ai.ready && !ai.replying) ::ghostMode else null,
                title = ai.threadName(thread),
                thinking = ai.replying,
                onMenu = { historyOpen = true },
                onClose = onClose,
                avatar = {
                    val last = ai.chat.lastOrNull()?.takeIf { !it.fromUser }
                    androidx.compose.runtime.CompositionLocalProvider(LocalBuddyMotion provides motion) {
                        dev.watchtracker.ui.buddies.ThreadAvatar(ai, thread, 34.dp,
                            activity = last?.let { dev.watchtracker.ui.buddies.activityOf(it, ai.replying) }
                                ?: if (ai.replying) dev.watchtracker.ui.buddies.BuddyActivity.THINKING else null)
                    }
                },
                onTitle = { detailsFor = ai.threadId },
            )
        }
        if (buddyActions != null) androidx.compose.runtime.CompositionLocalProvider(LocalBuddyMotion provides false) {
            val actions = remember(buddyActions, files, ai.threads) {
                object : dev.watchtracker.ui.buddies.BuddyActions by buddyActions {
                    override fun deleteThread(id: String) {
                        files.forget(id)
                        buddyActions.deleteThread(id)
                    }

                    override fun deleteBuddy(id: String) {
                        ai.threads.filter { !it.isGroup && it.buddyIds == listOf(id) }.forEach { files.forget(it.id) }
                        files.forget("dm_$id")
                        buddyActions.deleteBuddy(id)
                    }
                }
            }
            dev.watchtracker.ui.buddies.BuddyDrawer(drawer, onOpenChange = { historyOpen = it }) {
                dev.watchtracker.ui.buddies.BuddySidebar(
                    ai, actions,
                    onClose = { historyOpen = false },
                    onNewBuddy = { historyOpen = false; creatingBuddy = true },
                    onNewGroup = { historyOpen = false; creatingGroup = true },
                    onDetails = { detailsFor = it },
                    onSettings = settings, onRecords = records, onIntelligence = intelligence,
                    onFiles = { historyOpen = false; filesOpen = true },
                    onHistory = { historyOpen = false; conversations = true },
                )
            }
            history()
            if (filesOpen) key(overview?.account?.sub) {
                AtomFiles(hue, sampleFiles = if (isAtomPreview()) LocalPreviewFiles.current.orEmpty().toList() else null) {
                    filesOpen = false
                }
            }
            detailsFor?.let { id -> dev.watchtracker.ui.buddies.BuddyDetailsSheet(ai, id, actions, onEditGoal = { editingGoal = true }) { detailsFor = null } }
            if (creatingBuddy) dev.watchtracker.ui.buddies.CreateBuddyFlow(buddyActions, onDismiss = { creatingBuddy = false }) { id -> creatingBuddy = false; buddyActions.openBuddy(id) }
            if (creatingGroup) dev.watchtracker.ui.buddies.CreateGroupFlow(ai, buddyActions) { creatingGroup = false }
            if (editingGoal && thread?.isGroup == true) dev.watchtracker.ui.buddies.CreateGroupFlow(ai, buddyActions, onDismiss = { editingGoal = false }, editing = thread)
        } else {
            ChatDrawer(
                open = historyOpen,
                conversations = ai.conversations,
                currentId = ai.conversationId,
                onOpen = onOpenChat,
                onDelete = { id -> files.forget(id); onDeleteChat(id) },
                onNew = onNewChat,
                onDismiss = { historyOpen = false },
            )
        }
    }
}

/** Let the buddy sky show through until messages actually move under the header. */
@Composable
private fun TopBar(
    listState: LazyListState,
    modifier: Modifier,
    ghost: (() -> Unit)?,
    title: String,
    thinking: Boolean,
    onMenu: () -> Unit,
    onClose: () -> Unit,
    avatar: (@Composable () -> Unit)? = null,
    onTitle: (() -> Unit)? = null,
) {
    val ground = Agent.ground
    Box(
        modifier.fillMaxWidth()
            .drawWithCache {
                val travel = 38.dp.toPx()
                val fade = Brush.verticalGradient(
                    0f to ground, .80f to ground, .91f to ground.copy(alpha = .72f), 1f to ground.copy(alpha = 0f),
                )
                onDrawBehind {
                    val depth = if (listState.firstVisibleItemIndex > 0) 1f
                        else (listState.firstVisibleItemScrollOffset / travel).coerceIn(0f, 1f)
                    if (depth > 0f) drawRect(fade, alpha = depth)
                }
            }
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Box(Modifier.align(Alignment.CenterStart)) { HeaderIcon(Icons.AutoMirrored.Filled.Sort, "Buddies", onMenu) }
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = if (ghost == null) 52.dp else 98.dp)
                .clip(RoundedCornerShape(18.dp)).then(if (onTitle != null) Modifier.clickable(role = Role.Button, onClickLabel = "Details", onClick = onTitle) else Modifier).padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (avatar != null) avatar() else Atom(
                size = 34.dp,
                expression = if (thinking) AtomExpression.THINKING else AtomExpression.HAPPY,
                motion = if (thinking) AtomMotion.TYPING else AtomMotion.IDLE,
                appear = false,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                title,
                Modifier
                    .widthIn(max = 118.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Palette.surface)
                    .hairline(RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelLarge,
                color = Palette.textPrimary,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        if (ghost == null) Box(Modifier.align(Alignment.CenterEnd)) { HeaderIcon(Icons.Outlined.Close, "Close", onClose) }
        else ChatActions(ghost, onClose, Modifier.align(Alignment.CenterEnd))
    }
}

/** Ghost mode and close, sharing one capsule like every other page's header. */
@Composable
private fun ChatActions(ghost: () -> Unit, close: () -> Unit, modifier: Modifier = Modifier) =
    dev.watchtracker.ui.components.ActionPair(modifier) {
        dev.watchtracker.ui.components.PairAction("Ghost mode", ghost) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(20.dp), tint = Palette.textPrimary)
        }
        dev.watchtracker.ui.components.PairAction("Close", close) {
            Icon(Icons.Outlined.Close, null, Modifier.size(20.dp), tint = Palette.textPrimary)
        }
    }

/** Past chats in a panel that slides in from the left over a dimmed chat. */
@Composable
private fun ChatSidebar(
    open: Boolean,
    conversations: List<dev.watchtracker.data.Conversation>,
    currentId: String?,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.animation.AnimatedVisibility(open, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onDismiss))
    }
    androidx.compose.animation.AnimatedVisibility(
        open,
        enter = androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 500f)) { -it },
        exit = androidx.compose.animation.slideOutHorizontally(tween(200)) { -it },
    ) {
        androidx.activity.compose.BackHandler(onBack = onDismiss)
        Column(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp))
                .background(Palette.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Chats", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
                HeaderIcon(Icons.Outlined.Edit, "New chat") { onNew(); onDismiss() }
            }
            Spacer(Modifier.height(10.dp))
            ChatList(conversations, currentId, { onOpen(it); onDismiss() }, onDelete)
        }
    }
}

/** Small round icon button with the hairline rim. */
@Composable
internal fun HeaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    GlassIconButton(onClick) { Icon(icon, label, Modifier.size(20.dp)) }

/** Past conversations grouped by day; tap to reopen, trash to delete. */
@Composable
private fun ChatList(
    conversations: List<dev.watchtracker.data.Conversation>,
    currentId: String?,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    fun group(c: dev.watchtracker.data.Conversation): String {
        val d = java.time.Instant.ofEpochMilli(c.updatedAt).atZone(zone).toLocalDate()
        return when {
            d == today -> "Today"
            d == today.minusDays(1) -> "Yesterday"
            d > today.minusDays(7) -> "This week"
            else -> "Earlier"
        }
    }
    val timeFmt = java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)
    val dateFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.US)
    val onDismiss = {}
    if (conversations.isEmpty()) {
        Text("Your chats show up here.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                conversations.groupBy(::group).forEach { (label, items) ->
                    item(key = "h_$label") {
                        Text(label, Modifier.padding(top = 10.dp, bottom = 4.dp, start = 4.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    }
                    items(items.size, key = { items[it].id }) { k ->
                        val c = items[k]
                        val at = java.time.Instant.ofEpochMilli(c.updatedAt).atZone(zone)
                        val selected = c.id == currentId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) Palette.surfaceHigh else Palette.surface)
                                .hairline(RoundedCornerShape(16.dp), strength = 0.7f)
                                .clickable(role = Role.Button) { onOpen(c.id) }
                                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(c.title, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text(
                                    (c.messages.lastOrNull { !it.fromUser }?.text ?: "").replace("**", "").lines().firstOrNull().orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Palette.textSecondary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                if (at.toLocalDate() == today) timeFmt.format(at) else dateFmt.format(at),
                                Modifier.padding(horizontal = 8.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = Palette.textMuted,
                            )
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Delete chat") { onDelete(c.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, "Delete chat", tint = Palette.textMuted, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
}

/** Messages fade in and rise 4dp as they arrive. */
@Composable
private fun Appear(content: @Composable () -> Unit) {
    val enabled = LocalBuddyMotion.current
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    LaunchedEffect(enabled) {
        if (!enabled) progress.snapTo(1f)
        else if (progress.value < 1f) progress.animateTo(1f, tween(240, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
    }
    val density = LocalDensity.current
    Box(Modifier.graphicsLayer {
        alpha = progress.value
        translationY = with(density) { (1 - progress.value) * 4.dp.toPx() }
    }) { content() }
}

@Composable
internal fun UserMessage(text: String, tint: Color) {
    val shape = RoundedCornerShape(17.dp, 17.dp, 5.dp, 17.dp)
    val context = remember(text) { sentHomeContext(text) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (context != null) HomeContextPreview(context.first, tint, Modifier.widthIn(max = 300.dp))
        Text(
            context?.second ?: text,
            Modifier.widthIn(max = 300.dp).shadow(4.dp, shape).clip(shape)
                .background(Brush.verticalGradient(listOf(lerp(tint, Color.Black, .46f), lerp(tint, Color.Black, .57f))))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            style = body.copy(lineHeight = 22.sp), color = Color.White,
        )
    }
}

/** Leave the latest speaker in place when streaming finishes so the answer stays at its reading position. */
/** A first-chat shortcut, placed in the flow so it can never cover the reply or keyboard. */
@Composable
private fun GhostShortcut(open: () -> Unit, hide: () -> Unit) {
    Row(
        Modifier.padding(top = 12.dp).clip(CircleShape).background(Palette.surfaceHigh),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f, fill = false).clickable(role = Role.Button, onClick = open)
                .heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(18.dp), tint = Palette.textPrimary)
            Text("Try ghost mode", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = hide) {
            Icon(Icons.Outlined.Close, "Dismiss ghost mode tip", Modifier.size(17.dp), tint = Palette.textSecondary)
        }
    }
}

@Composable
internal fun CoachMessage(
    chatDraft: CoachDraft, message: ChatMessage, streaming: Boolean, showAtom: Boolean, buddy: dev.watchtracker.domain.buddy.Buddy?,
    playback: ReplyGlyphPlayback,
    named: Boolean, correct: ((Set<ReplyProblem>, String) -> Unit)?, restore: (() -> Unit)? = null,
    retry: (() -> Unit)? = null, minutes: Int? = null, recovery: Int? = null,
    receipts: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        // Until the first word arrives the speaker is the spinner, below, so the name row waits its turn.
        val working = streaming && !message.isError && message.text.isEmpty()
        if (!working && ((named && buddy != null) || showAtom)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY
                val (look, move) = dev.watchtracker.ui.buddies.faceFor(buddy, dev.watchtracker.ui.buddies.activityOf(message, streaming))
                val live = streaming && LocalBuddyMotion.current
                Atom(size = 26.dp, color = color, appear = false, animated = live, expression = look,
                    motion = if (live) move else AtomMotion.IDLE)
                Spacer(Modifier.width(7.dp))
                Text(buddy?.name ?: "Atom", Modifier.weight(1f, fill = false), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
            }
            Spacer(Modifier.height(6.dp))
        }
        if (!message.isError && (message.steps.isNotEmpty() || (streaming && message.text.isEmpty()))) {
            ThoughtBlock(message.steps, if (working) null else (message.thoughtMs ?: 0L), buddy)
            if (message.text.isNotEmpty() || message.actions.isNotEmpty()) Spacer(Modifier.height(8.dp))
        }
        if (message.actions.isNotEmpty()) {
            if (receipts == null) ActionList(message.actions) else receipts()
            if (message.text.isNotEmpty()) Spacer(Modifier.height(10.dp))
        }
        when {
            message.isError -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Info, null, Modifier.padding(top = 2.dp).size(20.dp), tint = Palette.critical)
                    Text(message.text, style = body, color = Palette.textPrimary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (retry != null) TextButton(onClick = retry) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp), tint = Palette.textPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text("Retry", color = Palette.textPrimary)
                    }
                    if (restore != null) GlassTextButton(onClick = restore) {
                        Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit message")
                    }
                }
            }
            message.text.isEmpty() -> Unit
            else -> AgentMarkdown(message.text, caret = streaming, tint = Color((buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY).hex))
        }
        if (!streaming && !message.isError && message.text.isNotBlank()) {
            if (minutes != null && message.actions.isEmpty()) {
                WorkoutSuggestion(minutes, recovery, Color((buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY).hex))
            }
            SourceChips(message.sources)
            key(chatDraft) {
                MessageActions(chatDraft, message, Color((buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY).hex), correct)
            }
        }
    }
}

/** Under each reply: what Atom looked at (tap to see), then copy and a thumbs up or down. */
@Composable
private fun MessageActions(chatDraft: CoachDraft, message: ChatMessage, tint: Color, correct: ((Set<ReplyProblem>, String) -> Unit)?) {
    val text = message.text
    val context = LocalContext.current
    val sample = isAtomPreview()
    val localCopy = LocalReplyClipboard.current
    val notify = LocalReplyNotice.current
    var vote by rememberSaveable(text) { mutableIntStateOf(0) }
    var result by remember(text) { mutableStateOf<ReplyNotice?>(null) }
    var saving by remember(text) { mutableStateOf(false) }
    val initial = LocalCorrection.current
    val previewAction = LocalReplyPreviewAction.current
    val editing = chatDraft.feedback?.takeIf { it.belongsTo(message) }
    var previewSave by remember(message) { mutableStateOf(false) }
    fun startFeedback() { chatDraft.feedback = FeedbackDraft(message, initial ?: CorrectionInput()) }
    fun closeFeedback() {
        previewSave = false
        if (chatDraft.feedback === editing) chatDraft.feedback = null
    }
    fun show(status: ReplyNotice) {
        result = status
        notify?.invoke(status)
    }
    fun addCorrection(reasons: Set<ReplyProblem>, note: String) {
        correct?.invoke(reasons, note) ?: return
        closeFeedback()
        vote = -1
        show(ReplyNotice.DRAFT)
    }
    fun copy() {
        val clean = copyReply(text)
        val copied = if (sample) localCopy?.invoke(clean) == true else runCatching {
            val clip = android.content.ClipData.newPlainText("Open Health", clean)
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            checkNotNull(context.getSystemService(android.content.ClipboardManager::class.java)).setPrimaryClip(clip)
        }.isSuccess
        show(if (copied) ReplyNotice.COPIED else ReplyNotice.FAILED)
    }
    if (editing != null) ReplyCorrection(tint, editing, previewSave,
        close = ::closeFeedback, saved = {
            closeFeedback()
            vote = -1
            show(if (sample) ReplyNotice.PREVIEW_FEEDBACK else ReplyNotice.FEEDBACK)
        }, apply = if (correct != null) ::addCorrection else null)
    if (sample && (initial != null || previewAction != null) && correct != null) {
        var visited by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(previewAction) {
            if (!visited) {
                visited = true
                when (previewAction) {
                    ReplyPreviewAction.COPY -> copy()
                    ReplyPreviewAction.SAVE_FEEDBACK, null -> if (initial != null) {
                        previewSave = previewAction == ReplyPreviewAction.SAVE_FEEDBACK
                        startFeedback()
                    }
                    ReplyPreviewAction.PREPARE_CORRECTION -> if (initial != null) addCorrection(initial.reasons, initial.detail)
                }
            }
        }
    }
    LaunchedEffect(result) { if (result != null) { delay(3200); result = null } }
    if (saving) SaveReply(text) { saving = false }
    val copied = result == ReplyNotice.COPIED
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallAction(if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy, if (copied) "Copied" else "Copy", ::copy)
            SmallAction(Icons.Outlined.BookmarkBorder, "Save to Files") { saving = true }
            SmallAction(if (vote == 1) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Helpful") { vote = if (vote == 1) 0 else 1 }
            SmallAction(if (vote == -1) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, "Not helpful") {
                if (vote == -1) vote = 0 else startFeedback()
            }
        }
        if (notify == null) result?.let { Text(it.label, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Palette.textSecondary, modifier = Modifier.size(17.dp)) }
}

/** Suggestions open as editable drafts. A long sentence can use the whole line and wrap. */
@Composable
private fun QuickReplies(replies: List<String>, pick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        replies.forEachIndexed { i, reply ->
            if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Use as draft") { pick(reply) }
                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Palette.textSecondary)
                Spacer(Modifier.width(12.dp))
                Text(reply, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            }
        }
    }
}

// The backdrop and the editor are siblings. Cursor and selection updates only invalidate the editor.
@Composable
private fun BoxScope.ComposerGlass(shape: RoundedCornerShape, tint: Color, focused: Boolean) {
    Spacer(
        Modifier.matchParentSize()
            .graphicsLayer()
            .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = .16f), spotColor = Color.Black.copy(alpha = .13f))
            .frostedGlass(shape, lerp(Agent.composer, tint, if (focused) .052f else .028f))
            .background(Agent.composer.copy(alpha = if (Palette.isDark) .52f else .46f), shape),
    )
    ComposerOutline(shape, tint, focused)
}

/** Only the outline observes the animation. Keep shadow, blur and refraction in their own layer. */
@Composable
private fun BoxScope.ComposerOutline(shape: RoundedCornerShape, tint: Color, focused: Boolean) {
    val border by animateColorAsState(
        if (focused) tint.copy(alpha = .38f) else Palette.ink.copy(alpha = .09f),
        tween(200), label = "composer outline",
    )
    Spacer(Modifier.matchParentSize().border(1.dp, border, shape))
}

/**
 * Floating composer: auto-growing text area over a toolbar with a + menu and a
 * send button that becomes stop while the coach is replying.
 */
@Composable
private fun Composer(
    threadId: String?,
    tint: Color,
    draftState: MutableState<String>,
    empty: Boolean,
    hasText: Boolean,
    replying: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    media: CoachDraft?,
    onTyping: (Boolean) -> Unit,
    hasFile: Boolean,
    preparing: Boolean,
    pickFile: ((String) -> Unit)?,
    attachmentsOpen: MutableState<Boolean>,
    dictationState: MutableState<Boolean>,
    /** Who's listening: a buddy's name, a group's name, or Atom. */
    name: String = "Atom",
    group: Boolean = false,
    snapshot: String?,
    compact: Boolean,
) {
    var focused by remember(threadId) { mutableStateOf(false) }
    var dictating by dictationState
    var draft by draftState
    val canSend = (hasText || hasFile) && !replying && !preparing
    val shape = RoundedCornerShape(if (compact) 30.dp else 25.dp)
    Box(Modifier.fillMaxWidth()) {
        ComposerGlass(shape, tint, focused)
        Column(
            Modifier.fillMaxWidth().clip(shape)
                .padding(horizontal = 10.dp, vertical = if (compact) 5.dp else 8.dp),
        ) {
            if (media != null) {
                CoachAttachments(media, tint, animateAddition = !focused && empty && !dictating)
                media.homeSummary?.let { HomeContextPreview(it, tint) { media.homeSummary = null } }
            }
            val entry: @Composable (Modifier) -> Unit = { field ->
                BasicTextField(
                    draft,
                    { draft = it },
                    field
                        .graphicsLayer()
                        .heightIn(min = 38.dp, max = if (hasFile || compact) 100.dp else 148.dp)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .onFocusChanged { focused = it.isFocused; onTyping(it.isFocused) },
                    textStyle = body.copy(color = Palette.textPrimary, lineHeight = 22.sp),
                    cursorBrush = SolidColor(if (Palette.isDark) tint else lerp(tint, Color.Black, .25f)),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    readOnly = media?.sending == true,
                    maxLines = if (compact || hasFile) 4 else 6,
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (empty) {
                                Text(
                                    if (media?.homeSummary != null) "Ask about this day"
                                    else if (hasFile) "Ask about ${if (media?.file?.pdf == true) "this PDF" else if (media?.file?.pages?.size == 1) "this photo" else "these photos"}"
                                    else if (replying) (if (group) "The group is replying" else "$name is replying")
                                    else if (group) "Message group" else if (name == "Atom") "Ask Atom anything" else "Message $name",
                                    style = body.copy(lineHeight = 22.sp), color = Palette.textSecondary,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            if (!compact) key(threadId) { entry(Modifier.fillMaxWidth()) }
            Row(Modifier.padding(top = if (compact) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!dictating && media != null && media.homeSummary == null) pickFile?.let { picker ->
                    PlusMenu(media.file, picker, attachmentsOpen, snapshot) { media.homeSummary = it }
                }
                if (compact && !dictating) key(threadId) { entry(Modifier.weight(1f)) }
                else Spacer(Modifier.weight(1f))
                if (!replying && !preparing && (!compact || empty || dictating)) key(threadId, name) {
                    VoiceDraft(tint, { dictating = it }) { draft = voiceDraft(draft, it) }
                }
                if (replying) {
                    RoundAction(Icons.Filled.Stop, "Stop", Palette.ink.copy(alpha = 0.18f), Palette.textPrimary, enabled = true, onClick = onStop)
                } else if (!dictating && (!compact || canSend)) {
                    RoundAction(
                        Icons.Filled.ArrowUpward,
                        "Send",
                        if (canSend) lerp(tint, Color.Black,.37f) else Agent.light,
                        if (canSend) Color.White else Agent.dark,
                        enabled = canSend,
                        onClick = onSend,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlusMenu(file: CoachAttachment?, pickFile: (String) -> Unit, openState: MutableState<Boolean>, snapshot: String?, attach: (String) -> Unit) {
    var open by openState
    val rotation = animateFloatAsState(if (open) 45f else 0f, tween(160, easing = Agent.easing), label = "plus")
    fun launch(kind: String) { open = false; pickFile(kind) }
    Box {
        GlassIconButton({ open = true }, size = 40.dp) {
            Icon(Icons.Filled.Add, "Attach a photo or PDF", tint = Palette.textPrimary, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = rotation.value })
        }
        if (open) AttachmentChoices(file, snapshot, pick = ::launch,
            attach = { open = false; attach(it) }, dismiss = { open = false })
    }
}

/** 36dp circular action with a 48dp touch target that dips to 97% while pressed. */
@Composable
private fun RoundAction(icon: ImageVector, label: String, bg: Color, fg: Color, enabled: Boolean, onClick: () -> Unit) =
    GlassCapsule(onClick, Modifier.minimumInteractiveComponentSize().size(38.dp), enabled, tint = bg, ink = fg,
        shape = CircleShape, minHeight = 38.dp, padding = PaddingValues(0.dp)) {
        Icon(icon, label, Modifier.size(17.dp))
    }

@Composable
private fun ConsentCard(onConsent: () -> Unit) {
    var details by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text("Ask about your sleep, training and recovery.", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Privacy details") { details = !details }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Info, null, tint = Palette.textMuted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Your summary is sent only when you ask", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        if (details) {
            Text(
                "A text summary of your scores goes to the AI model. Turn it off any time in Profile.",
                Modifier.padding(start = 20.dp, top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.textMuted,
            )
        }
        Spacer(Modifier.height(14.dp))
        PillButton("Turn on Atom", onConsent)
    }
}

@Composable
private fun KeyCard(onSaveKey: (String) -> Unit) {
    var key by rememberSaveable { mutableStateOf("") }
    Panel(title = "Add an API key") {
        Text("Paste an API key. It stays on this phone.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Palette.chip)
                .padding(14.dp),
        ) {
            BasicTextField(
                key,
                { key = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.textPrimary),
                cursorBrush = SolidColor(Palette.textPrimary),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (key.isEmpty()) Text("Paste API key", style = MaterialTheme.typography.bodyMedium, color = Palette.textMuted)
                    inner()
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        PillButton("Save key", { if (key.isNotBlank()) onSaveKey(key) })
    }
}


/** A quiet centred line between messages, like "Messaged Diet Buddy", with that buddy's face. */
@Composable
private fun NoteLine(text: String, buddy: dev.watchtracker.domain.buddy.Buddy?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(text.substringBefore(buddy?.name ?: "\u0000").trimEnd(), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
        if (buddy != null) {
            Spacer(Modifier.width(6.dp))
            dev.watchtracker.ui.buddies.BuddyAvatar(buddy, 16.dp)
            Spacer(Modifier.width(4.dp))
            Text(buddy.name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
        }
    }
}
