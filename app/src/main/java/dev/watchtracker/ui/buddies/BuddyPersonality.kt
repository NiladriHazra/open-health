package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Subject
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.buddy.*
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.Slider
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlin.math.roundToInt

private enum class VoicePage(val title: String) {
    OVERVIEW("Personality"), PERSONA("Select a personality"), TONE("Tone"), DETAIL("Detail"), CUSTOM("Communication preferences"),
}

/** Edit a single buddy. Preview messages are local examples and never enter the chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuddyPersonalitySheet(buddy: Buddy, actions: BuddyActions, onDismiss: () -> Unit) {
    var page by rememberSaveable(buddy.id) { mutableStateOf(VoicePage.OVERVIEW) }
    // Profile may pass a snapshot of its selected buddy. Keep the saved values in sync here
    // so editing a second option does not overwrite the previous choice.
    var persona by rememberSaveable(buddy.id) { mutableStateOf(buddy.personality.persona) }
    var tone by rememberSaveable(buddy.id) { mutableStateOf(buddy.personality.tone) }
    var detail by rememberSaveable(buddy.id) { mutableStateOf(buddy.personality.detail) }
    var custom by rememberSaveable(buddy.id) { mutableStateOf(buddy.personality.custom) }
    val saved = BuddyPersonality(tone = tone, detail = detail, custom = custom, persona = persona)
    fun save(value: BuddyPersonality) {
        actions.saveBuddy(buddy.copy(personality = value))
        persona = value.persona
        tone = value.tone
        detail = value.detail
        custom = value.custom
        page = VoicePage.OVERVIEW
    }
    val overview = page == VoicePage.OVERVIEW
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        BackHandler(enabled = !overview) { page = VoicePage.OVERVIEW }
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(
                    onClick = { if (overview) onDismiss() else page = VoicePage.OVERVIEW },
                    modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(if (overview) Icons.Filled.Close else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        if (overview) "Close" else "Back", tint = Palette.textPrimary)
                }
                Text(page.title, Modifier.padding(horizontal = 44.dp), style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary, textAlign = TextAlign.Center)
            }
            AnimatedContent(page, transitionSpec = {
                fadeIn(tween(190, delayMillis = 60)) togetherWith fadeOut(tween(110))
            }, label = "Personality page") { current ->
                when (current) {
                    VoicePage.OVERVIEW -> VoiceOverview(buddy, saved) { page = it }
                    VoicePage.PERSONA -> PersonalityCarousel(buddy, saved, setup = false, onSave = ::save)
                    VoicePage.CUSTOM -> CommunicationEditor(saved.custom) { save(saved.copy(custom = it)) }
                    VoicePage.TONE, VoicePage.DETAIL -> VoiceSlider(buddy, current, saved, ::save)
                }
            }
        }
    }
}

@Composable
private fun VoiceOverview(buddy: Buddy, saved: BuddyPersonality, open: (VoicePage) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 22.dp)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BuddyAvatar(buddy, 62.dp)
            Spacer(Modifier.height(8.dp))
            Text(buddy.name, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text("Choose how I respond to you.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        PreferenceRow(Icons.Outlined.FormatQuote, saved.persona.label, saved.persona.description) { open(VoicePage.PERSONA) }
        Spacer(Modifier.height(18.dp))
        Text("Tone & detail", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        PreferenceRow(Icons.Outlined.FormatQuote, saved.tone.label, "Tone") { open(VoicePage.TONE) }
        Spacer(Modifier.height(6.dp))
        PreferenceRow(Icons.Outlined.Subject, saved.detail.label, "Detail") { open(VoicePage.DETAIL) }
        Spacer(Modifier.height(20.dp))
        PreferenceRow(Icons.Outlined.Edit, "Communication preferences", saved.custom.ifBlank { "Add your own instructions" }) {
            open(VoicePage.CUSTOM)
        }
    }
}

@Composable
private fun PreferenceRow(icon: ImageVector, title: String, caption: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    Row(Modifier.fillMaxWidth().shadow(2.dp, shape, ambientColor = Color.Black.copy(.06f), spotColor = Color.Black.copy(.08f))
        .background(Palette.surface).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Palette.textPrimary, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(caption, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Chevron(Palette.textSecondary)
    }
}

@Composable
private fun VoiceSlider(buddy: Buddy, page: VoicePage, saved: BuddyPersonality, save: (BuddyPersonality) -> Unit) {
    val toneMode = page == VoicePage.TONE
    val labels = if (toneMode) BuddyTone.entries.map { it.label } else BuddyDetail.entries.map { it.label }
    val initial = if (toneMode) saved.tone.ordinal else saved.detail.ordinal
    var index by rememberSaveable(buddy.id, page) { mutableIntStateOf(initial) }
    val draft = if (toneMode) saved.copy(tone = BuddyTone.entries[index]) else saved.copy(detail = BuddyDetail.entries[index])
    val haptic = LocalHapticFeedback.current
    fun select(i: Int) {
        if (i != index) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        index = i
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (toneMode) "How should ${buddy.name} sound?" else "How much detail do you want?",
                Modifier.padding(vertical = 16.dp, horizontal = 20.dp), color = Palette.textPrimary,
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BuddyAvatar(buddy, 30.dp)
                Spacer(Modifier.width(8.dp))
                Text("Example reply", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
            Crossfade(draft, animationSpec = tween(180), label = "Reply preview") { personality ->
                Column(Modifier.fillMaxWidth().heightIn(min = 188.dp).padding(top = 10.dp, end = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    exampleMessages(personality).forEach { sentence ->
                        Text(sentence, modifier = Modifier.clip(RoundedCornerShape(17.dp, 17.dp, 17.dp, 5.dp))
                            .background(Brush.horizontalGradient(listOf(Palette.surface, Color(buddy.color.hex).copy(.13f))))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                            color = Palette.textPrimary, style = MaterialTheme.typography.bodyLarge, lineHeight = 22.sp)
                    }
                }
            }
            Text(labels[index], modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text(if (toneMode) when (draft.tone) {
                BuddyTone.GENTLE -> "I’ll listen first and offer encouragement."
                BuddyTone.NEUTRAL -> "I’ll balance encouragement with practical advice."
                BuddyTone.DIRECT -> "I’ll get straight to the next step."
            } else when (draft.detail) {
                BuddyDetail.CONCISE -> "I’ll keep the answer short and focused."
                BuddyDetail.MODERATE -> "I’ll give you a clear answer and a little context."
                BuddyDetail.DETAILED -> "I’ll explain the reasoning and include specific examples."
            }, Modifier.padding(vertical = 8.dp, horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = Palette.textSecondary)
            Slider(index.toFloat(), { select(it.roundToInt()) }, valueRange = 0f..labels.lastIndex.toFloat(),
                steps = labels.size - 2, modifier = Modifier.semantics {
                    contentDescription = page.title
                    stateDescription = labels[index]
                }, tint = Palette.surfaceHigh)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(0, labels.lastIndex).forEach { i ->
                    Text(labels[i], Modifier.clickable(role = Role.Button) { select(i) }.padding(vertical = 10.dp, horizontal = 4.dp),
                        style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
            }
        }
        SaveVoiceButton(index != initial) { save(draft) }
    }
}

private fun exampleMessages(style: BuddyPersonality): List<String> {
    val messages = when (style.tone) {
        BuddyTone.GENTLE -> listOf("Busy day? It’s okay to start small. 💛", "Pick one habit that feels easy to fit in today.", "Even a minute after breakfast counts. You can build from there when you’re ready.")
        BuddyTone.NEUTRAL -> listOf("Choose one habit to focus on today.", "Try pairing it with something you already do.", "For example, after breakfast, take a minute to write down how you feel. That gives you a regular cue.")
        BuddyTone.DIRECT -> listOf("Pick one habit. Give it one minute.", "Set a clear time for it, like right after breakfast.", "Write down how you feel, then check it off. Keep the same cue tomorrow so it’s easier to repeat.")
    }
    return messages.take(when (style.detail) {
        BuddyDetail.CONCISE -> 1
        BuddyDetail.MODERATE -> 2
        BuddyDetail.DETAILED -> 3
    })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommunicationEditor(initial: String, save: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text("What should I keep in mind?", modifier = Modifier.padding(vertical = 14.dp),
                style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
            Text("These preferences are included when this buddy replies. Leave out sensitive details.",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            BasicTextField(text, { text = it.take(BuddyPersonality.MAX_CUSTOM_LENGTH) }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Palette.surface).padding(16.dp), minLines = 4, maxLines = 8,
                cursorBrush = SolidColor(Palette.accent), textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) Text("Use simple language and give me one step at a time.", color = Palette.textMuted)
                        inner()
                    }
                })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ text = "" }, enabled = text.isNotEmpty()) { Text("Clear", color = Palette.textSecondary) }
                Spacer(Modifier.weight(1f))
                Text("${text.length} / ${BuddyPersonality.MAX_CUSTOM_LENGTH}", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Use bullet points.", "Skip emojis.", "Ask one question at a time.", "Use metric units.").forEach { idea ->
                    val next = listOf(text.trim(), idea).filter { it.isNotEmpty() }.joinToString(" ")
                    if (idea !in text && next.length <= BuddyPersonality.MAX_CUSTOM_LENGTH) {
                        GlassTextButton({ text = next }) { Text(idea) }
                    }
                }
            }
        }
        SaveVoiceButton(text.trim() != initial) { save(text.trim()) }
    }
}

@Composable
private fun SaveVoiceButton(enabled: Boolean, save: () -> Unit) {
    Button(onClick = save, enabled = enabled, modifier = Modifier.ownRow().padding(top = 12.dp).height(42.dp)) {
        Text("Save", style = MaterialTheme.typography.titleMedium)
    }
}
