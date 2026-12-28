package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.HeartZones
import dev.watchtracker.domain.ZoneMethod
import dev.watchtracker.domain.ZonePreferences
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.HrRestColor
import dev.watchtracker.ui.components.HrZoneColors
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.profile.PolishedSlider
import dev.watchtracker.ui.theme.Palette
import kotlin.math.roundToInt

internal data class HeartZoneBand(val first: Int, val last: Int?) {
    val label: String get() = if (last == null) "$first+ bpm" else "$first–$last bpm"
}

/** Derive inclusive whole-beat ranges from the same classifier as the daily and workout charts.
 * The first band is below Zone 1 and contributes no zone minutes. */
internal fun heartZoneBands(maxHr: Int): List<HeartZoneBand> =
    if (maxHr <= 0) emptyList() else heartZoneBands(HeartZones.maximum(maxHr))

internal fun heartZoneBands(scale: HeartZones): List<HeartZoneBand> =
    (listOf(0) + scale.starts).mapIndexed { i, start -> HeartZoneBand(start, scale.starts.getOrNull(i)?.minus(1)) }

private val ZoneMethod.title: String get() = when (this) {
    ZoneMethod.MAX_HR -> "Max HR"
    ZoneMethod.RESERVE -> "HR reserve"
    ZoneMethod.THRESHOLD -> "Lactate threshold"
    ZoneMethod.MANUAL -> "Manual"
}

private val zoneSaver = listSaver<ZonePreferences, Any>(
    save = { listOf(it.method.name, it.resting, it.threshold, it.cycling) + it.manual },
    restore = { ZonePreferences(ZoneMethod.valueOf(it[0] as String), it[1] as Int, it[2] as Int,
        it[3] as Boolean, it.drop(4).map { bpm -> bpm as Int }) },
)

internal enum class ZoneEditor { METHOD, MAXIMUM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeartZoneSettings(
    settings: UserSettings,
    save: (UserSettings) -> Unit,
    close: () -> Unit,
    initial: ZoneEditor? = null,
    recentResting: Int? = null,
) {
    var pending by rememberSaveable(settings.maxHrOverride) { mutableIntStateOf(settings.maxHrOverride) }
    var editor by rememberSaveable { mutableStateOf(initial) }
    val estimate = settings.copy(maxHrOverride = 0).maxHr
    val maximum = pending.takeIf { it > 0 } ?: estimate
    var plan by rememberSaveable(settings.zonePreferences, stateSaver = zoneSaver) {
        mutableStateOf(settings.zonePreferences)
    }
    val scale = remember(plan, maximum) { plan.resolve(maximum) }
    val bands = remember(scale) { scale?.let(::heartZoneBands).orEmpty() }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(64.dp)) {
                    GlassIconButton(close) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
                    }
                }
                Text("Heart rate zones", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                GlassTextButton({
                    val updated = settings.copy(maxHrOverride = pending, zonePreferences = plan)
                    if (updated != settings) save(updated)
                    close()
                }, Modifier.widthIn(min = 64.dp), enabled = scale != null, prominent = true) {
                    Text("Save")
                }
            }
            HorizontalDivider(color = Palette.divider)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                ZoneHeading("Settings")
                ZoneSetting("Method", plan.method.title) { editor = ZoneEditor.METHOD }
                Spacer(Modifier.height(8.dp))
                ZoneSetting("Maximum heart rate", "$maximum bpm") { editor = ZoneEditor.MAXIMUM }
                Text(if (pending > 0) "Set manually" else "Estimated from your profile",
                    Modifier.padding(start = 12.dp, top = 8.dp), color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodySmall)
                if (plan.method == ZoneMethod.RESERVE) {
                    Spacer(Modifier.height(8.dp))
                    ZoneSetting("Resting heart rate", "${plan.resting} bpm") { editor = ZoneEditor.METHOD }
                } else if (plan.method == ZoneMethod.THRESHOLD) {
                    Spacer(Modifier.height(8.dp))
                    ZoneSetting(if (plan.cycling) "Cycling threshold" else "Running threshold",
                        "${plan.threshold} bpm") { editor = ZoneEditor.METHOD }
                }
                Spacer(Modifier.height(20.dp))
                ZoneHeading("Zones")
                if (scale == null) {
                    Text("Adjust your zones for this maximum.", color = MaterialTheme.colorScheme.error)
                    GlassTextButton({ editor = ZoneEditor.METHOD }) { Text("Edit zones") }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
                    bands.forEachIndexed { index, band ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Palette.divider)
                        ZoneBandRow(index, band, plan.method)
                    }
                }
                if (scale != null) Text("Zone 0 is excluded from zone time.", Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
    }
    when (editor) {
        ZoneEditor.MAXIMUM -> MaximumHeartRateEditor(estimate, pending, { editor = null }) {
            pending = it
            editor = null
        }
        ZoneEditor.METHOD -> ZoneMethodEditor(plan, maximum, recentResting, { editor = null }) {
            plan = it
            editor = null
        }
        null -> Unit
    }
}

@Composable
private fun ZoneHeading(label: String) {
    Text(label, Modifier.padding(start = 4.dp, bottom = 10.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
}

@Composable
private fun ZoneSetting(label: String, value: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface)
        .clickable(role = Role.Button, onClick = open).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (LocalDensity.current.fontScale > 1.2f) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(value, color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Text(label, Modifier.weight(1f).padding(end = 8.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(value, color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.width(6.dp))
        Chevron(tint = Palette.textSecondary)
    }
}

@Composable
private fun ZoneBandRow(index: Int, band: HeartZoneBand, method: ZoneMethod) {
    val percentage = when (index) {
        0 -> "Below 50%"
        5 -> "90%+"
        else -> "${40 + index * 10}–${50 + index * 10}%"
    }
    val dot = if (index == 0) HrRestColor else HrZoneColors[index - 1]
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(8.dp).background(dot, CircleShape))
        Spacer(Modifier.width(10.dp))
        val stacked = LocalDensity.current.fontScale > 1.35f
        FlowRow(Modifier.weight(1f).padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Zone $index", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (method == ZoneMethod.MAX_HR || method == ZoneMethod.RESERVE) {
                Text(percentage, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            if (stacked) Text(band.label, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        }
        if (!stacked) Text(band.label, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = Palette.textPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaximumHeartRateEditor(
    estimate: Int, current: Int, close: () -> Unit, done: (Int) -> Unit,
) {
    var custom by rememberSaveable { mutableStateOf(current > 0) }
    var bpm by rememberSaveable { mutableIntStateOf((current.takeIf { it > 0 } ?: estimate).coerceIn(150, 220)) }
    fun adjust(value: Int) {
        custom = true
        bpm = value.coerceIn(150, 220)
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text("Maximum heart rate",
                    Modifier.fillMaxWidth().semantics { heading() }, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("Use your profile or a measured maximum.",
                    Modifier.padding(top = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textSecondary)
                Column(Modifier.selectableGroup()) {
                    ZoneChoice("Use profile estimate", "$estimate bpm · Updates with your profile", !custom) {
                        custom = false
                        bpm = estimate.coerceIn(150, 220)
                    }
                    HorizontalDivider(color = Palette.divider)
                    ZoneChoice("Set manually", "Use a maximum you’ve measured.", custom) { custom = true }
                }
                if (custom || estimate in 150..220) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GlassIconButton({ adjust(bpm - 1) }, enabled = bpm > 150) { Icon(Icons.Filled.Remove, "Decrease by one bpm") }
                        Text("$bpm bpm", Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), color = Palette.textPrimary)
                        GlassIconButton({ adjust(bpm + 1) }, enabled = bpm < 220) { Icon(Icons.Filled.Add, "Increase by one bpm") }
                    }
                    PolishedSlider(bpm.toFloat(), { adjust(it.roundToInt()) }, 150f..220f, 69) {}
                }
            }
            Spacer(Modifier.height(12.dp))
            PillButton("Done", { done(if (custom) bpm else 0) }, Modifier.ownRow().heightIn(min = 42.dp))
        }
    }
}

@Composable
private fun ZoneChoice(title: String, hint: String, selected: Boolean, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = select)
        .heightIn(min = 64.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZoneMethodEditor(
    initial: ZonePreferences, maximum: Int, recentResting: Int?, close: () -> Unit, done: (ZonePreferences) -> Unit,
) {
    var plan by rememberSaveable(stateSaver = zoneSaver) { mutableStateOf(initial) }
    val scale = remember(plan, maximum) { plan.resolve(maximum) }
    fun choose(method: ZoneMethod) {
        val next = plan.copy(method = method)
        plan = when {
            method == ZoneMethod.MANUAL && next.manual.size != 5 ->
                next.copy(manual = scale?.starts ?: HeartZones.maximum(maximum).starts)
            method == ZoneMethod.RESERVE && next.resting == 0 && recentResting != null ->
                next.copy(resting = recentResting)
            else -> next
        }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
            .padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            Text("Zone calculation", Modifier.fillMaxWidth().semantics { heading() }.padding(bottom = 12.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Column(Modifier.selectableGroup()) {
                    ZoneMethod.entries.forEach { method ->
                        val hint = when (method) {
                            ZoneMethod.MAX_HR -> "Percent of your maximum heart rate"
                            ZoneMethod.RESERVE -> "Use your resting and maximum rates"
                            ZoneMethod.THRESHOLD -> "Use a measured running or cycling threshold"
                            ZoneMethod.MANUAL -> "Set each zone’s lower limit"
                        }
                        ZoneChoice(method.title, hint, plan.method == method) { choose(method) }
                    }
                }
                when (plan.method) {
                    ZoneMethod.RESERVE -> {
                        ZoneField("Resting heart rate", plan.resting, scale == null) { plan = plan.copy(resting = it) }
                        if (recentResting != null && plan.resting == recentResting) {
                            ZoneHint("From your last 30 days · Saved as a fixed rate")
                        }
                    }
                    ZoneMethod.THRESHOLD -> {
                        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (cycling in listOf(false, true)) {
                                FilterChip(selected = plan.cycling == cycling, modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (plan.cycling != cycling) plan = plan.copy(cycling = cycling, threshold = 0)
                                    }, label = { Text(if (cycling) "Cycling" else "Running") })
                            }
                        }
                        ZoneField("Threshold", plan.threshold, scale == null) { plan = plan.copy(threshold = it) }
                        ZoneHint("Friel zones · Under 50% of max is Zone 0")
                    }
                    ZoneMethod.MANUAL -> {
                        plan.manual.forEachIndexed { i, value ->
                            val previous = plan.manual.getOrNull(i - 1) ?: 24
                            ZoneField("Zone ${i + 1} starts at", value, value <= previous || value > maximum) {
                                plan = plan.copy(manual = plan.manual.toMutableList().apply { set(i, it) })
                            }
                        }
                    }
                    ZoneMethod.MAX_HR -> Unit
                }
            }
            if (scale == null) {
                val hint = when (plan.method) {
                    ZoneMethod.RESERVE -> "Enter 25–${maximum - 10} bpm."
                    ZoneMethod.MANUAL -> "Use increasing values from 25 to $maximum bpm."
                    ZoneMethod.THRESHOLD -> "Enter a threshold that fits your max of $maximum bpm."
                    ZoneMethod.MAX_HR -> "Check your maximum heart rate."
                }
                ZoneHint(hint)
            }
            Spacer(Modifier.height(10.dp))
            Button({ done(plan) }, enabled = scale != null, modifier = Modifier.ownRow().heightIn(min = 42.dp), tint = Palette.ink) {
                Text("Done", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun ZoneField(label: String, bpm: Int, invalid: Boolean, edit: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        TextField(
            value = if (bpm == 0) "" else bpm.toString(),
            onValueChange = { text ->
                if (text.length <= 3 && text.all { it.isDigit() }) edit(text.toIntOrNull() ?: 0)
            },
            modifier = Modifier.widthIn(max = 138.dp).semantics { contentDescription = "$label in beats per minute" },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, suffix = { Text("bpm") }, isError = invalid && bpm > 0,
            textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun ZoneHint(message: String) {
    Text(message, Modifier.padding(top = 6.dp), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
}
