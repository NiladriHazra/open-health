package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.CalculationPreferences
import dev.watchtracker.domain.CaloriesDisplay
import dev.watchtracker.domain.HrvAggregation
import dev.watchtracker.domain.NightWindow
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.RestingHrMethod
import dev.watchtracker.domain.TemperatureSource
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.components.GlassSlider
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlin.math.roundToInt

/** Editing one reading must not reset the accepted sleep goal, profile or heart zones. */
internal fun calculationChanges(
    settings: UserSettings,
    maximum: Int,
    sleepMinutes: Int,
    choices: CalculationPreferences = settings.calculations,
): UserSettings {
    require(maximum == settings.maxHrOverride || maximum == 0 || maximum in 150..220)
    val updated = settings.copy(maxHrOverride = maximum, calculations = choices)
    if (sleepMinutes == (settings.sleepNeedHours * 60).roundToInt()) return updated
    require(sleepMinutes in 360..600 && sleepMinutes % 15 == 0)
    return updated.copy(sleepNeedHours = sleepMinutes / 60.0, sleepGoalFromHistory = false)
}

private fun windowLabel(value: NightWindow) = when (value) {
    NightWindow.AUTOMATIC -> "Automatic"
    NightWindow.SESSION -> "Entire sleep"
    NightWindow.LAST_HOUR -> "Last hour"
}

private fun restingLabel(value: RestingHrMethod) = when (value) {
    RestingHrMethod.AUTOMATIC -> "Prefer recorded"
    RestingHrMethod.RECORDED -> "Recorded only"
    RestingHrMethod.ESTIMATED -> "Estimate"
}

private fun temperatureLabel(value: TemperatureSource) = when (value) {
    TemperatureSource.AUTOMATIC -> "Automatic"
    TemperatureSource.HEALTH_CONNECT -> "Health Connect"
    TemperatureSource.SAMSUNG_HEALTH -> "Samsung Health"
    TemperatureSource.OPENWATCH -> "OpenWatch"
}

private fun calorieLabel(value: CaloriesDisplay) = when (value) {
    CaloriesDisplay.AUTOMATIC -> "Automatic"
    CaloriesDisplay.ACTIVE -> "Active calories"
    CaloriesDisplay.TOTAL -> "Total calories"
}

/** Pass only availability to the sheet. The isolated preview has no health store. */
internal class CalculationReadings(raw: RawHealthData?) {
    val temperature = buildSet {
        add(TemperatureSource.AUTOMATIC)
        if (raw?.skinTempDeltaC?.any { it.value.isFinite() } == true) add(TemperatureSource.HEALTH_CONNECT)
        if (raw?.samsung?.days?.values?.any { day -> day.skinTempC?.let { it in 25.0..42.0 } == true } == true)
            add(TemperatureSource.SAMSUNG_HEALTH)
        if (raw?.watchSkinC?.any { it.value.isFinite() } == true) add(TemperatureSource.OPENWATCH)
    }
    val calories = buildSet {
        add(CaloriesDisplay.AUTOMATIC)
        val days = raw?.activity?.values.orEmpty()
        if (days.any { day -> day.activeKcal?.let { it.isFinite() && it >= 0 } == true }) add(CaloriesDisplay.ACTIVE)
        if (days.any { day -> day.totalKcal?.let { it.isFinite() && it > 0 } == true }) add(CaloriesDisplay.TOTAL)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalculationSheet(
    settings: UserSettings,
    save: (UserSettings) -> Unit,
    close: () -> Unit,
    startAtResting: Boolean = false,
    readings: CalculationReadings? = null,
) {
    val prefs = settings.calculations
    var aggregation by rememberSaveable(prefs.hrvAggregation) { mutableStateOf(prefs.hrvAggregation) }
    var hrv by rememberSaveable(prefs.hrvWindow) { mutableStateOf(prefs.hrvWindow) }
    var resting by rememberSaveable(prefs.restingMethod) { mutableStateOf(prefs.restingMethod) }
    var estimate by rememberSaveable(prefs.restingWindow) { mutableStateOf(prefs.restingWindow) }
    var oxygen by rememberSaveable(prefs.oxygenWindow) { mutableStateOf(prefs.oxygenWindow) }
    var breathing by rememberSaveable(prefs.breathingWindow) { mutableStateOf(prefs.breathingWindow) }
    var temperature by rememberSaveable(prefs.temperatureSource) { mutableStateOf(prefs.temperatureSource) }
    var calories by rememberSaveable(prefs.caloriesDisplay) { mutableStateOf(prefs.caloriesDisplay) }
    var manual by rememberSaveable(prefs.includeManualNights) { mutableStateOf(prefs.includeManualNights) }
    var maximum by rememberSaveable(settings.maxHrOverride) { mutableIntStateOf(settings.maxHrOverride) }
    var minutes by rememberSaveable(settings.sleepNeedHours) { mutableIntStateOf((settings.sleepNeedHours * 60).roundToInt()) }
    val updated = calculationChanges(settings, maximum, minutes, prefs.copy(
        hrvAggregation = aggregation, hrvWindow = hrv, restingMethod = resting, restingWindow = estimate,
        oxygenWindow = oxygen, breathingWindow = breathing, includeManualNights = manual,
        temperatureSource = temperature, caloriesDisplay = calories,
    ))
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = if (startAtResting) 1 else 0)
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(64.dp)) {
                    GlassIconButton(close) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
                    }
                }
                Text("Calculations", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassTextButton({ save(updated); close() }, Modifier.widthIn(min = 64.dp), enabled = updated != settings, prominent = true) {
                    Text("Save")
                }
            }
            HorizontalDivider(color = Palette.divider)
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = scroll, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)) {
                item("hrv") {
                    val note = when (hrv) {
                        NightWindow.AUTOMATIC -> "Sleep ±30 min, then daily readings."
                        NightWindow.SESSION -> "Only during your main sleep."
                        NightWindow.LAST_HOUR -> "Only the last hour before you wake."
                    }
                    CalculationGroup("Heart rate variability", note) {
                        CalculationChoice("HRV method", aggregation, HrvAggregation.entries,
                            { if (it == HrvAggregation.AVERAGE) "Mean RMSSD" else "Median RMSSD" }) { aggregation = it }
                        CalculationChoice("Use HRV from", hrv, NightWindow.entries, ::windowLabel) { hrv = it }
                    }
                }
                item("resting") {
                    val note = when (resting) {
                        RestingHrMethod.AUTOMATIC -> "Estimates fill missing readings."
                        RestingHrMethod.RECORDED -> "Missing days stay blank."
                        RestingHrMethod.ESTIMATED -> "Lowest 5-reading average, or minimum if fewer."
                    }
                    CalculationGroup("Resting heart rate", note) {
                        CalculationChoice("RHR method", resting, RestingHrMethod.entries, ::restingLabel) { resting = it }
                        if (resting != RestingHrMethod.RECORDED) {
                            CalculationChoice("Estimate from", estimate, NightWindow.entries,
                                { if (it == NightWindow.AUTOMATIC) "Sleep ±30 min" else windowLabel(it) }) { estimate = it }
                        }
                    }
                }
                item("other") {
                    CalculationGroup("Other readings") {
                        CalculationChoice("Skin temperature", temperature, TemperatureSource.entries,
                            ::temperatureLabel, readings?.temperature) { temperature = it }
                        CalculationChoice("Blood oxygen", oxygen, NightWindow.entries, ::windowLabel) { oxygen = it }
                        CalculationChoice("Breathing rate", breathing, NightWindow.entries, ::windowLabel) { breathing = it }
                        CalculationChoice("Calories display", calories, CaloriesDisplay.entries,
                            ::calorieLabel, readings?.calories) { calories = it }
                        CalculationSwitch("Include manual sleep", manual) { manual = it }
                    }
                    if (readings != null && temperature !in readings.temperature) {
                        CalculationNote("No readings from ${temperatureLabel(temperature)}.")
                    }
                    if (readings != null && calories !in readings.calories) {
                        CalculationNote("No ${calorieLabel(calories).lowercase()} recorded.")
                    }
                    var details by rememberSaveable { mutableStateOf(false) }
                    TextButton({ details = !details }, contentPadding = PaddingValues(horizontal = 2.dp)) {
                        Text(if (details) "Hide details" else "How readings are used", color = Palette.accent)
                        Icon(if (details) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null, modifier = Modifier.size(20.dp), tint = Palette.accent)
                    }
                    if (details) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CalculationNote(when (temperature) {
                                TemperatureSource.AUTOMATIC -> "Temperature uses Health Connect, then Samsung Health, then OpenWatch."
                                TemperatureSource.HEALTH_CONNECT -> "Temperature uses Health Connect only."
                                else -> "Temperature needs three prior nights from ${temperatureLabel(temperature)}."
                            })
                            CalculationNote(when (calories) {
                                CaloriesDisplay.TOTAL -> "Totals include resting calories."
                                CaloriesDisplay.ACTIVE -> "Active calories exclude rest."
                                else -> "Each chart uses its default calories."
                            })
                            if (oxygen == NightWindow.AUTOMATIC || breathing == NightWindow.AUTOMATIC) {
                                CalculationNote("Automatic checks sleep ±30 min, then daily readings.")
                            }
                            CalculationNote(if (manual) "Logged nights can fill gaps in watch data."
                                else "Logged nights stay in your log only.")
                            CalculationNote("HRV uses RMSSD from your device.")
                        }
                    }
                }
                item("maximum") {
                    CalculationGroup("Max heart rate · ${updated.maxHr} bpm") {
                        CalculationSwitch("Use profile estimate", maximum == 0) {
                            maximum = if (it) 0 else updated.maxHr.coerceIn(150, 220)
                        }
                        if (maximum != 0) GlassSlider(maximum.toFloat(), { maximum = it.roundToInt() },
                            range = 150f..220f, steps = 69,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Maximum heart rate in beats per minute" })
                    }
                }
                item("goal") {
                    CalculationGroup("Sleep goal · ${minutes / 60}h ${minutes % 60}m", "Adjusting this sets a manual goal.") {
                        GlassSlider(minutes.toFloat(), { minutes = (it / 15).roundToInt() * 15 }, range = 360f..600f, steps = 15,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Sleep goal in minutes" })
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculationGroup(title: String, note: String? = null, rows: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        rows()
        if (note != null) CalculationNote(note)
    }
}

@Composable
private fun CalculationNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading), color = Palette.textSecondary)
}

private val calculationRow: Modifier get() = Modifier.fillMaxWidth().heightIn(min = 50.dp)
    .clip(RoundedCornerShape(14.dp)).background(Palette.surface)

@Composable
private fun <T> CalculationChoice(
    title: String,
    value: T,
    choices: List<T>,
    label: (T) -> String,
    available: Set<T>? = null,
    select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        val stacked = maxWidth / LocalDensity.current.fontScale < 308.dp
        Row(calculationRow.clickable(role = Role.Button) { expanded = true }.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (stacked) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(label(value), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            } else {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(label(value), Modifier.weight(1f), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), tint = Palette.textSecondary)
        }
        GlassMenu(expanded, { expanded = false }) {
            choices.forEach { option ->
                val enabled = available == null || option in available
                GlassMenuItem(if (enabled) label(option) else "${label(option)} · No readings", { select(option); expanded = false }, selected = option == value, enabled = enabled)
            }
        }
    }
}

@Composable
private fun CalculationSwitch(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(calculationRow.toggleable(checked, role = Role.Switch, onValueChange = change).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Switch(checked, onCheckedChange = null)
    }
}
