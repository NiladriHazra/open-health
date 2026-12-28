package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.fadingEdges
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiState
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.BuddyThread
import dev.watchtracker.domain.buddy.isConversation
import dev.watchtracker.domain.buddy.GOAL_METRICS
import dev.watchtracker.domain.buddy.GroupGoal
import dev.watchtracker.domain.buddy.Routine
import dev.watchtracker.domain.buddy.ToolGroup
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.components.DeleteButton
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.math.roundToInt

/** What the buddy screens can ask the app to do; [dev.watchtracker.MainViewModel] implements it. */
interface BuddyActions {
    fun openBuddy(buddyId: String)
    fun startConversation(buddyId: String)
    fun renameConversation(id: String, title: String)
    fun openThread(id: String)
    fun saveBuddy(buddy: Buddy)
    fun deleteBuddy(id: String)
    fun pinThread(id: String, pinned: Boolean)
    fun deleteThread(id: String)
    fun createGroup(title: String, memberIds: List<String>, goal: GroupGoal)
    fun updateGroup(thread: BuddyThread)
    /** A goal metric's average over the last 7 days with data (get_metrics keys), or null. */
    fun goalProgress(metric: String): Double?
}

// ---- Avatars ---------------------------------------------------------------------------------

/** A buddy is an Atom in its own colour. */
@Composable
fun BuddyAvatar(buddy: Buddy?, size: Dp, thinking: Boolean = false, modifier: Modifier = Modifier, activity: BuddyActivity? = null) {
    LivelyBuddy(buddy, size, activity ?: if (thinking) BuddyActivity.THINKING else BuddyActivity.REST, modifier)
}

/** A group: two members overlapped, with "+N" for the rest. */
@Composable
fun GroupAvatar(members: List<Buddy>, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        val small = size * 0.62f
        members.getOrNull(1)?.let { BuddyAvatar(it, small, modifier = Modifier.align(Alignment.TopEnd)) }
        members.getOrNull(0)?.let { BuddyAvatar(it, small, modifier = Modifier.align(Alignment.BottomStart)) }
        if (members.size > 2) {
            Text(
                "+${members.size - 2}",
                Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(50)).background(Palette.textPrimary).padding(horizontal = 4.dp),
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold), color = Palette.background,
            )
        }
    }
}

@Composable
fun ThreadAvatar(ai: AiState, thread: BuddyThread?, size: Dp, thinking: Boolean = false, activity: BuddyActivity? = null) {
    if (thread != null && thread.isGroup) GroupAvatar(thread.buddyIds.mapNotNull { ai.buddy(it) }, size)
    else BuddyAvatar(ai.buddy(thread?.buddyIds?.singleOrNull() ?: Buddies.ATOM), size, thinking, activity = activity)
}

fun AiState.threadName(thread: BuddyThread?): String = when {
    thread == null -> "Atom"
    thread.isGroup -> thread.title.ifBlank { "Group" }
    else -> buddy(thread.buddyIds.single())?.name ?: "Buddy"
}

// ---- Drawer ------------------------------------------------------------------------------------

/** Where the drawer is: its offset follows the finger, then springs open or shut. */
class BuddyDrawerState(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val haptics: androidx.compose.ui.hapticfeedback.HapticFeedback,
    val widthPx: Float,
    private val onOpenChange: (Boolean) -> Unit,
) {
    val offset = Animatable(-widthPx)
    var open by mutableStateOf(false)
    internal var dragging by mutableStateOf(false)
    private var pastHalf = false
    private var velocity = 0f

    val progress: Float get() = (1f + offset.value / widthPx).coerceIn(0f, 1f)

    fun start() { dragging = true; pastHalf = offset.value > -widthPx / 2; velocity = 0f }

    fun drag(delta: Float) {
        velocity = delta * 60f
        scope.launch { offset.snapTo((offset.value + delta).coerceIn(-widthPx, 0f)) }
        val half = offset.value + delta > -widthPx / 2
        if (half != pastHalf) { pastHalf = half; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }

    fun settle() {
        dragging = false
        val target = when { velocity > 600f -> true; velocity < -600f -> false; else -> offset.value > -widthPx / 2 }
        scope.launch { offset.animateTo(if (target) 0f else -widthPx, spring(dampingRatio = 0.86f, stiffness = 420f)) }
        if (target != open) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onOpenChange(target)
    }
}

@Composable
fun rememberBuddyDrawerState(open: Boolean, onOpenChange: (Boolean) -> Unit): BuddyDrawerState {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val width = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.times(0.82f).coerceAtMost(400.dp)
    val px = with(LocalDensity.current) { width.toPx() }
    val state = remember(px) { BuddyDrawerState(scope, haptics, px, onOpenChange) }
    LaunchedEffect(open) {
        state.open = open
        if (!state.dragging) state.offset.animateTo(if (open) 0f else -px, spring(dampingRatio = 0.86f, stiffness = 420f))
    }
    return state
}

/**
 * Swipe right anywhere on the chat to pull the sidebar out (the screen edge belongs to the
 * system back gesture); it follows the finger and springs open or shut on release. Vertical
 * scrolling and taps pass through untouched.
 */
fun Modifier.buddyDrawerSwipe(state: BuddyDrawerState): Modifier = pointerInput(state) {
    detectHorizontalDragGestures(
        onDragStart = { state.start() },
        onDragEnd = { state.settle() },
        onDragCancel = { state.settle() },
    ) { change, amount ->
        if (state.open || amount > 0 || state.offset.value > -state.widthPx) { change.consume(); state.drag(amount) }
    }
}

/** The drawer itself: a dimmed scrim (tap to close) and the panel, both driven by [state]. */
@Composable
fun BuddyDrawer(state: BuddyDrawerState, onOpenChange: (Boolean) -> Unit, panel: @Composable () -> Unit) {
    val progress = state.progress
    if (state.open) BackHandler { onOpenChange(false) }
    if (progress <= 0f) return
    // A light veil: the blur and scale on the chat do most of the separating.
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = (if (Palette.isDark) 0.35f else 0.16f) * progress))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpenChange(false) },
    )
    Box(
        Modifier.fillMaxHeight().width(with(LocalDensity.current) { state.widthPx.toDp() })
            .offset { IntOffset(state.offset.value.roundToInt(), 0) }
            // The panel grows out of its edge and comes into focus as it arrives.
            .graphicsLayer {
                val p = progress
                alpha = 0.55f + 0.45f * p
                scaleX = 0.96f + 0.04f * p; scaleY = 0.96f + 0.04f * p
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .buddyDrawerSwipe(state),
    ) { panel() }
}

/**
 * What the drawer does to the screen behind it, Apple style: as it opens the chat recedes (scales
 * down a touch, slides right, rounds its corners) and softly blurs, all tied to the drawer's
 * position so it follows the finger.
 */
fun Modifier.behindDrawer(state: BuddyDrawerState): Modifier = this
    .graphicsLayer {
        val p = state.progress
        val s = 1f - 0.06f * p
        scaleX = s; scaleY = s
        translationX = 28.dp.toPx() * p
        shape = RoundedCornerShape((28 * p).dp)
        clip = p > 0f
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
        // Real blur from Android 12; earlier phones just get the recede and the veil.
        if (android.os.Build.VERSION.SDK_INT >= 31 && p > 0.01f) {
            val r = 18.dp.toPx() * p
            renderEffect = android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP).asComposeRenderEffect()
        } else {
            renderEffect = null
        }
    }

/** One row in the sidebar: a buddy's thread or a group. */
internal data class SidebarChat(val thread: BuddyThread?, val buddy: Buddy?, val members: List<Buddy>, val pinned: Boolean) {
    val id: String get() = thread?.id ?: "dm_${buddy?.id}"
}

@Composable
fun BuddySidebar(
    ai: AiState,
    actions: BuddyActions,
    onClose: () -> Unit,
    onNewBuddy: () -> Unit,
    onNewGroup: () -> Unit,
    onDetails: (String) -> Unit,
    onSettings: (() -> Unit)? = null,
    onRecords: (() -> Unit)? = null,
    onFiles: (() -> Unit)? = null,
    onIntelligence: (() -> Unit)? = null,
    onHistory: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf<SidebarChat?>(null) }
    AtomSidebar(ai, actions, onClose, onNewBuddy, onNewGroup, onSettings, onRecords, onFiles, onIntelligence, onHistory) { menu = it }
    menu?.let { r ->
        RowMenu(
            r, onDismiss = { menu = null },
            onPin = {
                // A buddy can be pinned before their first message, without switching chats.
                if (r.thread != null) actions.pinThread(r.id, !r.pinned)
                if (r.thread?.isConversation != true) r.buddy?.let { actions.saveBuddy(it.copy(pinned = !r.pinned)) }
                menu = null
            },
            onDetails = {
                if (r.thread?.isGroup == true) actions.openThread(r.id)
                onDetails(r.id)
                menu = null
                onClose()
            },
            onDelete = {
                if (r.thread?.isConversation != true && r.buddy != null && !r.buddy.builtIn) actions.deleteBuddy(r.buddy.id) else actions.deleteThread(r.id)
                menu = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowMenu(r: SidebarChat, onDismiss: () -> Unit, onPin: () -> Unit, onDetails: () -> Unit, onDelete: () -> Unit) {
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (r.buddy != null) BuddyAvatar(r.buddy, 44.dp) else GroupAvatar(r.members, 44.dp)
                Spacer(Modifier.width(12.dp))
                Text(r.buddy?.name ?: r.thread?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            }
            Spacer(Modifier.height(16.dp))
            MenuRow(if (r.pinned) "Unpin" else "Pin to top", onPin)
            MenuRow(if (r.buddy != null) "Buddy details" else "Group and goal", onDetails)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when { r.thread?.isConversation == true -> "Delete chat"; r.buddy == null -> "Delete group"; r.buddy.builtIn -> "Clear chat"; else -> "Delete buddy" },
                    Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary,
                )
                DeleteButton(onConfirm = onDelete)
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary,
    )
}

// ---- Details -----------------------------------------------------------------------------------

/**
 * A buddy's profile, like a bot's panel: avatar, name, an editable label, then Details (what it
 * focuses on and what it may do), Routines (recurring tasks, toggle or delete) and pin.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BuddyDetailsSheet(ai: AiState, threadId: String, actions: BuddyActions, onEditGoal: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val thread = ai.threads.firstOrNull { it.id == threadId }
    val buddy = if (thread == null || !thread.isGroup) ai.buddy(thread?.buddyIds?.singleOrNull() ?: threadId.removePrefix("dm_")) else null
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    var tab by rememberSaveable { mutableStateOf(0) }
    // One steady height (about 70% of the screen) whatever the tab; the content scrolls inside.
    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.7f
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().height(height).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            val scroll = rememberScrollState()
            if (buddy != null) {
                val tint = Color(buddy.color.hex)
                BuddyAvatar(buddy, 64.dp)
                Spacer(Modifier.height(8.dp))
                Text(buddy.name, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                Text(buddy.role, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                var label by remember(buddy.id) { mutableStateOf(buddy.label) }
                BasicTextField(
                    label, { label = it.take(18); actions.saveBuddy(buddy.copy(label = label)) },
                    textStyle = MaterialTheme.typography.labelLarge.copy(color = Palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    singleLine = true, cursorBrush = SolidColor(Palette.accent),
                    decorationBox = { inner -> Box(Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).hairline(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.Center) { if (label.isEmpty()) Text("Add a label", style = MaterialTheme.typography.labelLarge, color = Palette.textMuted); inner() } },
                )
                Spacer(Modifier.height(12.dp))
                Tabs(listOf("Details", "Routines (${buddy.routines.size})"), tab) { tab = it }
                Column(
                    Modifier.weight(1f).fillMaxWidth().fadingEdges(scroll).verticalScroll(scroll).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
                ) {
                    if (tab == 0) BuddyDetailsTab(buddy, tint, actions, onDismiss) else BuddyRoutinesTab(buddy, tint, actions)
                }
            } else if (thread != null) {
                val members = thread.buddyIds.mapNotNull { ai.buddy(it) }
                GroupAvatar(members, 64.dp)
                Spacer(Modifier.height(8.dp))
                Text(thread.title, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(members.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Column(Modifier.weight(1f).fillMaxWidth().fadingEdges(scroll).verticalScroll(scroll).padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 20.dp)) {
                    thread.goal?.let { GoalCard(it, actions, onEdit = onEditGoal?.let { e -> { onDismiss(); e() } }) }
                    Section("Members") {
                        Card {
                            ai.buddies.forEachIndexed { i, b ->
                                if (i > 0) Divider()
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BuddyAvatar(b, 30.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(b.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                                    Switch(b.id in thread.buddyIds, { on ->
                                        val ids = if (on) thread.buddyIds + b.id else thread.buddyIds - b.id
                                        if (ids.isNotEmpty()) actions.updateGroup(thread.copy(buddyIds = ids))
                                    })
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Card { IconSwitchRow(Icons.Outlined.PushPin, "Pinned", thread.pinned, Palette.accent) { actions.pinThread(thread.id, it) } }
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Delete group", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                        DeleteButton(onConfirm = { actions.deleteThread(thread.id); onDismiss() })
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().shadow(2.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f)).clip(shape).background(Palette.surface)) { content() }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(Palette.hairline))

@Composable
private fun IconSwitchRow(icon: ImageVector, label: String, on: Boolean, tint: Color, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = if (on) 1f else 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = if (on) Color.White else tint)
        }
        Spacer(Modifier.width(10.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Switch(on, onChange)
    }
}

/** What the buddy watches, what it may do, its voice, pin and delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuddyDetailsTab(buddy: Buddy, tint: Color, actions: BuddyActions, onDismiss: () -> Unit) {
    var personalize by rememberSaveable(buddy.id) { mutableStateOf(false) }
    if (personalize) BuddyPersonalitySheet(buddy, actions) { personalize = false }
    Spacer(Modifier.height(8.dp))
    Card {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { personalize = true }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BuddyAvatar(buddy, 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Personality", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("${buddy.personality.persona.label} · ${buddy.personality.tone.label} · ${buddy.personality.detail.label} detail",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            dev.watchtracker.ui.components.Chevron(Palette.textSecondary)
        }
    }
    Section("Watches") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            buddy.focus.forEach { f ->
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.14f)).padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) { Icon(f.icon(), null, Modifier.size(13.dp), tint = Color.White) }
                    Spacer(Modifier.width(6.dp))
                    Text(f.label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                }
            }
        }
    }
    Section("What ${buddy.name} can do") {
        Card {
            ToolGroup.entries.forEachIndexed { i, g ->
                if (i > 0) Divider()
                IconSwitchRow(g.icon(), g.label, g in buddy.tools, tint) { on -> actions.saveBuddy(buddy.copy(tools = if (on) buddy.tools + g else buddy.tools - g)) }
            }
        }
    }
    Section("How it talks") {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface).padding(14.dp)) {
            Box(Modifier.width(3.dp).height(48.dp).clip(RoundedCornerShape(2.dp)).background(tint))
            Spacer(Modifier.width(12.dp))
            Text(buddy.instructions.substringBefore(" Talk like").trim(), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(12.dp))
    Card {
        IconSwitchRow(Icons.Outlined.PushPin, "Pinned to the top", buddy.pinned, tint) {
            actions.pinThread("dm_${buddy.id}", it)
            actions.saveBuddy(buddy.copy(pinned = it))
        }
    }
    if (!buddy.builtIn) {
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Delete ${buddy.name}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
            DeleteButton(onConfirm = { actions.deleteBuddy(buddy.id); onDismiss() })
        }
    }
}

/** Ready-made routines, one tap to add, shaped by what the buddy watches. */
private fun routineIdeas(buddy: Buddy): List<Pair<String, Routine>> {
    val about = buddy.focus.take(3).joinToString(", ") { it.label.lowercase() }.ifBlank { "health" }
    val all = java.time.DayOfWeek.entries.toSet()
    return listOf(
        "Morning check-in" to Routine("", LocalTime.of(8, 0), all, "Morning check-in on their $about: last night, today's recovery, and the one thing to focus on today."),
        "Midday nudge" to Routine("", LocalTime.of(13, 0), all, "Midday nudge: how today is going for their $about so far, and one small step for the afternoon."),
        "Evening wind-down" to Routine("", LocalTime.of(21, 30), all, "Evening wind-down: how the day went for their $about and one thing to do before bed."),
        "Weekly review" to Routine("", LocalTime.of(10, 0), setOf(java.time.DayOfWeek.MONDAY), "Weekly review of their $about against their usual, what worked and the one change for this week."),
    ).filter { (_, r) -> buddy.routines.none { it.time == r.time && it.days == r.days } }
}

@Composable
internal fun BuddyRoutinesTab(buddy: Buddy, tint: Color, actions: BuddyActions) {
    val haptics = LocalHapticFeedback.current
    ScheduledCheckIns(buddy, tint, actions)
    if (buddy.routines.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Atom(size = 44.dp, color = buddy.color, expression = AtomExpression.CURIOUS, appear = false)
            Spacer(Modifier.height(6.dp))
            Text("No routines yet", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
            Text("${buddy.name} will message you on its own", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        }
    }
    val ideas = routineIdeas(buddy)
    if (ideas.isNotEmpty()) {
        Section("Add one") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ideas.forEach { (title, r) ->
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.fillMaxWidth().cardSurface(shape)
                            .clickable(role = Role.Button) {
                                actions.saveBuddy(buddy.copy(routines = buddy.routines + r.copy(id = "r_" + UUID.randomUUID().toString().take(8), name = title)))
                                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            }.pressSquish().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                            Text(r.describe(), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                        }
                        Box(Modifier.size(30.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, "Add $title", Modifier.size(16.dp), tint = Color.White)
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Text("Or ask in chat, e.g. \"check in on me at 7 every evening\"", Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

/** How far along a goal is, 0 to 1: toward its target when it has one, else through its time. */
private fun goalProgress(goal: GroupGoal, recent: Double?): Float? {
    val target = goal.target
    if (goal.metric.isNotBlank() && target != null && recent != null && target > 0 && recent > 0) {
        val lowerIsBetter = goal.metric in setOf("resting_hr", "stress")
        return (if (lowerIsBetter) target / recent else recent / target).toFloat().coerceIn(0f, 1f)
    }
    val end = goal.deadline ?: return null
    val total = java.time.temporal.ChronoUnit.DAYS.between(goal.start, end).coerceAtLeast(1)
    return (java.time.temporal.ChronoUnit.DAYS.between(goal.start, LocalDate.now()).toFloat() / total).coerceIn(0f, 1f)
}

private fun daysLeft(goal: GroupGoal): String? = goal.deadline?.let { d ->
    val left = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), d)
    when { left > 1 -> "$left days left"; left == 1L -> "1 day left"; left == 0L -> "Last day"; else -> "Ended" }
}

/** A ring with the target icon inside: how far along the goal is. */
@Composable
private fun GoalRing(progress: Float?, size: Dp, tint: Color) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(progress) { sweep.animateTo(progress ?: 0f, androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    val track = Palette.track
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val w = (size.toPx() * 0.09f).coerceAtLeast(3.dp.toPx())
            val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
            val sz = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            if (sweep.value > 0f) drawArc(tint, -90f, 360f * sweep.value, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        Box(Modifier.size(size * 0.62f).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.TrackChanges, null, Modifier.size(size * 0.34f), tint = tint)
        }
    }
}

/**
 * The group's goal at a glance: a ring with how far along it is, the objective, why it matters,
 * the target against your 7-day average, and the time left. Tap to edit it.
 */
@Composable
fun GoalCard(goal: GroupGoal, actions: BuddyActions, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(26.dp)
    val tint = Palette.accent
    val metric = GOAL_METRICS.firstOrNull { it.first == goal.metric }
    val recent = metric?.let { actions.goalProgress(goal.metric) }
    val progress = goalProgress(goal, recent)
    Column(
        modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
            .then(if (onEdit != null) Modifier.clickable(role = Role.Button, onClickLabel = "Edit goal", onClick = onEdit) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalRing(progress, 56.dp, tint)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("GOAL", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp), color = tint)
                Text(goal.objective, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (onEdit != null) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Edit, "Edit goal", Modifier.size(16.dp), tint = Palette.textSecondary)
                }
            }
        }
        if (goal.why.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("Because ${goal.why.replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            metric?.let { (_, label, unit) ->
                val target = goal.target
                GoalStat(
                    label,
                    if (recent != null && target != null) "${fmt(recent)} / ${fmt(target)} ${unit}".trim() else target?.let { "Target ${fmt(it)} $unit".trim() } ?: label,
                    if (recent != null) "7-day average" else "Waiting for data",
                    Modifier.weight(1.4f),
                )
            }
            daysLeft(goal)?.let { GoalStat("Time", it, "Check-ins ${goal.cadence.label.lowercase()}", Modifier.weight(1f)) }
                ?: GoalStat("Check-ins", goal.cadence.label, "No end date", Modifier.weight(1f))
        }
    }
}

@Composable
private fun GoalStat(label: String, value: String, note: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Palette.surfaceHigh.copy(alpha = if (Palette.isDark) 0.6f else 0.8f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(note, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The goal pinned under the header once its card has scrolled away, so a long chat never loses
 * it: ring, objective on one line, time left. Tap to edit.
 */
@Composable
fun GoalBar(goal: GroupGoal, actions: BuddyActions, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    val recent = GOAL_METRICS.firstOrNull { it.first == goal.metric }?.let { actions.goalProgress(goal.metric) }
    Row(
        modifier.shadow(6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.12f)).clip(shape).background(Palette.surface)
            .clickable(role = Role.Button, onClickLabel = "Edit goal", onClick = onEdit).pressSquish()
            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GoalRing(goalProgress(goal, recent), 30.dp, Palette.accent)
        Spacer(Modifier.width(10.dp))
        Text(goal.objective, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        daysLeft(goal)?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
        }
    }
}

private fun fmt(v: Double) = if (v == v.roundToInt().toDouble()) "%,d".format(java.util.Locale.US, v.roundToInt()) else String.format(java.util.Locale.US, "%.1f", v)

// ---- Create ------------------------------------------------------------------------------------

// ---- Small pieces --------------------------------------------------------------------------

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, lines: Int = 1, keyboard: KeyboardType = KeyboardType.Text) {
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value, onChange,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
        singleLine = lines == 1, minLines = lines, cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().cardSurface(shape).padding(horizontal = 14.dp, vertical = 12.dp)) {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                inner()
            }
        },
    )
}

@Composable
private fun SelectChip(label: String, on: Boolean, onClick: () -> Unit) =
    FilterChip(on, onClick, { Text(label, maxLines = 1) })

@Composable
private fun SmallTag(label: String) {
    Text(label, Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).hairline(RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
}

@Composable
private fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        Switch(on, onChange)
    }
}

@Composable
private fun Tabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) = Segmented(labels, selected, onSelect)

@Composable
private fun Chip(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.cardSurface(shape).clickable(role = Role.Button, onClick = onClick).pressSquish().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
    }
}
