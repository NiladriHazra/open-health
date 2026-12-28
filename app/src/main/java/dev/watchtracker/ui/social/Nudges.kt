package dev.watchtracker.ui.social

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Park
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.social.SocialException
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.Friend
import dev.watchtracker.domain.social.Me
import dev.watchtracker.domain.social.Nudge
import dev.watchtracker.domain.social.NudgePresets
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

internal fun cheerIcon(key: String?): ImageVector = when (key) {
    "clap" -> Icons.Outlined.Celebration
    "fire" -> Icons.Outlined.LocalFireDepartment
    "strong" -> Icons.Outlined.FitnessCenter
    "heart" -> Icons.Outlined.Favorite
    else -> Icons.Outlined.ThumbUp
}

internal val CheerGold = Color(0xFFD4A23A)

// ---- Inbox --------------------------------------------------------------------------------------

/**
 * One nudge or cheer: who and when, their words as the hero (two lines, never cut mid-word), an
 * unread edge, and one-tap answers. Swipe it away to clear it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NudgeCard(
    n: Nudge,
    canReply: Boolean,
    repo: SocialRepository,
    onNudgeBack: () -> Unit,
    say: (String) -> Unit,
    full: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val tint = tintOf(n.from.color)
    var answered by remember(n.id) { mutableStateOf<String?>(null) }
    fun answer(label: String, block: suspend () -> Result<*>) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        answered = label
        scope.launch { block().onFailure { answered = null; say(friendlyError(it, n.from.name)) } }
    }
    SwipeToClear(onClear = { scope.launch { repo.clearNudges(listOf(n.id)) } }) {
        SoftCard(edge = if (n.read) null else tint.copy(alpha = 0.55f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAtom(n.from, 38.dp, expression = if (n.cheer) AtomExpression.LOVE else AtomExpression.WINK)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        n.from.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (n.read) FontWeight.SemiBold else FontWeight.Bold),
                        color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(if (n.cheer) "Cheered your day" else "Nudged you", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                }
                ago(n.at)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted) }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                if (n.cheer) {
                    IconDisc(cheerIcon(n.preset), CheerGold, 30.dp)
                    Spacer(Modifier.width(10.dp))
                }
                val hero = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.2).sp)
                if (full) Text(n.message, Modifier.weight(1f), style = hero, color = Palette.textPrimary)
                else WordClampText(n.message, hero, Palette.textPrimary, 2, Modifier.weight(1f))
            }
            if (canReply) {
                Spacer(Modifier.height(14.dp))
                AnimatedContent(answered, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "answer") { done ->
                    if (done != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Palette.good)
                            Spacer(Modifier.width(6.dp))
                            Text("$done sent to ${n.from.name}", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NudgePresets.replies.filter { !n.cheer || it.first == "thanks" }.forEach { (key, words) ->
                                ReplyPill(words) { answer(words) { repo.nudge(n.from.userId, key, null) } }
                            }
                            ReplyPill("Nudge back", Icons.Outlined.NotificationsActive) { onNudgeBack() }
                            ReplyPill(null, Icons.Outlined.Favorite, "Cheer back") { answer("A cheer") { repo.cheer(n.from.userId, "heart", LocalDate.now()) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyPill(label: String?, icon: ImageVector? = null, description: String? = null, onClick: () -> Unit) =
    GlassCapsule(onClick, minHeight = 38.dp, padding = PaddingValues(horizontal = 13.dp, vertical = 8.dp), gap = 6.dp) {
        if (icon != null) Icon(icon, description, Modifier.size(15.dp))
        if (label != null) Text(label, maxLines = 1)
    }

/** Every nudge and cheer received, full text, swipe or clear all. */
@Composable
internal fun NudgeHistorySheet(nudges: List<Nudge>, friends: List<Friend>, repo: SocialRepository, onNudgeBack: (String) -> Unit, onDismiss: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    Sheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Nudges", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
                Text("Swipe one away to clear it", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            if (nudges.isNotEmpty()) PillButton("Clear all", filled = false) { scope.launch { repo.clearNudges(null) }; onDismiss() }
        }
        Spacer(Modifier.height(16.dp))
        if (nudges.isEmpty()) {
            Text("Nothing here yet", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        nudges.forEach { n ->
            NudgeCard(n, friends.any { it.person.userId == n.from.userId }, repo, onNudgeBack = { onNudgeBack(n.from.userId) }, say = say, full = true)
            Spacer(Modifier.height(10.dp))
        }
    }
}

internal fun friendlyError(e: Throwable, name: String): String = when ((e as? SocialException)?.code) {
    "slow_down" -> "$name has plenty of nudges for now. Try again in a bit"
    "not_friends" -> "You and $name aren't friends anymore"
    else -> e.message ?: "That didn't go through. Try again"
}

// ---- Sending ------------------------------------------------------------------------------------

private data class Preset(val key: String, val words: String, val icon: ImageVector, val tint: Color, val hint: String, val score: Int)

/** Each preset with a hint drawn from what the friend shares and the time of day, most fitting first. */
private fun presets(f: Friend, hour: Int): List<Preset> {
    val today = f.day(LocalDate.now())
    val lastNight = today?.sleepMin ?: f.days.lastOrNull { it.sleepMin != null }?.sleepMin
    val steps = today?.steps
    val worked = (today?.workouts ?: 0) > 0 || today?.workoutList?.isNotEmpty() == true
    val evening = hour >= 21 || hour < 2
    val move = when {
        steps != null && steps < 6000 && hour >= 12 -> Preset("move", "Time to move", Icons.AutoMirrored.Outlined.DirectionsWalk, StepsColor, "Only ${grouped(steps)} steps so far", 9)
        steps != null && steps >= 10_000 -> Preset("move", "Time to move", Icons.AutoMirrored.Outlined.DirectionsWalk, StepsColor, "Already past 10k today", 1)
        else -> Preset("move", "Time to move", Icons.AutoMirrored.Outlined.DirectionsWalk, StepsColor, "A short walk helps", 4)
    }
    val bed = when {
        evening -> Preset("bed", "Go to bed", Icons.Outlined.Bedtime, SleepColor, "It's getting late", 10)
        lastNight != null && lastNight < 420 -> Preset("bed", "Go to bed", Icons.Outlined.Bedtime, SleepColor, "Slept ${sleepText(lastNight)} last night", 6)
        else -> Preset("bed", "Go to bed", Icons.Outlined.Bedtime, SleepColor, "For an early night", 2)
    }
    val proud = when {
        worked -> Preset("proud", "Nice work", Icons.Outlined.ThumbUp, CheerGold, "After today's workout", 11)
        (today?.recovery ?: 0) >= 67 -> Preset("proud", "Nice work", Icons.Outlined.ThumbUp, CheerGold, "Recovery is green", 7)
        (steps ?: 0) >= 10_000 -> Preset("proud", "Nice work", Icons.Outlined.ThumbUp, CheerGold, "10k steps done", 8)
        else -> Preset("proud", "Nice work", Icons.Outlined.ThumbUp, CheerGold, "Cheer them on", 3)
    }
    val breathe = if ((today?.stress ?: 0.0) >= 2.0) Preset("breathe", "Take a breather", Icons.Outlined.SelfImprovement, Color(0xFFD9871E), "Stress is high today", 8)
    else Preset("breathe", "Take a breather", Icons.Outlined.SelfImprovement, Color(0xFFD9871E), "A calm minute", 2)
    val water = Preset("water", "Drink some water", Icons.Outlined.WaterDrop, Palette.strain, "A quick refill", if (hour in 11..18) 3 else 1)
    val outside = Preset("outside", "Get some fresh air", Icons.Outlined.Park, Palette.recovery, if (hour in 8..17) "Daylight helps sleep" else "A few minutes outdoors", if (hour in 8..17) 3 else 1)
    return listOf(move, bed, proud, breathe, water, outside).sortedByDescending { it.score }
}

/**
 * Nudging a friend: their Atom and today's rings on top (what you're nudging about), presets as
 * cards with a hint that fits their day, your own words, and how it will look on their phone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NudgeComposer(friend: Friend, me: Me, repo: SocialRepository, onDismiss: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val options = remember(friend) { presets(friend, LocalTime.now().hour) }
    var preset by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val fly = remember { Animatable(0f) }
    val message = text.trim().ifBlank { null } ?: NudgePresets.text(preset)
    val today = friend.day(LocalDate.now())
    Sheet(onDismiss) {
        // Who and what about.
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAtom(friend.person, 52.dp, expression = AtomExpression.GLANCE)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Nudge ${friend.person.name}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(todayLine(friend), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (friend.sharesWithMe.isNotEmpty() && !friend.paused) DayRings(today, 48.dp, 4.5.dp)
            }
        }
        Spacer(Modifier.height(16.dp))
        // Presets, two to a row, all the same height.
        options.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEachIndexed { i, p ->
                    PresetCard(p, on = preset == p.key, suggested = row == 0 && i == 0 && p.score >= 6, modifier = Modifier.weight(1f)) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        preset = if (preset == p.key) null else p.key
                        if (preset != null) text = ""
                        error = null
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        SoftField(text, { text = it.take(120); if (it.isNotBlank()) preset = null; error = null }, "Or say it your way", capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default, singleLine = false)
        Text("${text.length}/120", Modifier.fillMaxWidth().padding(top = 4.dp, end = 6.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.End)

        // Exactly what lands on their phone.
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text("On ${friend.person.name}'s phone", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            NotificationPreview(me, message)
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PillButton(
                if (sent) "Sent" else "Send nudge",
                Modifier.ownRow().height(42.dp),
                icon = if (sent) Icons.Filled.Check else null,
                busy = busy, enabled = message != null || sent,
            ) {
                if (sent || message == null) return@PillButton
                busy = true
                error = null
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    repo.nudge(friend.person.userId, preset.takeIf { text.isBlank() }, text.trim().ifBlank { null })
                        .onSuccess {
                            busy = false
                            sent = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            fly.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                            say("Nudge sent to ${friend.person.name}")
                            delay(250)
                            onDismiss()
                        }
                        .onFailure { busy = false; error = friendlyError(it, friend.person.name) }
                }
            }
            // The little send glyph that flies off when it goes.
            if (!sent || fly.value < 1f) {
                Icon(
                    Icons.AutoMirrored.Outlined.Send, null,
                    Modifier.align(Alignment.CenterStart).padding(start = 22.dp).size(18.dp)
                        .graphicsLayer { translationX = fly.value * 260.dp.toPx(); translationY = -fly.value * 70.dp.toPx() }
                        .alpha(if (busy) 0f else 1f - fly.value).rotate(-20f * fly.value),
                    tint = if (message != null) Palette.background else Palette.textMuted,
                )
            }
        }
        Text(
            "Up to 6 nudges an hour to each friend",
            Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.Center,
        )
    }
}

/** "4,200 steps and 6h 35m of sleep today", from what they share. */
private fun todayLine(f: Friend): String {
    if (f.paused) return "Sharing paused for now"
    val d = f.day(LocalDate.now()) ?: return if (f.sharesWithMe.isEmpty()) "Not sharing with you yet" else "Nothing shared for today yet"
    val parts = listOfNotNull(
        d.steps?.let { "${grouped(it)} steps" },
        d.sleepMin?.let { "${sleepText(it)} sleep" },
        d.recovery?.let { "$it% recovery" },
    ).take(2)
    return if (parts.isEmpty()) "Nothing shared for today yet" else parts.joinToString(", ") + " today"
}

@Composable
private fun PresetCard(p: Preset, on: Boolean, suggested: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Column(
        modifier.height(118.dp)
            .cardSurface(shape)
            .border(2.dp, if (on) p.tint else Color.Transparent, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(p.icon, p.tint, 36.dp, filled = on)
            Spacer(Modifier.weight(1f))
            if (suggested) Tag("Suggested", p.tint, p.tint.copy(alpha = 0.12f))
        }
        Spacer(Modifier.weight(1f))
        Text(p.words, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A system notification as the friend will see it: app, time, your name, your words. */
@Composable
private fun NotificationPreview(me: Me, message: String) {
    val shape = dev.watchtracker.ui.components.CardShape
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Palette.surfaceHigh).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.surface), contentAlignment = Alignment.Center) { PersonAtom(me.person, 28.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Open Health  now", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            Text(me.person.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("Reply", style = MaterialTheme.typography.labelLarge, color = Palette.accent)
                Text("On it", style = MaterialTheme.typography.labelLarge, color = Palette.accent)
            }
        }
    }
}

/** Unread first, then the newest; the inbox shows three and "See all" opens the rest. */
internal fun inboxOrder(nudges: List<Nudge>): List<Nudge> = nudges.sortedWith(compareBy<Nudge> { it.read }.thenByDescending { it.at })

/**
 * Swipe left to clear. The "Clear" wash only shows while dragging, so the card's rounded corners
 * stay clean; past a third of the width it commits with a tick.
 */
@Composable
internal fun SwipeToClear(onClear: () -> Unit, content: @Composable () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableStateOf(1f) }
    var armed by remember { mutableStateOf(false) }
    val progress = (-offset.value / width).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
        if (progress > 0f) {
            Box(
                Modifier.matchParentSize().clip(RoundedCornerShape(26.dp)).background(Palette.surfaceHigh.copy(alpha = (progress * 3).coerceAtMost(1f))),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text("Clear", Modifier.padding(end = 22.dp).alpha((progress * 3).coerceAtMost(1f)), style = MaterialTheme.typography.labelLarge, color = if (armed) Palette.textPrimary else Palette.textSecondary)
            }
        }
        Box(
            Modifier.graphicsLayer { translationX = offset.value }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (armed) {
                                offset.animateTo(-width * 1.1f, tween(180))
                                onClear()
                            } else {
                                offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.7f))
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(0f) } },
                ) { change, drag ->
                    change.consume()
                    scope.launch { offset.snapTo((offset.value + drag).coerceIn(-width, 0f)) }
                    val nowArmed = -offset.value > width / 3
                    if (nowArmed != armed) { armed = nowArmed; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
            },
        ) { content() }
    }
}
