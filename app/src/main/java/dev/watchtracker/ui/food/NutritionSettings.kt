package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.R
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.screens.MetricDetailSheet
import dev.watchtracker.ui.screens.TodayCard
import dev.watchtracker.ui.screens.TodayLayout
import dev.watchtracker.ui.screens.rememberTodayLayout
import dev.watchtracker.ui.theme.Palette
import java.time.format.DateTimeFormatter

private const val SHOW_GOALS = "show_goals"
private const val SHOW_GLUCOSE = "show_glucose"
private const val SHOW_MEAL_READING = "show_meal_reading"
private const val GLUCOSE_MG = "glucose_mg_dl"

/** Display preference only. Stored sensor values always remain in mmol/L. */
@Composable
internal fun rememberGlucoseUnit(preview: Boolean = false): MutableState<Boolean> {
    if (preview) return remember { mutableStateOf(false) }
    val prefs = LocalContext.current.getSharedPreferences("nutrition_goals", 0)
    val unit = remember(prefs) { mutableStateOf(prefs.getBoolean(GLUCOSE_MG, false)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == GLUCOSE_MG) unit.value = prefs.getBoolean(GLUCOSE_MG, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(prefs) {
        object : MutableState<Boolean> {
            override var value: Boolean
                get() = unit.value
                set(next) {
                    unit.value = next
                    prefs.edit { putBoolean(GLUCOSE_MG, next) }
                }
            override fun component1() = value
            override fun component2(): (Boolean) -> Unit = { value = it }
        }
    }
}

internal data class NutritionDisplay(
    val goals: Boolean = true, val glucose: Boolean = true, val mealReading: Boolean = false,
)

@Composable
internal fun rememberNutritionDisplay(preview: Boolean = false): MutableState<NutritionDisplay> {
    if (preview) return remember { mutableStateOf(NutritionDisplay()) }
    val prefs = LocalContext.current.getSharedPreferences("nutrition_goals", 0)
    fun read() = NutritionDisplay(prefs.getBoolean(SHOW_GOALS, true), prefs.getBoolean(SHOW_GLUCOSE, true),
        prefs.getBoolean(SHOW_MEAL_READING, false))
    val display = remember(prefs) { mutableStateOf(read()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == SHOW_GOALS || key == SHOW_GLUCOSE || key == SHOW_MEAL_READING) display.value = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return display
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutritionSettingsSheet(
    preview: Boolean, startAtEnd: Boolean = false, overview: MealGlucoseOverview? = null,
    displayState: MutableState<NutritionDisplay>? = null, mg: Boolean = false,
    sampleCopies: Boolean = false, close: () -> Unit,
) {
    val context = LocalContext.current
    val layout = if (preview) remember { mutableStateOf(TodayLayout()) } else rememberTodayLayout()
    val visible = TodayCard.FOOD !in layout.value.hidden
    var display by (displayState ?: rememberNutritionDisplay(preview))
    var dexcom by rememberSaveable(display.glucose) { mutableStateOf(false) }
    fun change(next: NutritionDisplay) {
        if (!preview) context.getSharedPreferences("nutrition_goals", 0).edit {
            putBoolean(SHOW_GOALS, next.goals)
            putBoolean(SHOW_GLUCOSE, next.glucose)
            putBoolean(SHOW_MEAL_READING, next.mealReading)
        }
        display = next
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(close) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary) }
            Text("Nutrition", Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Spacer(Modifier.width(48.dp))
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding()
            .verticalScroll(rememberScrollState(if (startAtEnd) Int.MAX_VALUE else 0))
            .padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NutritionHeading("Visibility on Home")
            Column(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().background(Palette.background, RoundedCornerShape(16.dp))
                    .padding(horizontal = 32.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Home preview", color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                    Column(Modifier.fillMaxWidth().softCard(RoundedCornerShape(14.dp), 1.dp).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (visible) Icon(Icons.Outlined.Restaurant, null, Modifier.size(16.dp), tint = CarbInk)
                            Text(if (visible) "Today’s food" else "Nutrition hidden", color = Palette.textPrimary,
                                style = MaterialTheme.typography.titleSmall)
                        }
                        if (visible) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Macro.entries.forEach { macro ->
                                Spacer(Modifier.weight(1f).height(6.dp).background(macro.color, RoundedCornerShape(8.dp)))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true, false).forEach { show ->
                        Row(Modifier.weight(1f).heightIn(min = 50.dp)
                            .selectable(visible == show, role = Role.RadioButton) {
                                val next = layout.value.let {
                                    if (show) it.copy(hidden = it.hidden - TodayCard.FOOD) else it.hide(TodayCard.FOOD)
                                }
                                if (!preview) context.getSharedPreferences("today_cards", 0).edit {
                                    putStringSet("hidden", next.hidden.map { it.name }.toSet())
                                }
                                layout.value = next
                            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            RadioButton(visible == show, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (show) "Enabled" else "Disabled", color = Palette.textPrimary)
                        }
                    }
                }
            }
            Text("Hiding this card keeps your meals and goals.", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium)
            NutritionHeading("Goals")
            DisplaySwitch("Show goals", "Daily macros and nutrient targets in Nutrition", display.goals) {
                change(display.copy(goals = it))
            }
            NutritionHeading("Glucose")
            DisplaySwitch("Show glucose", "Home, timeline and meal trends", display.glucose) {
                change(display.copy(glucose = it))
            }
            if (display.glucose) {
                DisplaySwitch("Show on overview", "Latest glucose reading within 2 hours of a meal", display.mealReading) {
                    change(display.copy(mealReading = it))
                }
                if (display.mealReading && overview != null) {
                    val date = overview.date.format(DateTimeFormatter.ofPattern("MMM d"))
                    val latest = overview.latest
                    val value = when {
                        latest != null -> "${glucoseNumber(latest.value, mg)} ${if (mg) "mg/dL" else "mmol/L"} · ${overview.readingTime()}"
                        overview.focus != null -> "Multiple values at one time"
                        overview.groups.isEmpty() -> "No meals logged"
                        else -> "No meal readings"
                    }
                    Text("$date · $value" + if (overview.syncFailed) " · Sync incomplete" else "",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (display.glucose) DexcomPreviewOption(R.drawable.cgm_sensor_g7) { dexcom = true }
            NutritionHeading("Health Connect")
            FoodCopyControls(preview, sampleCopies)
        }
    }
    if (dexcom && display.glucose) MetricDetailSheet("Online source", { dexcom = false }) {
        if (preview) DexcomPreviewContent(R.drawable.cgm_sensor_g7, DexcomStage.OFFLINE)
        else HostedDexcomPreview(R.drawable.cgm_sensor_g7)
        var unavailable by remember { mutableStateOf(false) }
        TextButton(modifier = Modifier.fillMaxWidth(), enabled = !preview, onClick = {
            unavailable = runCatching { context.startActivity(HealthConnectSource.settingsIntent()) }.isFailure
        }) { Text("Open Health Connect") }
        if (unavailable) Text("Look for Health Connect in your phone’s settings.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun NutritionHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
}

@Composable
internal fun DisplaySwitch(label: String, detail: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().softCard().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = change)
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}
