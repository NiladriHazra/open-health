package dev.watchtracker.ui.screens

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.WaveText
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.data.agent.isMealReview
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.random.Random

private fun seconds(ms: Long) = if (ms < 60_000) String.format(Locale.US, "%.1fs", ms / 1000.0) else "${ms / 60_000}m ${(ms % 60_000) / 1000}s"

/** Display only the app's recorded context summaries and tool events. */
@Composable
internal fun ThoughtBlock(steps: List<String>, thoughtMs: Long?, buddy: dev.watchtracker.domain.buddy.Buddy? = null) {
    val working = thoughtMs == null
    val expanded = rememberAtomExpandedSteps()
    var manuallyOpen by rememberSaveable(expanded) { mutableStateOf<Boolean?>(null) }
    val open = manuallyOpen ?: expanded
    val reduced = !dev.watchtracker.ui.buddies.LocalBuddyMotion.current || rememberReduceMotion()
    val turn by animateFloatAsState(if (open) 180f else 0f, tween(if (reduced) 0 else 180), label = "Activity")
    val tone = if (working) Palette.textPrimary else Palette.textSecondary
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .then(if (steps.isEmpty()) Modifier else Modifier
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .clickable(role = Role.Button, onClickLabel = if (open) "Hide steps" else "Show steps") { manuallyOpen = !open })
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val label = when {
                working -> steps.lastOrNull() ?: "Thinking"
                steps.size == 1 -> "Activity · 1 step"
                else -> "Activity · ${steps.size} steps"
            }
            if (working) dev.watchtracker.ui.atom.Atom(size = 32.dp, color = buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY,
                motion = if (steps.size > 1) dev.watchtracker.ui.atom.AtomMotion.READING else dev.watchtracker.ui.atom.AtomMotion.THINK,
                appear = false, animated = !reduced)
            if (working) WaveText(label, Modifier.weight(1f).padding(start = 2.dp), style = MaterialTheme.typography.titleSmall)
            else Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, color = tone)
            if (working) ActivityElapsed(!reduced)
            else if (thoughtMs != null && thoughtMs > 0) ActivityDuration(thoughtMs)
            if (steps.isNotEmpty()) {
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(19.dp).graphicsLayer { rotationZ = turn }, tint = tone)
            }
        }
        AnimatedVisibility(open && steps.isNotEmpty(),
            enter = if (reduced) androidx.compose.animation.EnterTransition.None else expandVertically() + fadeIn(),
            exit = if (reduced) androidx.compose.animation.ExitTransition.None else shrinkVertically() + fadeOut()) {
            Column {
                steps.forEachIndexed { i, step ->
                    StepLine(step, first = i == 0, last = i == steps.lastIndex, live = working && i == steps.lastIndex)
                }
            }
        }
    }
}

@Composable
private fun ActivityElapsed(visible: Boolean) {
    // Leave the start time in composition while the keyboard is open. No ticking while editing.
    val started = remember { android.os.SystemClock.elapsedRealtime() }
    if (!visible) return
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(started) {
        while (true) {
            elapsed = android.os.SystemClock.elapsedRealtime() - started
            delay(1000)
        }
    }
    if (elapsed >= 1000L) ActivityDuration(elapsed)
}

@Composable
private fun ActivityDuration(ms: Long) {
    Text(seconds(ms), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = Palette.textSecondary)
}

private fun activityStepIcon(text: String): Pair<ImageVector, Color> = when {
    "photo" in text || "image" in text -> Icons.Outlined.Photo to Color(0xFF5B8DEF)
    "pdf" in text || "file" in text || "journal" in text -> Icons.Outlined.Description to Color(0xFF7C8AA5)
    "sleep" in text || "asleep" in text || "night" in text -> Icons.Outlined.Bedtime to Color(0xFF7B6CF0)
    "food" in text || "meal" in text || "kcal" in text -> Icons.Outlined.Restaurant to Color(0xFFF08A3C)
    "water" in text || "hydrat" in text -> Icons.Outlined.WaterDrop to Color(0xFF38A8E8)
    "goal" in text -> Icons.Outlined.Flag to Color(0xFF26B586)
    "recall" in text || "memor" in text -> Icons.Outlined.History to Color(0xFF8E7BEF)
    "routine" in text || "remind" in text || "check-in" in text || "alarm" in text -> Icons.Outlined.Schedule to Color(0xFFE8A026)
    "workout" in text || "training" in text -> Icons.Outlined.FitnessCenter to Color(0xFFF0653A)
    "heart" in text || "hrv" in text || "recovery" in text || "bpm" in text -> Icons.Outlined.FavoriteBorder to Color(0xFFE8556A)
    "step" in text -> Icons.AutoMirrored.Outlined.DirectionsWalk to Color(0xFF26B586)
    "compar" in text || "trend" in text || "activit" in text || "strain" in text -> Icons.Outlined.ShowChart to Color(0xFF3E8BF7)
    "asking" in text || "buddy" in text -> Icons.Outlined.ChatBubbleOutline to Color(0xFF38A8E8)
    else -> Icons.Outlined.Search to Color(0xFF7C8AA5)
}

@Composable
private fun StepLine(text: String, first: Boolean, last: Boolean, live: Boolean) {
    val (icon, tint) = remember(text) { activityStepIcon(text.lowercase()) }
    val line = Palette.divider
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(28.dp).fillMaxHeight().drawBehind {
            drawLine(line, Offset(center.x, if (first) center.y else 0f), Offset(center.x, if (last) center.y else size.height), 1.5.dp.toPx())
        }, contentAlignment = Alignment.Center) { dev.watchtracker.ui.workout.GlyphTile(icon, tint, 28.dp) }
        Text(text, Modifier.weight(1f).padding(vertical = 9.dp), style = TextStyle(
            fontFamily = Body, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
            color = if (live) Palette.textPrimary else Palette.textSecondary)
    }
}

/**
 * What Atom just did in the app, one checked line each ("Logged dal to Lunch, 220 kcal"), in a
 * quiet card that grows as each tool finishes.
 */
@Composable
internal fun ActionList(actions: List<String>) {
    if (actions.isEmpty()) return
    if (actions.any(::isMealReview)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { action ->
                if (isMealReview(action)) MealReviewCard(action)
                else ActionList(listOf(action))
            }
        }
        return
    }
    val shape = RoundedCornerShape(16.dp)
    val done = if (Palette.isDark) Color(0xFF69DDB5) else Color(0xFF147859)
    Column(
        Modifier.fillMaxWidth().easeHeight().cardSurface(shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(done.copy(.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, Modifier.size(17.dp), tint = done)
                }
                Spacer(Modifier.width(10.dp))
                Text(a, style = TextStyle(fontFamily = Body, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp), color = Palette.textPrimary)
            }
        }
    }
}

/** Where the answer's data came from: small numbered chips under the reply. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceChips(sources: List<String>) {
    if (sources.isEmpty()) return
    Column(Modifier.padding(top = 10.dp)) {
        Text("Sources", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            sources.forEachIndexed { i, s ->
                val shape = RoundedCornerShape(50)
                Row(
                    Modifier.cardSurface(shape).padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(s, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, fontWeight = FontWeight.Medium), color = Palette.textSecondary)
                }
            }
        }
    }
}

/**
 * A chat row that deletes in two steps, after React Bits' delete micro-interactions: the X grows
 * into a red "Delete" pill (tap again within 3 s to confirm), then the row shreds into strips
 * that fall away while the space closes.
 */
@Composable
internal fun ShredDeleteRow(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var armed by remember { mutableStateOf(false) }
    var shredding by remember { mutableStateOf(false) }
    val fall = remember { Animatable(0f) }
    var heightPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    LaunchedEffect(armed) { if (armed) { delay(3000); armed = false } }
    LaunchedEffect(shredding) {
        if (shredding) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            fall.animateTo(1f, tween(620, easing = CubicBezierEasing(0.55f, 0f, 1f, 0.45f)))
            onDelete()
        }
    }
    val seeds = remember { List(12) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    val collapse = ((fall.value - 0.55f) / 0.45f).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { if (!shredding) heightPx = it.height }
            .then(if (shredding && heightPx > 0) Modifier.height(with(density) { (heightPx * (1 - collapse)).toDp() }) else Modifier),
    ) {
        Row(Modifier.graphicsLayer { alpha = if (shredding) (1f - fall.value * 3f).coerceIn(0f, 1f) else 1f }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { content() }
            val red = Color(0xFFE5484D)
            val w by animateFloatAsState(if (armed) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 520f), label = "arm")
            Box(
                Modifier
                    .padding(start = 6.dp)
                    .height(32.dp)
                    .width((32 + 46 * w).dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (w > 0.02f) red.copy(alpha = 0.12f + 0.88f * w) else Color.Transparent)
                    .clickable(role = Role.Button, onClickLabel = if (armed) "Confirm delete" else "Delete chat") {
                        if (armed) shredding = true else { armed = true; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                    }
                    .pressSquish(),
                contentAlignment = Alignment.Center,
            ) {
                if (w < 0.5f) {
                    Icon(Icons.Filled.Close, "Delete chat", Modifier.size(16.dp).graphicsLayer { rotationZ = 90f * w; alpha = 1 - w * 2 }, tint = Palette.textMuted)
                } else {
                    Text("Delete", Modifier.graphicsLayer { alpha = (w - 0.5f) * 2 }, style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1)
                }
            }
        }
        if (shredding) {
            val strip = Palette.surfaceHigh
            Canvas(Modifier.matchParentSize()) {
                val n = seeds.size
                val sw = size.width / n
                for (i in 0 until n) {
                    val (a, b, c) = seeds[i]
                    val delayT = (fall.value - a * 0.25f).coerceIn(0f, 1f)
                    val dy = delayT * delayT * size.height * (2.2f + b)
                    val rot = (c - 0.5f) * 40f * delayT
                    val alpha = (1f - delayT * 1.2f).coerceIn(0f, 1f)
                    rotate(rot, Offset(i * sw + sw / 2, dy + size.height / 2)) {
                        drawRoundRect(strip.copy(alpha = alpha), Offset(i * sw + 1f, dy), Size(sw - 2f, size.height), CornerRadius(3.dp.toPx()))
                    }
                }
            }
        }
    }
}

/**
 * Past chats in a panel from the left: a title with a solid "New chat" pill, a search field,
 * chats grouped by day with the open one marked, and a footer with what Atom remembers.
 */
@Composable
internal fun ChatDrawer(
    open: Boolean,
    conversations: List<dev.watchtracker.data.Conversation>,
    currentId: String?,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
    }
    AnimatedVisibility(
        open,
        enter = androidx.compose.animation.slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 420f)) { -it },
        exit = androidx.compose.animation.slideOutHorizontally(tween(220)) { -it },
    ) {
        androidx.activity.compose.BackHandler(onBack = onDismiss)
        var query by rememberSaveable { mutableStateOf("") }
        val shape = RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp)
        Column(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.86f)
                .shadow(24.dp, shape)
                .clip(shape)
                .background(Palette.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Atom(size = 30.dp, expression = AtomExpression.HAPPY, motion = AtomMotion.IDLE, appear = false)
                Spacer(Modifier.width(10.dp))
                Text("Chats", Modifier.weight(1f), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp), color = Palette.textPrimary)
                GlassTextButton({ onNew(); onDismiss() }, prominent = true) {
                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp), tint = Palette.background)
                    Spacer(Modifier.width(4.dp))
                    Text("New chat", style = TextStyle(fontFamily = Body, fontSize = 13.sp, fontWeight = FontWeight.SemiBold), color = Palette.background)
                }
            }
            Spacer(Modifier.height(14.dp))
            val searchShape = RoundedCornerShape(14.dp)
            Row(
                Modifier.fillMaxWidth().clip(searchShape).background(Palette.surface).hairline(searchShape).padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = Palette.textMuted)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search chats", style = TextStyle(fontFamily = Body, fontSize = 15.sp), color = Palette.textMuted)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(fontFamily = Body, fontSize = 15.sp, color = Palette.textPrimary), cursorBrush = SolidColor(Palette.textPrimary), modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(6.dp))
            val shown = conversations.filter { query.isBlank() || it.title.contains(query, true) || it.messages.any { m -> m.text.contains(query, true) } }
            if (shown.isEmpty()) {
                Spacer(Modifier.height(24.dp))
                Text(if (conversations.isEmpty()) "Your chats with Atom show up here." else "No chats match.", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            val zone = java.time.ZoneId.systemDefault()
            val today = java.time.LocalDate.now(zone)
            fun group(c: dev.watchtracker.data.Conversation): String {
                val d = java.time.Instant.ofEpochMilli(c.updatedAt).atZone(zone).toLocalDate()
                return when { d == today -> "Today"; d == today.minusDays(1) -> "Yesterday"; d > today.minusDays(7) -> "Previous 7 days"; else -> "Earlier" }
            }
            val timeFmt = java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US)
            val dateFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.US)
            LazyColumn(Modifier.weight(1f)) {
                shown.groupBy(::group).forEach { (label, items) ->
                    item(key = "h_$label") {
                        Text(label, Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
                    }
                    items(items.size, key = { items[it].id }) { k ->
                        val c = items[k]
                        val at = java.time.Instant.ofEpochMilli(c.updatedAt).atZone(zone)
                        val selected = c.id == currentId
                        ShredDeleteRow(onDelete = { onDelete(c.id) }) {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) Palette.surfaceHigh else Color.Transparent)
                                    .clickable(role = Role.Button) { onOpen(c.id); onDismiss() }
                                    .padding(start = 10.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selected) Box(Modifier.size(6.dp).clip(CircleShape).background(Palette.textPrimary)) else Spacer(Modifier.size(6.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.title, style = TextStyle(fontFamily = Body, fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        (c.messages.lastOrNull { !it.fromUser }?.text ?: "").replace("**", "").lines().firstOrNull().orEmpty(),
                                        style = TextStyle(fontFamily = Body, fontSize = 13.sp),
                                        color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(if (at.toLocalDate() == today) timeFmt.format(at) else dateFmt.format(at), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}
