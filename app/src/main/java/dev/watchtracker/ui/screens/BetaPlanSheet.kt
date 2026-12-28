package dev.watchtracker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

private data class BetaFeature(val theme: CardTheme, val label: String, val description: String, val detail: String, val atom: Boolean = false)

private val betaFeatures = listOf(
    BetaFeature(CardThemes.recovery, "Daily scores", "Recovery, strain and energy",
        "Open a ring on Home to see its contributors, then choose another day to compare."),
    BetaFeature(CardThemes.sleep, "Sleep", "Sleep stages and smart alarms",
        "Check your sleep timeline and overnight readings. Available metrics depend on your watch."),
    BetaFeature(CardThemes.atom, "Atom coaching", "Personal plans and check-ins",
        "Choose a personality, schedule check-ins or attach a photo or PDF. Atom is optional.", atom = true),
    BetaFeature(CardThemes.strain, "Training", "Workouts, routes and records",
        "Build a strength template, record reps and compare past sessions."),
    BetaFeature(CardThemes.goals, "Food and hydration", "Recipes, macros and water",
        "Review meal estimates before saving, or enter a portion manually. Save favorites and recipes for later."),
    BetaFeature(CardThemes.health, "Biology", "Vitals and lab records",
        "Keep lab readings together and pin the markers you want to follow."),
    BetaFeature(CardThemes.stress, "Daily journal", "Habits, notes and medication",
        "Customize daytime and nighttime habits and compare logged days with sleep and recovery."),
    BetaFeature(CardThemes.cycle, "Cycle tracking", "Periods, symptoms and history",
        "Log symptoms and review past cycles. You can leave cycle tracking off."),
    BetaFeature(CardThemes.strain, "Connected apps", "Your watch and health apps",
        "Read data shared with Health Connect by Samsung Health, Google Fit or Fitbit."),
    BetaFeature(CardThemes.atom, "Friends", "Challenges, nudges and cheers",
        "Choose who to connect with and which activities to share."),
    BetaFeature(CardThemes.goals, "Personalization", "Goals, themes and widgets",
        "Choose units, switch between light and dark, or add a widget to your Android home screen."),
)

internal enum class BetaPlanStart { OVERVIEW, ALL, WELCOME }

/**
 * Beta access is included. Acknowledging the offer never starts a trial, grants consent,
 * sends account data or changes which features are available.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BetaPlanSheet(
    onContinue: (() -> Unit)? = null,
    continueLabel: String = "Continue",
    initial: BetaPlanStart = BetaPlanStart.OVERVIEW,
    onDismiss: () -> Unit,
) {
    val surface = Palette.surface
    val top = lerp(surface, Color(0xFFFF975B), if (Palette.isDark) .13f else .19f)
    val fadeHeight = with(LocalDensity.current) { 258.dp.toPx() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = if (initial == BetaPlanStart.ALL) 4 else 0)
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var showAll by rememberSaveable { mutableStateOf(initial == BetaPlanStart.ALL) }
    var welcome by rememberSaveable { mutableStateOf(initial == BetaPlanStart.WELCOME) }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = surface,
        // Extend the wash through the sheet grabber and leave the system gesture inset neutral.
        backgroundBrush = remember(top, surface, fadeHeight) {
            Brush.verticalGradient(listOf(top, surface), endY = fadeHeight)
        },
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.94f)
                .navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(onDismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Rounded.Close, "Close", tint = Palette.textPrimary)
                }
                Text("Open Health", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth().drawWithCache {
                    val edge = 14.dp.toPx()
                    val topMask = Brush.verticalGradient(listOf(top, top.copy(alpha = 0f)), endY = edge)
                    val bottomMask = Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface), startY = size.height - edge)
                    onDrawWithContent {
                        drawContent()
                        if (list.canScrollBackward) drawRect(topMask)
                        if (list.canScrollForward) drawRect(bottomMask)
                    }
                },
                contentPadding = PaddingValues(vertical = 10.dp),
            ) {
                item(key = "plan") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BetaMark(welcome)
                        Spacer(Modifier.height(14.dp))
                        Text(if (welcome) "Welcome to the beta" else "Free during beta",
                            Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                            textAlign = TextAlign.Center, color = Palette.textPrimary,
                            style = MaterialTheme.typography.headlineLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(if (welcome) "Thanks for helping shape Open Health." else "Some features need a Google account or a compatible device.",
                            textAlign = TextAlign.Center, color = Palette.textSecondary,
                            style = MaterialTheme.typography.bodyLarge)
                    }
                }
                items(if (showAll) betaFeatures else betaFeatures.take(4), key = { it.label }) { feature ->
                    BetaFeatureRow(feature, expanded == feature.label) {
                        expanded = if (expanded == feature.label) null else feature.label
                    }
                }
                item(key = "more") {
                    TextButton({
                        showAll = !showAll
                        if (!showAll) {
                            expanded = null
                            scope.launch { list.scrollToItem(0) }
                        }
                    }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (showAll) "Show less" else "See all ${betaFeatures.size} features",
                            color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                        Icon(if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null, tint = Palette.textPrimary)
                    }
                }
                if (showAll) item {
                    Text("You choose which health readings to share.",
                        modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
                        color = Palette.textSecondary, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(10.dp))
            BigButton(if (welcome) (if (onContinue == null) "Done" else continueLabel) else "Get it for Free", {
                if (welcome) (onContinue ?: onDismiss)()
                else {
                    welcome = true
                    expanded = null
                    showAll = false
                    scope.launch { list.scrollToItem(0) }
                }
            })
            Text(if (welcome) "Your free access lasts through the beta." else "No card needed. No automatic renewal.", Modifier.padding(top = 10.dp),
                color = Palette.textSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BetaMark(welcome: Boolean) {
    val tile = RoundedCornerShape(24.dp)
    Box(Modifier.size(94.dp), contentAlignment = Alignment.Center) {
        LauncherMark(LauncherStyle.WOVEN, Modifier.size(84.dp).shadow(12.dp, tile, ambientColor = Color(0xFF8E4016),
                spotColor = Color(0xFF9F4E21)).clip(tile).border(1.dp, Color.White.copy(.45f), tile))
        val motion = !dev.watchtracker.ui.components.rememberReduceMotion()
        androidx.compose.animation.AnimatedVisibility(
            visible = welcome, modifier = Modifier.align(Alignment.BottomEnd),
            enter = if (motion) androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn()
                else androidx.compose.animation.EnterTransition.None,
        ) {
            Icon(Icons.Rounded.CheckCircle, "Included", Modifier.size(30.dp)
                .background(Palette.surface, androidx.compose.foundation.shape.CircleShape).padding(2.dp),
                tint = Palette.good)
        }
    }
}

@Composable
private fun BetaFeatureRow(feature: BetaFeature, open: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
        .clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = toggle)
        .heightIn(min = 66.dp).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (feature.atom) {
            Atom(size = 38.dp, appear = false, animated = false)
        } else GlyphChip(feature.theme, size = 38.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(feature.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(feature.description, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            AnimatedVisibility(open) {
                Text(feature.detail, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            }
        }
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(20.dp), tint = Palette.textSecondary)
    }
}
