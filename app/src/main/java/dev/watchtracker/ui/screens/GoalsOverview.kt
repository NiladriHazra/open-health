package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.IntakeStore
import dev.watchtracker.domain.GoalNight
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.SleepGoalSheet
import dev.watchtracker.ui.food.*
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun SettingsSleepGoal(state: UiState, save: (UserSettings) -> Unit, close: () -> Unit) {
    val history = remember(state.days) {
        state.days.mapNotNull { day ->
            GoalNight(day.date, day.sleep?.asleep?.toMinutes() ?: return@mapNotNull null,
                day.recovery ?: return@mapNotNull null)
        }
    }
    SleepGoalSheet(state.settings, history, state.refreshing, save, close)
}

private enum class GoalDetail { SLEEP, NUTRITION, WATER }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GoalsOverview(state: UiState, preview: Boolean, save: (UserSettings) -> Unit, close: () -> Unit) {
    var detail by rememberSaveable { mutableStateOf<GoalDetail?>(null) }
    val context = LocalContext.current
    val prefs = remember(context, preview) {
        if (preview) null else context.getSharedPreferences("nutrition_goals", 0)
    }
    var calories by remember(prefs) { mutableIntStateOf(prefs?.getInt("calorie_goal", 0) ?: 1892) }
    var split by remember(prefs) { mutableStateOf(prefs?.getString("macro_percentages", null)) }
    var macros by remember(prefs) {
        mutableStateOf(Macro.entries.associateWith {
            prefs?.getInt(it.name, 0) ?: when (it) {
                Macro.FAT -> 63
                Macro.CARBS -> 189
                Macro.PROTEIN -> 142
            }
        })
    }
    val minutes = (state.settings.sleepNeedHours * 60).roundToInt()
    val weight = state.profile.weightKg?.takeIf { it in 30.0..250.0 }
    val water = IntakeStore.waterGoal(weight).roundToInt()
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
            }
            Text("Goals", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GoalSection("Sleep", { detail = GoalDetail.SLEEP }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Outlined.Bedtime, null, Modifier.size(16.dp), Palette.textSecondary)
                            Text("Sleep goal", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("${minutes / 60}h ${minutes % 60}m", style = HeadingNumber.copy(fontSize = 27.sp), color = Palette.textPrimary)
                        Text("Time asleep", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    SleepTargetDial(minutes)
                    dev.watchtracker.ui.components.CardArrow()
                }
            }
            GoalSection("Nutrition", { detail = GoalDetail.NUTRITION }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Restaurant, null, Modifier.size(16.dp), Palette.textSecondary)
                    Text("Nutrition goal", Modifier.weight(1f).padding(start = 5.dp),
                        style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    dev.watchtracker.ui.components.CardArrow()
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (calories > 0) "${kcalText(calories.toDouble())} kcal" else "Set goal",
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    if (macros.values.any { it > 0 }) Macro.entries.reversed().forEach { macro ->
                        Text("${macro.label} ${macros.getValue(macro)} g", color = macro.ink,
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            GoalSection("Journal", { detail = GoalDetail.WATER }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily water goal", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(if (weight == null) "Default" else "Based on profile weight",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    Text("$water ml", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Outlined.Info, null, Modifier.size(19.dp), Palette.textSecondary)
                }
            }
        }
    }
    when (detail) {
        GoalDetail.SLEEP -> SettingsSleepGoal(state, save) { detail = null }
        GoalDetail.NUTRITION -> OpenHealthBottomSheet(onDismissRequest = { detail = null }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            val energy = recordedEnergy(LocalDate.now()) { state.raw?.activity?.get(it)?.totalKcal }
            MacroPlan(macros, calories, split, energy) { updated, daily, percentage ->
                prefs?.edit {
                    updated.forEach { (macro, grams) -> putInt(macro.name, grams) }
                    putInt("calorie_goal", daily)
                    putString("macro_percentages", percentage)
                }
                macros = updated
                calories = daily
                split = percentage
                detail = null
            }
        }
        GoalDetail.WATER -> AlertDialog(onDismissRequest = { detail = null },
            title = { Text("Daily water goal") },
            text = { Text(if (weight == null) "Journal defaults to $water ml when weight is unavailable."
                else "Journal uses 33 ml per kg, rounded down to the nearest 50 ml.") },
            confirmButton = { TextButton({ detail = null }) { Text("Done") } })
        null -> Unit
    }
}

@Composable
private fun GoalSection(title: String, open: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(top = 14.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        color = Palette.textPrimary)
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().softCard(shape, 1.dp).clip(shape).clickable(role = Role.Button, onClick = open)
        .padding(15.dp), content = content)
}

@Composable
private fun SleepTargetDial(minutes: Int) {
    val track = Palette.track
    Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(track, style = stroke)
            drawArc(Brush.sweepGradient(listOf(Color(0xFF7DDDD3), Color(0xFF8680EC), Color(0xFF80BAFF))),
                -90f, minutes / 4f, false, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp), Color(0xFF51BFAF))
            Icon(Icons.Outlined.WbSunny, null, Modifier.size(16.dp), Color(0xFFF4B939))
        }
    }
}
