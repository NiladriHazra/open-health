package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.BuddyPersona
import dev.watchtracker.domain.buddy.BuddyPersonality
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class BuddySetupStarter(val title: String, val prompt: String, val icon: ImageVector)

private val starters = listOf(
    BuddySetupStarter("Plan a workout", "Suggest a 20-minute workout for today.", Icons.Outlined.FitnessCenter),
    BuddySetupStarter("Review sleep", "How did I sleep this week compared with last week?", Icons.Outlined.Bedtime),
    BuddySetupStarter("Log a meal", "Help me log a meal. Ask me what I ate and the serving sizes.", Icons.Outlined.Restaurant),
    BuddySetupStarter("Compare activity", "How have my daily steps changed this month?", Icons.Outlined.DirectionsWalk),
)

/** The example is editable in chat. Choosing a personality never sends a message. */
@Composable
fun BuddyPersonalitySetup(
    buddy: Buddy, actions: BuddyActions, initialPage: Int = 0, onComplete: (String?) -> Unit,
) {
    var page by rememberSaveable(buddy.id) { mutableIntStateOf(initialPage) }
    var chosen by rememberSaveable { mutableIntStateOf(-1) }
    val accent = Color(buddy.color.hex)
    androidx.activity.compose.BackHandler(page > 0) { page-- }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        androidx.compose.ui.graphics.lerp(Palette.background, accent, if (Palette.isDark) .19f else .12f),
        Palette.background))).systemBarsPadding().imePadding()) {
        if (page == 2) PersonalityCarousel(buddy, buddy.personality, setup = true) { selected ->
            actions.saveBuddy(buddy.copy(personality = selected))
            onComplete(starters.getOrNull(chosen)?.prompt)
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (page == 1) GlassTextButton({ page = 0 }) { Text("Back") }
                    Spacer(Modifier.weight(1f))
                    GlassTextButton({ onComplete(null) }) { Text("Skip") }
                }
                Crossfade(page, modifier = Modifier.weight(1f),
                    animationSpec = tween(if (rememberReduceMotion()) 0 else 220), label = "Meet Atom") { index ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        BuddyAvatar(buddy, if (index == 0) 142.dp else 76.dp, activity = BuddyActivity.CHEERING)
                        Text(if (index == 0) "Meet Atom" else "Where should we start?",
                            Modifier.padding(vertical = 12.dp), color = Palette.textPrimary,
                            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(if (index == 0) "Ask about your day, track meals and plan workouts."
                            else "Pick a draft to edit in chat, or keep going.",
                            color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(20.dp))
                        if (index == 0) {
                            val shape = RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp)
                            Text(starters[1].prompt, Modifier.align(Alignment.End).fillMaxWidth(.82f)
                                .shadow(6.dp, shape).background(Palette.textPrimary, shape).padding(16.dp),
                                color = Palette.background, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.align(Alignment.Start).clip(RoundedCornerShape(18.dp)).background(Palette.surface)
                                .clickable(role = Role.Button) { chosen = 1; page = 1 }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Outlined.Bedtime, null, tint = Palette.accent)
                                Text("Try this question", color = Palette.textPrimary)
                            }
                        } else starters.forEachIndexed { i, example ->
                            val active = chosen == i
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                                .background(if (active) androidx.compose.ui.graphics.lerp(Palette.surface, accent, .2f) else Palette.surface)
                                .selectable(active, role = Role.RadioButton) { chosen = if (active) -1 else i }
                                .padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(example.icon, null, tint = Palette.accent)
                                Column(Modifier.weight(1f)) {
                                    Text(example.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                    if (active) Text(example.prompt, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (active) Icon(Icons.Outlined.Check, null, tint = Palette.textPrimary)
                            }
                        }
                    }
                }
                Button({ page = (page + 1).coerceAtMost(2) }, Modifier.ownRow().padding(vertical = 14.dp).heightIn(min = 42.dp)) {
                    Text("Continue", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                }
            }
        }
    }
}

private data class PersonaPreview(
    val persona: BuddyPersona, val accent: Color, val example: String, val traits: List<String>, val activity: BuddyActivity,
)

private val previews = listOf(
    PersonaPreview(BuddyPersona.FRIEND, Color(0xff9399ff), "You showed up today. That’s worth celebrating!",
        listOf("💛 Kind", "☀️ Positive", "🌱 Caring"), BuddyActivity.CHEERING),
    PersonaPreview(BuddyPersona.GUARDIAN, Color(0xffffbd85), "Let’s keep it manageable. One small step is enough for today.",
        listOf("🛡️ Protective", "🌿 Calm", "⚓ Steady"), BuddyActivity.REST),
    PersonaPreview(BuddyPersona.COACH, Color(0xff80deab), "Pick one goal for today. When can you make time for it?",
        listOf("🎯 Focused", "⚡ Active", "🏅 Driven"), BuddyActivity.ACTING),
    PersonaPreview(BuddyPersona.ANALYST, Color(0xff94c9ff), "Let’s compare this week with last week and see what changed.",
        listOf("🔎 Curious", "📊 Precise", "🧩 Logical"), BuddyActivity.THINKING),
    PersonaPreview(BuddyPersona.CUSTOM, Color(0xffefabcb), "Tell me what works for you. I’ll adapt my replies.",
        listOf("✍️ Personal", "💬 Flexible", "✨ Unique"), BuddyActivity.ASKING),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonalityCarousel(
    buddy: Buddy, saved: BuddyPersonality, setup: Boolean, onSave: (BuddyPersonality) -> Unit,
) {
    val pager = rememberPagerState(initialPage = previews.indexOfFirst { it.persona == saved.persona }.coerceAtLeast(0)) { previews.size }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val reduced = rememberReduceMotion()
    val selected = previews[pager.currentPage]
    var custom by rememberSaveable(buddy.id) { mutableStateOf(saved.custom) }
    val customSelected = selected.persona == BuddyPersona.CUSTOM
    val value = saved.copy(persona = selected.persona, custom = if (customSelected) custom.trim() else saved.custom)
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    Column(Modifier.fillMaxWidth().then(if (setup) Modifier.fillMaxHeight() else Modifier.fillMaxHeight(.86f)),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            if (setup) {
                Text("Select a personality", Modifier.padding(top = 36.dp, bottom = 6.dp), color = Palette.textPrimary,
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            }
            HorizontalPager(
                state = pager, contentPadding = PaddingValues(horizontal = if (setup) 42.dp else 26.dp),
                pageSpacing = 6.dp, modifier = Modifier.fillMaxWidth(),
            ) { index ->
                val item = previews[index]
                val shape = RoundedCornerShape(19.dp, 19.dp, 19.dp, 6.dp)
                Box(Modifier.fillMaxWidth().graphicsLayer {
                    val distance = abs(pager.currentPage - index + pager.currentPageOffsetFraction).coerceAtMost(1f)
                    alpha = 1f - distance * .66f
                    if (!reduced) {
                        scaleX = 1f - distance * .12f
                        scaleY = scaleX
                    }
                }.background(Brush.radialGradient(listOf(item.accent.copy(.32f), item.accent.copy(0f))))
                    .padding(top = 24.dp, bottom = 20.dp), contentAlignment = Alignment.TopCenter) {
                    BuddyAvatar(buddy, if (setup) 184.dp else 156.dp, activity = item.activity)
                    Box(Modifier.padding(top = if (setup) 151.dp else 125.dp, start = 12.dp, end = 12.dp)
                        .graphicsLayer { rotationZ = if (index % 2 == 0) -3f else 3f }
                        .shadow(9.dp, shape, ambientColor = item.accent.copy(.4f), spotColor = Color.Black.copy(.18f))
                        .background(Palette.surface).padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(item.example, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall,
                            lineHeight = 20.sp, textAlign = TextAlign.Center)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.Center) {
                previews.forEachIndexed { index, item ->
                    val active = pager.currentPage == index
                    Box(Modifier.size(48.dp).semantics { contentDescription = item.persona.label }
                        .selectable(active, role = Role.Tab) {
                            scope.launch { if (reduced) pager.scrollToPage(index) else pager.animateScrollToPage(index) }
                        }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (active) 8.dp else 6.dp).background(
                            if (active) Palette.textPrimary else Palette.textSecondary.copy(.34f), CircleShape))
                    }
                }
            }
            Crossfade(selected, animationSpec = tween(if (reduced) 0 else 190), label = "Personality description") { item ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(item.persona.label, style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
                    FlowRow(Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.traits.forEach { trait ->
                            Text(trait, Modifier.clip(CircleShape).background(Palette.surface).padding(horizontal = 10.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                        }
                    }
                    Text(item.persona.description, Modifier.padding(horizontal = 22.dp),
                        style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary, textAlign = TextAlign.Center)
                }
            }
            if (customSelected) {
                BasicTextField(custom, { custom = it.take(BuddyPersonality.MAX_CUSTOM_LENGTH) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                        .clip(RoundedCornerShape(16.dp)).background(Palette.surface).padding(14.dp),
                    minLines = 3, maxLines = 6, cursorBrush = SolidColor(Palette.accent),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                    decorationBox = { input ->
                        Box {
                            if (custom.isEmpty()) Text("How would you like me to respond?", color = Palette.textMuted)
                            input()
                        }
                    })
                Text("${custom.length} / ${BuddyPersonality.MAX_CUSTOM_LENGTH}", color = Palette.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(22.dp))
        }
        Button(
            onClick = { onSave(value) },
            enabled = !pager.isScrollInProgress && (setup || saved != value) && (!customSelected || custom.isNotBlank()),
            modifier = Modifier.ownRow().padding(horizontal = if (setup) 22.dp else 0.dp, vertical = 14.dp).height(42.dp)) {
            Text(if (setup) "Get started" else "Save", style = MaterialTheme.typography.titleMedium)
            if (setup) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
            }
        }
    }
}
