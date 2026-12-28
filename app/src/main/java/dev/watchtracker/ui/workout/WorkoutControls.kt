package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.theme.Palette

internal data class WorkoutControls(
    val rest: Int = 120,
    val interval: Int = 60,
    val haptic: Boolean = true,
    val confirm: Boolean = true,
    val plates: Boolean = false,
    val autofill: Boolean = false,
) {
    fun save(context: Context) {
        context.getSharedPreferences("strength_controls", Context.MODE_PRIVATE).edit()
            .putInt("rest", rest).putInt("interval", interval).putBoolean("haptic", haptic)
            .putBoolean("confirm", confirm).putBoolean("plates", plates).putBoolean("autofill", autofill).apply()
    }

    companion object {
        fun load(context: Context): WorkoutControls {
            val p = context.getSharedPreferences("strength_controls", Context.MODE_PRIVATE)
            return WorkoutControls(
                p.getInt("rest", 120).coerceIn(10, 300), p.getInt("interval", 60).coerceIn(10, 300),
                p.getBoolean("haptic", true), p.getBoolean("confirm", true),
                p.getBoolean("plates", false), p.getBoolean("autofill", false),
            )
        }
    }
}

internal enum class LivePanel { MENU, SETTINGS, REST, CHANGED, WATCH, SOURCE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutSettings(options: WorkoutControls, panel: LivePanel, change: (WorkoutControls) -> Unit, close: () -> Unit) {
    var picker by rememberSaveable { mutableStateOf(if (panel == LivePanel.REST || panel == LivePanel.CHANGED) "Default rest time" else "") }
    var seconds by rememberSaveable { mutableIntStateOf(if (panel == LivePanel.CHANGED) 130 else options.rest) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ScreenHeader("Workout settings", close)
            val setting = Modifier.fillMaxWidth()
            @Composable fun timing(label: String, value: Int, detail: String, first: Boolean = false, last: Boolean = false) = GroupRow(first, last) {
                Row(setting.clickable(role = Role.Button) { seconds = value; picker = label }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(label, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(detail, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(restDuration(value), color = Palette.textPrimary)
                }
            }
            @Composable fun toggle(label: String, detail: String, enabled: Boolean, first: Boolean = false, last: Boolean = false, onSet: (Boolean) -> Unit) = GroupRow(first, last) {
                Row(setting.toggleable(enabled, role = Role.Switch, onValueChange = onSet).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(label, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(detail, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(enabled, null)
                }
            }
            GroupRow(first = true, last = true) { Row(setting.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(23.dp), tint = Palette.textSecondary)
                Column(Modifier.weight(1f)) {
                    Text("Recording on this phone", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Text("Sets and timers are logged here. Live watch heart rate isn’t available.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            } }
            @Composable fun heading(text: String) = Text(text, Modifier.padding(start = 16.dp, top = 8.dp),
                color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
            heading("Rest timer")
            timing("Default rest time", options.rest, "Used when no rest time is set.", first = true, last = true)
            heading("Workout flow")
            Column {
                toggle("Interval haptic", "Vibrate during an active set.", options.haptic, first = true) { change(options.copy(haptic = it)) }
                if (options.haptic) timing("Interval", options.interval, "Time between vibrations.")
                toggle("Set confirmation", "Start a set to mark it done.", options.confirm) { change(options.copy(confirm = it)) }
                toggle("Open plates first", "Calculator before keypad.", options.plates) { change(options.copy(plates = it)) }
                toggle("Auto-fill sets", "Repeat weights and reps in matching sets.", options.autofill, last = true) { change(options.copy(autofill = it)) }
            }
        }
    }
    if (picker.isNotEmpty()) {
        OpenHealthBottomSheet(onDismissRequest = { picker = "" }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                ScreenHeader(picker, { picker = "" })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton({ seconds -= 10 }, enabled = seconds > 10) { Icon(Icons.Filled.Remove, "Subtract ten seconds") }
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(Palette.textPrimary)
                        .padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        Text(restDuration(seconds), style = headingStyle(32.sp).copy(fontFeatureSettings = "tnum"), color = Palette.background)
                    }
                    GlassIconButton({ seconds += 10 }, enabled = seconds < 300) { Icon(Icons.Filled.Add, "Add ten seconds") }
                }
                PillButton("Save", {
                    change(if (picker == "Interval") options.copy(interval = seconds) else options.copy(rest = seconds))
                    picker = ""
                }, Modifier.ownRow())
            }
        }
    }
}
