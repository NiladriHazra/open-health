package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.LocalGlassBackdrop
import dev.watchtracker.ui.components.frostedGlass
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.recordGlassBackdrop
import dev.watchtracker.ui.components.rememberGlassBackdrop
import dev.watchtracker.ui.components.ChartNote
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.AiState
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.buddies.BuddyActions
import dev.watchtracker.ui.buddies.BuddyPersonalitySheet
import dev.watchtracker.ui.buddies.CheckInSheet
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

private const val EXPANDED_STEPS = "expanded_steps"
private const val CHAT_MOTION = "chat_motion"
private const val FOLLOW_UPS = "suggested_follow_ups"
private fun Context.atomPreferences() = getSharedPreferences("atom_intelligence", Context.MODE_PRIVATE)

private class PreviewChoices {
    var followUps by mutableStateOf(true)
    var motion by mutableStateOf(true)
    var expandedSteps by mutableStateOf(true)
    var choseSteps by mutableStateOf(false)
}

private val LocalPreviewChoices = staticCompositionLocalOf<PreviewChoices?> { null }

@Composable
internal fun isAtomPreview() = LocalPreviewChoices.current != null

/** One in-memory set of options for both the offline chat and its settings sheet. */
@Composable
fun AtomIntelligencePreview(content: @Composable () -> Unit) {
    val options = remember { PreviewChoices() }
    CompositionLocalProvider(LocalPreviewChoices provides options, content = content)
}

@Composable
internal fun rememberChatMotion(): Boolean = LocalPreviewChoices.current?.motion ?: rememberAtomOption(CHAT_MOTION, true)

@Composable
fun rememberAtomFollowUps(): Boolean = LocalPreviewChoices.current?.followUps ?: rememberAtomOption(FOLLOW_UPS, true)

@Composable
fun rememberAtomExpandedSteps(): Boolean = LocalPreviewChoices.current?.expandedSteps ?: rememberAtomOption(EXPANDED_STEPS, true)

/** Ask once during the interview. An explicit settings choice always takes precedence. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ExpandedStepsPrompt() {
    val sandbox = LocalPreviewChoices.current
    val context = LocalContext.current
    val prefs = remember(context, sandbox) { if (sandbox == null) context.atomPreferences() else null }
    var chosen by remember(prefs) { mutableStateOf(prefs?.contains(EXPANDED_STEPS) == true) }
    if (chosen || sandbox?.choseSteps == true) return
    fun choose(enabled: Boolean) {
        if (sandbox != null) {
            sandbox.expandedSteps = enabled
            sandbox.choseSteps = true
        } else prefs?.edit { putBoolean(EXPANDED_STEPS, enabled) }
        chosen = true
    }
    val shape = RoundedCornerShape(21.dp)
    val pill = RoundedCornerShape(50)
    val sample = rememberGlassBackdrop(true)
    val accent = Palette.accent
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)
        .cardSurface(shape)) {
        val showArt = maxWidth >= 290.dp * LocalDensity.current.fontScale
        // Record only the illustration beneath the secondary action.
        Box(Modifier.matchParentSize().recordGlassBackdrop(sample)
            .background(Palette.surface)) {
            if (showArt) Column(Modifier.align(Alignment.CenterEnd).padding(end = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val icons = listOf(Icons.Outlined.Search, Icons.Outlined.ShowChart, Icons.Outlined.CheckCircle)
                icons.forEachIndexed { i, icon ->
                    if (i > 0) Spacer(Modifier.size(1.dp, 12.dp).background(accent.copy(.22f)))
                    Icon(icon, null, Modifier.size(20.dp), tint = accent.copy(.42f))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 15.dp, top = 14.dp, bottom = 10.dp,
            end = if (showArt) 56.dp else 15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Keep activity steps open?", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
            Text("Change this in Atom Intelligence.", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val label = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.heightIn(min = 48.dp).clip(pill).clickable(role = Role.Button) { choose(true) }
                    .pressSquish().padding(vertical = 5.dp).background(Palette.textPrimary, pill)
                    .padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text("Keep open", style = label, color = Palette.background)
                }
                CompositionLocalProvider(LocalGlassBackdrop provides sample) {
                    Box(Modifier.heightIn(min = 48.dp).clip(pill).clickable(role = Role.Button) { choose(false) }
                        .pressSquish().padding(vertical = 5.dp).frostedGlass(pill, Palette.surfaceHigh)
                        .padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text("Collapse", style = label, color = Palette.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberAtomOption(key: String, default: Boolean): Boolean {
    val prefs = LocalContext.current.atomPreferences()
    var enabled by remember(prefs, key) { mutableStateOf(prefs.getBoolean(key, default)) }
    DisposableEffect(prefs, key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { source, changed ->
            if (changed == key || changed == null) enabled = source.getBoolean(key, default)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AtomIntelligenceSheet(
    ai: AiState,
    actions: BuddyActions,
    onAiConsent: (Boolean) -> Unit,
    onServerMemory: (Boolean) -> Unit,
    onMemories: () -> Unit,
    onDismiss: () -> Unit,
    preview: Boolean = false,
    onClearData: (suspend (dev.watchtracker.AtomData) -> Unit)? = null,
    initialAdvanced: Boolean = false,
    initialData: Boolean = false,
) {
    val context = LocalContext.current
    val sandbox = LocalPreviewChoices.current ?: if (preview) remember { PreviewChoices() } else null
    var serverMemory by remember(context, sandbox) { mutableStateOf(sandbox == null && SettingsStore(context).atomServerMemory) }
    var confirmAi by rememberSaveable { mutableStateOf(false) }
    var confirmUpload by rememberSaveable { mutableStateOf(false) }
    var showData by rememberSaveable { mutableStateOf(initialData && sandbox != null) }
    var showFiles by rememberSaveable { mutableStateOf(false) }
    var editingPersonality by rememberSaveable { mutableStateOf(false) }
    var routines by rememberSaveable { mutableStateOf(false) }
    val buddy = ai.buddy(Buddies.ATOM) ?: Buddies.builtIns.first { it.id == Buddies.ATOM }
    val owners = ai.buddies.ifEmpty { listOf(buddy) }
    val now = java.time.LocalDateTime.now()
    val scheduled = owners.sumOf { owner -> owner.routines.count { it.nextRun(now) != null } }
    val followUps = sandbox?.followUps ?: rememberAtomFollowUps()
    val expandedSteps = sandbox?.expandedSteps ?: rememberAtomExpandedSteps()
    val motion = sandbox?.motion ?: rememberChatMotion()

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        IntelligenceHeader("Atom Intelligence", onDismiss)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState(
                if (LocalCalendarSample.current != null || initialAdvanced && sandbox != null) Int.MAX_VALUE else 0
            )).navigationBarsPadding()
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 32.dp),
        ) {
            IntelligenceCard {
                Column(
                    Modifier.fillMaxWidth().padding(top = 18.dp, start = 20.dp, end = 20.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    dev.watchtracker.ui.buddies.BuddyAvatar(buddy, 82.dp)
                    Text(if (ai.consent) "Ask about sleep, activity or goals" else "Chat and get daily check-ins",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
                }
                IntelligenceSwitch("Atom Intelligence", ai.consent, { enable ->
                    if (enable) confirmAi = true else onAiConsent(false)
                })
                IntelligenceDivider()
                IntelligenceLink("Personality", buddy.personality.persona.label) { editingPersonality = true }
            }
            ChartNote("AI data sharing and limits", AI_DISCLOSURE, Modifier.padding(horizontal = 10.dp))
            IntelligenceSection("Customization", compact = true)
            IntelligenceCard {
                IntelligenceSwitch("Expanded activity steps", expandedSteps, {
                    if (sandbox != null) { sandbox.expandedSteps = it; sandbox.choseSteps = true }
                    else context.atomPreferences().edit { putBoolean(EXPANDED_STEPS, it) }
                }, "Show steps in replies")
                IntelligenceDivider()
                IntelligenceSwitch("Suggested follow-ups", followUps, {
                    if (sandbox != null) sandbox.followUps = it
                    else context.atomPreferences().edit { putBoolean(FOLLOW_UPS, it) }
                }, "Suggest the next question")
                IntelligenceDivider()
                IntelligenceSwitch("Chat motion", motion, {
                    if (sandbox != null) sandbox.motion = it
                    else context.atomPreferences().edit { putBoolean(CHAT_MOTION, it) }
                }, "Pauses while you type")
                IntelligenceDivider()
                IntelligenceLink("Check-ins", if (ai.consent) "$scheduled active" else "Paused") { routines = true }
            }
            AtomCalendarRows(preview = sandbox != null)
            IntelligenceSection("Health data sharing")
            IntelligenceCard {
                if (sandbox == null) {
                    IntelligenceSwitch("Sync health summaries", serverMemory, { enabled ->
                        if (enabled) confirmUpload = true else {
                            onServerMemory(false)
                            serverMemory = false
                        }
                    }, "Upload profile and daily summaries")
                } else {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Sync health summaries", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                        Switch(checked = false, onCheckedChange = null, enabled = false)
                    }
                }
            }
            Text(if (sandbox != null) "Sync is off in this preview"
                else "Turning off sync keeps past uploads.",
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            IntelligenceSection("Advanced")
            IntelligenceCard {
                if (onClearData != null) {
                    IntelligenceLink("Saved replies", null, Icons.Outlined.FolderOpen) { showFiles = true }
                    IntelligenceDivider()
                }
                IntelligenceLink("Manage memory", null, Icons.Outlined.Psychology, onMemories)
                if (onClearData != null) {
                    IntelligenceDivider()
                    IntelligenceLink("Data controls", "On this phone", Icons.Outlined.Tune) { showData = true }
                }
            }
        }
    }
    if (showFiles) {
        AtomFiles(Palette.accent,
            sampleFiles = if (sandbox != null) LocalPreviewFiles.current.orEmpty().toList() else null,
        ) { showFiles = false }
    }
    if (showData && onClearData != null) {
        AtomDataSheet(ai.replying, preview = sandbox != null, onClearData) { showData = false }
    }
    if (confirmAi && !ai.consent) AlertDialog(
        onDismissRequest = { confirmAi = false },
        title = { Text("Turn on Atom?") },
        text = { Text(AI_DISCLOSURE) },
        confirmButton = { TextButton({ confirmAi = false; onAiConsent(true) }) { Text("Turn on") } },
        dismissButton = { TextButton({ confirmAi = false }) { Text("Cancel") } })
    if (editingPersonality) BuddyPersonalitySheet(buddy, actions) { editingPersonality = false }
    if (routines) {
        CheckInSheet(owners, ai.consent, buddy.id, actions::saveBuddy,
            persistSort = sandbox == null, close = { routines = false })
    }
    if (confirmUpload && sandbox == null) {
        AlertDialog(
            onDismissRequest = { confirmUpload = false },
            title = { Text("Sync health summaries?") },
            text = { Text("Open Health will upload your profile and available daily health summaries now and after future syncs. This can continue even when Atom Intelligence is off.") },
            confirmButton = { TextButton(onClick = {
                confirmUpload = false
                onServerMemory(true)
                serverMemory = true
            }) { Text("Enable sync") } },
            dismissButton = { TextButton(onClick = { confirmUpload = false }) { Text("Cancel") } })
    }
}

private const val AI_DISCLOSURE = "Atom can send health summaries, journal details and chat context to the AI provider. " +
    "AI can make mistakes. Check important health decisions with a healthcare professional."

@Composable
internal fun IntelligenceHeader(title: String, close: () -> Unit) {
    Column(Modifier.fillMaxWidth().semantics { dismiss { close(); true } },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    }
}

@Composable
internal fun IntelligenceSection(title: String, compact: Boolean = false) {
    Text(title, Modifier.padding(top = if (compact) 2.dp else 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
}

@Composable
internal fun IntelligenceCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(Modifier.fillMaxWidth().cardSurface(shape)) { content() }
}

@Composable
internal fun IntelligenceDivider() {
    Spacer(Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Palette.divider))
}

@Composable
internal fun IntelligenceLink(
    title: String, value: String?, icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(21.dp), tint = Palette.textSecondary)
            Spacer(Modifier.size(12.dp))
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
    }
}

@Composable
private fun IntelligenceSwitch(title: String, enabled: Boolean, change: (Boolean) -> Unit, hint: String? = null) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = enabled, role = Role.Switch, onValueChange = change)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        SquishSwitch(enabled, change, Modifier.clearAndSetSemantics {})
    }
}
