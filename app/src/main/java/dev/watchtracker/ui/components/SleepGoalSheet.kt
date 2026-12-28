package dev.watchtracker.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.GoalNight
import dev.watchtracker.domain.SleepGoalEstimate
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import kotlin.math.roundToInt

internal enum class GoalPage { METHOD, MANUAL, HISTORY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepGoalSheet(
    settings: UserSettings, history: List<GoalNight>, refreshing: Boolean,
    save: (UserSettings) -> Unit, close: () -> Unit,
    initial: GoalPage = GoalPage.METHOD,
) {
    var page by rememberSaveable { mutableStateOf(initial) }
    var automatic by rememberSaveable { mutableStateOf(settings.sleepGoalFromHistory) }
    var minutes by rememberSaveable { mutableIntStateOf((settings.sleepNeedHours * 4).roundToInt().coerceIn(24, 40) * 15) }
    val ensure = LocalEnsureDays.current
    val today = LocalDate.now()
    val estimate = remember(history, today) { SleepGoalEstimate.calculate(history, today) }
    val suggested = estimate.minutes
    val pending = page == GoalPage.HISTORY && refreshing
    fun duration(value: Int) = "${value / 60}h ${value % 60}m"
    fun back() {
        if (page == GoalPage.METHOD) close() else page = GoalPage.METHOD
    }
    fun accept(value: Int) {
        save(settings.copy(sleepNeedHours = value / 60.0, sleepGoalFromHistory = page == GoalPage.HISTORY))
        close()
    }
    val choosing = page == GoalPage.METHOD
    val compact = LocalConfiguration.current.screenHeightDp < 600
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = if (choosing) Palette.surface else Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        BackHandler(page != GoalPage.METHOD) { back() }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = if (compact) 8.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (choosing) {
                Text("Choose a method", Modifier.semantics { heading() }
                    .padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 15.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                    color = if (Palette.isDark) Color(0xFFBEBEC2) else Color(0xFF616165))
            } else {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(::back) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Palette.textPrimary)
                    }
                    Text("Sleep goal", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Spacer(Modifier.width(48.dp))
                }
            }
            Column(Modifier.weight(1f, fill = false).fillMaxWidth()
                .verticalScroll(key(page) { rememberScrollState() })
                .then(if (choosing) Modifier.selectableGroup() else Modifier)
                .padding(horizontal = 16.dp)
                .padding(top = if (choosing) 10.dp else 14.dp,
                    bottom = if (choosing && !compact) 36.dp else 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (page) {
                    GoalPage.METHOD -> {
                        GoalChoice(!automatic, "Set manually", "Choose your nightly sleep goal.", compact,
                            choose = { automatic = false }) { SleepTimePreview(minutes) }
                        GoalChoice(automatic, "Automatically calculate", "Use 90 nights of recovery scores.", compact,
                            choose = { automatic = true }) { SleepGoalMedallion() }
                    }
                    GoalPage.MANUAL -> {
                        Text("Time asleep", color = Palette.textSecondary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            GlassIconButton({ minutes -= 15 }, enabled = minutes > 360) {
                                Icon(Icons.Outlined.Remove, "Subtract 15 minutes")
                            }
                            Text(duration(minutes), style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
                            GlassIconButton({ minutes += 15 }, enabled = minutes < 600) {
                                Icon(Icons.Outlined.Add, "Add 15 minutes")
                            }
                        }
                        GlassSlider(minutes.toFloat(), { minutes = (it / 15).roundToInt() * 15 }, range = 360f..600f, steps = 15)
                        Text("This changes your sleep score target. Your alarm stays the same.", color = Palette.textSecondary,
                            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                    GoalPage.HISTORY -> {
                        Box(Modifier.size(108.dp).background(Palette.surface, CircleShape), contentAlignment = Alignment.Center) {
                            if (pending) ActivityIndicator(Modifier.size(84.dp), color = Palette.accent)
                            else CircularProgressIndicator(progress = { estimate.eligible / 90f }, modifier = Modifier.size(84.dp),
                                color = Palette.accent, trackColor = Palette.track)
                            Icon(Icons.Outlined.Bedtime, null, Modifier.size(34.dp), tint = Palette.accent)
                        }
                        Text(when {
                            pending -> "Checking your recovery"
                            suggested == null -> "Not enough data"
                            else -> duration(suggested)
                        }, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
                        Text(when {
                            pending -> "Looking for nights with both a sleep record and a recovery score."
                            suggested == null -> "${estimate.eligible} of 90 nights recorded with recovery in the past 180 days."
                            else -> "We used the median time asleep on your 30 highest-recovery nights out of the last 90 recorded. Targets use 15-minute steps between 6 and 10 hours."
                        }, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    }
                }
            }
            if (!pending) Button(onClick = {
                when (page) {
                    GoalPage.METHOD -> if (automatic) {
                        ensure(SleepGoalEstimate.WINDOW)
                        page = GoalPage.HISTORY
                    } else page = GoalPage.MANUAL
                    GoalPage.MANUAL -> accept(minutes)
                    GoalPage.HISTORY -> if (suggested != null) accept(suggested) else { automatic = false; page = GoalPage.MANUAL }
                }
            }, modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 54.dp)) {
                Text(when {
                    page == GoalPage.METHOD -> "Continue"
                    page == GoalPage.HISTORY && suggested == null -> "Set manually"
                    else -> "Save sleep goal"
                }, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp)
            }
            if (page == GoalPage.HISTORY) GlassTextButton(close) { Text(if (pending) "Close" else "Keep current goal") }
        }
    }
}

@Composable
private fun GoalChoice(
    selected: Boolean,
    title: String,
    description: String,
    compact: Boolean,
    choose: () -> Unit,
    artwork: @Composable () -> Unit,
) {
    val amount = animateFloatAsState(if (selected) 1f else 0f, tween(220), label = "Sleep method selection")
    val shape = RoundedCornerShape(14.dp)
    val dark = Palette.isDark
    val ink = Palette.textPrimary
    val shadow = if (dark) Color.Black else Color(0x40212833)
    Column(Modifier.fillMaxWidth().shadow(14.dp, shape, ambientColor = shadow, spotColor = shadow)
        .background(if (dark) Palette.surfaceHigh else Palette.surface, shape)
        .border(1.dp, ink.copy(alpha = amount.value), shape)
        .selectable(selected = selected, role = Role.RadioButton, onClick = choose)
        .padding(horizontal = 15.dp)
        .padding(top = if (compact) 10.dp else 16.dp, bottom = if (compact) 10.dp else 24.dp)) {
        Box(Modifier.align(Alignment.End).size(144.dp, if (compact) 56.dp else 74.dp)
            .clearAndSetSemantics { }
            .graphicsLayer {
                scaleX = .96f + .04f * amount.value
                scaleY = scaleX
                translationY = (1f - amount.value) * 2.dp.toPx()
            }) {
            artwork()
        }
        Text(title, color = ink, style = MaterialTheme.typography.titleMedium,
            fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(description, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp,
                color = if (dark) Color(0xFFC0C0C5) else Color(0xFF616165))
            Icon(Icons.Outlined.Check, null, Modifier.padding(start = 8.dp).size(21.dp)
                .graphicsLayer {
                    alpha = amount.value
                    scaleX = .65f + .35f * amount.value
                    scaleY = scaleX
                }, tint = ink)
        }
    }
}
