package dev.watchtracker.ui.buddies

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.Focus
import dev.watchtracker.domain.buddy.Routine
import dev.watchtracker.domain.buddy.ToolGroup
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID

/** A ready-made buddy idea: fills every step so the user only tweaks. */
private data class BuddyIdea(
    val name: String,
    val role: String,
    val icon: ImageVector,
    val color: AtomColor,
    val focus: Set<Focus>,
    val tools: Set<ToolGroup>,
    val tone: String,
    val how: String,
    val checkIn: LocalTime?,
)

private val IDEAS = listOf(
    BuddyIdea("Run Coach", "Gets you to your first 10K", Icons.AutoMirrored.Outlined.DirectionsRun, AtomColor.PEACH, setOf(Focus.TRAINING, Focus.RECOVERY, Focus.HEART), setOf(ToolGroup.DATA, ToolGroup.MEMORY, ToolGroup.STATUS), "Direct", "Plans my runs around recovery and keeps me consistent.", LocalTime.of(7, 30)),
    BuddyIdea("Gym Buddy", "Strength, sets and progress", Icons.Outlined.FitnessCenter, AtomColor.SLATE, setOf(Focus.TRAINING, Focus.RECOVERY), setOf(ToolGroup.DATA, ToolGroup.MEMORY, ToolGroup.PROFILE), "Tough love", "Pushes me to train 4 times a week and eat enough protein.", LocalTime.of(17, 0)),
    BuddyIdea("Water Buddy", "Keeps you hydrated", Icons.Outlined.WaterDrop, AtomColor.SKY, setOf(Focus.HYDRATION), setOf(ToolGroup.FOOD, ToolGroup.DATA), "Playful", "Reminds me to drink and logs water when I tell it.", LocalTime.of(12, 0)),
    BuddyIdea("Cut Coach", "Lose fat, keep energy", Icons.Outlined.MonitorWeight, AtomColor.MINT, setOf(Focus.NUTRITION, Focus.WEIGHT, Focus.TRAINING), setOf(ToolGroup.FOOD, ToolGroup.PROFILE, ToolGroup.DATA, ToolGroup.MEMORY), "Direct", "Logs my meals, watches my calories and keeps me in a gentle deficit.", LocalTime.of(20, 0)),
    BuddyIdea("Calm Coach", "Breathing, mood and rest", Icons.Outlined.Spa, AtomColor.BLUSH, setOf(Focus.STRESS, Focus.SLEEP, Focus.HABITS), setOf(ToolGroup.JOURNAL, ToolGroup.DATA, ToolGroup.MEMORY), "Gentle", "Notices stressful days and helps me unwind.", LocalTime.of(21, 0)),
    BuddyIdea("Med Buddy", "Never miss a dose", Icons.Outlined.Medication, AtomColor.LAVENDER, setOf(Focus.MEDICINES, Focus.HEART), setOf(ToolGroup.MEDICINES, ToolGroup.DATA, ToolGroup.MEMORY), "Calm", "Tracks my medicines and supplements and checks in on side effects.", LocalTime.of(9, 0)),
)

private val TONES = listOf("Gentle", "Direct", "Playful", "Tough love", "Calm", "Nerdy")

internal fun Focus.icon(): ImageVector = when (this) {
    Focus.SLEEP -> Icons.Outlined.Bedtime
    Focus.RECOVERY -> Icons.Outlined.Bolt
    Focus.TRAINING -> Icons.Outlined.FitnessCenter
    Focus.HEART -> Icons.Outlined.FavoriteBorder
    Focus.STRESS -> Icons.Outlined.SelfImprovement
    Focus.NUTRITION -> Icons.Outlined.Restaurant
    Focus.HYDRATION -> Icons.Outlined.LocalDrink
    Focus.WEIGHT -> Icons.Outlined.MonitorWeight
    Focus.CYCLE -> Icons.Outlined.Timeline
    Focus.MEDICINES -> Icons.Outlined.Medication
    Focus.HABITS -> Icons.Outlined.EditNote
}

internal fun ToolGroup.icon(): ImageVector = when (this) {
    ToolGroup.FOOD -> Icons.Outlined.Restaurant
    ToolGroup.JOURNAL -> Icons.Outlined.EditNote
    ToolGroup.MEDICINES -> Icons.Outlined.Medication
    ToolGroup.SLEEP_SETUP -> Icons.Outlined.Bedtime
    ToolGroup.STATUS -> Icons.AutoMirrored.Outlined.DirectionsRun
    ToolGroup.PROFILE -> Icons.Outlined.MonitorWeight
    ToolGroup.MEMORY -> Icons.Outlined.Psychology
    ToolGroup.DATA -> Icons.Outlined.Tune
}

private enum class BStep(val title: String, val hint: String) {
    IDEA("What should it help with?", "Start from an idea, or build your own"),
    FACE("Give it a name and a face", "This is who you'll be chatting with"),
    WATCH("What does it watch?", "It reads these from your watch and logs"),
    DO("What can it do for you?", "It acts in the app, only where you allow"),
    VOICE("How should it talk?", "Pick a vibe and when it checks in"),
}

/**
 * Making a buddy, one question at a time, in the same style as starting a group: an idea that
 * fills the rest, a name with a live Atom in the chosen colour, what it watches and what it may
 * do as cards, then its voice and daily check-in, ending on a preview of its first message.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateBuddyFlow(actions: BuddyActions, onDismiss: () -> Unit, onCreated: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    var step by rememberSaveable { mutableStateOf(BStep.IDEA) }
    var forward by remember { mutableStateOf(true) }
    var idea by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(AtomColor.LEMON) }
    var focus by rememberSaveable { mutableStateOf(setOf<Focus>()) }
    var tools by rememberSaveable { mutableStateOf(setOf(ToolGroup.MEMORY, ToolGroup.DATA)) }
    var tone by rememberSaveable { mutableStateOf("Gentle") }
    var how by rememberSaveable { mutableStateOf("") }
    var checkIn by rememberSaveable { mutableStateOf<LocalTime?>(null) }

    fun go(to: BStep) { forward = to.ordinal > step.ordinal; step = to; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun back() = if (step == BStep.IDEA) onDismiss() else go(BStep.entries[step.ordinal - 1])
    BackHandler { back() }
    val canNext = when (step) {
        BStep.FACE -> name.isNotBlank()
        BStep.WATCH -> focus.isNotEmpty()
        else -> true
    }
    val tint = Color(color.hex)

    Box(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back") { back() }
                Row(Modifier.weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    BStep.entries.forEach { s ->
                        val on by animateColorAsState(if (s.ordinal <= step.ordinal) tint else Palette.track, tween(300), label = "seg")
                        Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(50)).background(on))
                    }
                }
                CircleIcon(Icons.Filled.Close, "Close") { onDismiss() }
            }
            AnimatedContent(
                step, Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 4 * dir } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 4 * dir } + fadeOut(tween(180)))
                },
                label = "step",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp)) {
                    Text("Step ${s.ordinal + 1} of ${BStep.entries.size}", style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                    Spacer(Modifier.height(6.dp))
                    Text(s.title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp), color = Palette.textPrimary)
                    Text(s.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
                    Spacer(Modifier.height(22.dp))
                    when (s) {
                        BStep.IDEA -> {
                            IDEAS.chunked(2).forEach { row ->
                                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { i ->
                                        IdeaCard(i, i.name == idea, Modifier.weight(1f)) {
                                            idea = i.name; name = i.name; role = i.role; color = i.color; focus = i.focus; tools = i.tools; tone = i.tone; how = i.how; checkIn = i.checkIn
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            go(BStep.FACE)
                                        }
                                    }
                                }
                            }
                            val shape = RoundedCornerShape(26.dp)
                            Row(
                                Modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
                                    .clickable(role = Role.Button) { idea = null; go(BStep.FACE) }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Atom(size = 40.dp, color = AtomColor.SAND, expression = AtomExpression.CURIOUS, appear = false)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Start from scratch", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                                    Text("You decide everything", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                }
                            }
                        }
                        BStep.FACE -> {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Box(Modifier.size(150.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)))
                                Atom(size = 104.dp, color = color, expression = AtomExpression.HAPPY, motion = AtomMotion.IDLE, appear = false)
                            }
                            Spacer(Modifier.height(18.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                AtomColor.entries.forEach { c ->
                                    val on = c == color
                                    val pop by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 400f), label = "pop")
                                    Box(
                                        Modifier.size(34.dp).scale(1f + 0.15f * pop).clip(CircleShape).background(Color(c.hex))
                                            .border(3.dp * pop, Palette.surface, CircleShape)
                                            .clickable { color = c; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(26.dp))
                            BigField(name, { name = it.take(22) }, "Name it", tint, KeyboardCapitalization.Words)
                            Spacer(Modifier.height(18.dp))
                            BigField(role, { role = it.take(40) }, "What it's for, e.g. Marathon coach", tint, KeyboardCapitalization.Sentences, small = true)
                        }
                        BStep.WATCH -> {
                            Focus.entries.chunked(2).forEach { row ->
                                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { f -> ToggleCard(f.icon(), f.label, f.metrics, f in focus, tint, Modifier.weight(1f)) { focus = if (f in focus) focus - f else focus + f } }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        BStep.DO -> {
                            ToolGroup.entries.forEach { g ->
                                val shape = RoundedCornerShape(24.dp)
                                val on = g in tools
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 10.dp).shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
                                        .clickable(role = Role.Switch) { tools = if (on) tools - g else tools + g; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(38.dp).clip(CircleShape).background(if (on) tint else tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                        Icon(g.icon(), null, Modifier.size(18.dp), tint = if (on) Color.White else deep(tint))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(g.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                    Switch(on, { tools = if (it) tools + g else tools - g })
                                }
                            }
                        }
                        BStep.VOICE -> {
                            Text("Vibe", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { TONES.forEach { t -> PickChip(t, t == tone) { tone = t } } }
                            Spacer(Modifier.height(18.dp))
                            Text("In your words (optional)", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
                            Spacer(Modifier.height(8.dp))
                            BasicTextField(
                                how, { how = it.take(400) },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary), cursorBrush = SolidColor(tint), minLines = 2,
                                decorationBox = { inner ->
                                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface).padding(horizontal = 16.dp, vertical = 14.dp)) {
                                        if (how.isEmpty()) Text("e.g. Plans my runs around recovery, no fluff", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                                        inner()
                                    }
                                },
                            )
                            Spacer(Modifier.height(18.dp))
                            Text("Checks in on its own", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(null to "Only when I ask", LocalTime.of(8, 0) to "Mornings", LocalTime.of(13, 0) to "Midday", LocalTime.of(18, 0) to "Evenings", LocalTime.of(21, 30) to "Bedtime")
                                    .forEach { (t, l) -> PickChip(l, t == checkIn) { checkIn = t } }
                            }
                            Spacer(Modifier.height(24.dp))
                            // Its first message, so the user meets it before creating it.
                            Row(verticalAlignment = Alignment.Top) {
                                Atom(size = 34.dp, color = color, expression = AtomExpression.HAPPY, appear = false)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.clip(RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp)).background(Palette.surface).padding(14.dp)) {
                                    Text(name.ifBlank { "Your buddy" }, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = deep(tint))
                                    Text(
                                        "Hey, I'm ${name.ifBlank { "your new buddy" }}. I'll keep an eye on your ${focus.take(3).joinToString(", ") { it.label.lowercase() }.ifBlank { "health" }}" +
                                            (checkIn?.let { " and check in every day at ${it.toString().take(5)}" } ?: "") + ". Tell me anything.",
                                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val last = step == BStep.VOICE
            val label = when {
                step == BStep.FACE && name.isBlank() -> "Give it a name"
                step == BStep.WATCH && focus.isEmpty() -> "Pick at least one"
                step == BStep.IDEA -> "Start from scratch"
                last -> "Create ${name.ifBlank { "buddy" }}"
                else -> "Continue"
            }
            Button(
                onClick = {
                        if (!last) { go(BStep.entries[step.ordinal + 1]); return@Button }
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val id = "b_" + UUID.randomUUID().toString().take(8)
                        val instructions = "You are ${name.trim()}${role.takeIf { it.isNotBlank() }?.let { ", ${it.trim()}" }.orEmpty()}. " +
                            "Tone: ${tone.lowercase()}. " +
                            (how.trim().takeIf { it.isNotBlank() } ?: "You help with ${focus.joinToString(", ") { it.label.lowercase() }}.") +
                            " Talk like a sharp friend: short, specific, numbers from their data."
                        actions.saveBuddy(
                            Buddy(id, name.trim(), role.trim().ifBlank { focus.joinToString(" and ") { it.label } }, instructions, color, focus, tools,
                                routines = listOfNotNull(checkIn?.let { Routine("r_$id", it, DayOfWeek.entries.toSet(), "Check in with one useful observation from their ${focus.joinToString(", ") { f -> f.label.lowercase() }} data and one small next step.") })),
                        )
                        onCreated(id)
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().heightIn(min = 56.dp),
                enabled = canNext,
            ) { Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)) }
        }
    }
}

private fun deep(c: Color) = c.copy(red = c.red * 0.55f, green = c.green * 0.55f, blue = c.blue * 0.55f)

@Composable
private fun IdeaCard(i: BuddyIdea, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = Color(i.color.hex)
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
            .then(if (on) Modifier.border(2.dp, tint, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp),
    ) {
        Box {
            Atom(size = 46.dp, color = i.color, expression = AtomExpression.HAPPY, appear = false)
            Box(Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(Palette.surface), contentAlignment = Alignment.Center) {
                Icon(i.icon, null, Modifier.size(14.dp), tint = deep(tint))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(i.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        Text(i.role, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToggleCard(icon: ImageVector, title: String, body: String, on: Boolean, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
            .then(if (on) Modifier.border(2.dp, tint, shape) else Modifier)
            .clickable(role = Role.Checkbox) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }.padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(if (on) tint else tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(if (on) Icons.Filled.Check else icon, null, Modifier.size(17.dp), tint = if (on) Color.White else deep(tint))
            }
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Text(body.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BigField(value: String, onChange: (String) -> Unit, hint: String, tint: Color, caps: KeyboardCapitalization, small: Boolean = false) {
    val size = if (small) 18.sp else 28.sp
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth(),
        textStyle = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = size, color = Palette.textPrimary, textAlign = TextAlign.Center),
        singleLine = true, cursorBrush = SolidColor(tint),
        keyboardOptions = KeyboardOptions(capitalization = caps),
        decorationBox = { inner ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) Text(hint, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = size, textAlign = TextAlign.Center), color = Palette.textMuted)
                    inner()
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(if (small) 260.dp else 200.dp).height(2.dp).clip(RoundedCornerShape(50)).background(if (value.isNotEmpty()) tint else Palette.track))
            }
        },
    )
}
