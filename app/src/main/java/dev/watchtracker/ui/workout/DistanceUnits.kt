package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.screens.LocalTodayPreview
import dev.watchtracker.ui.theme.Palette
import java.util.Locale

/** Display conversions only. GPS distances and all stored pace samples remain metric. */
internal enum class DistanceUnit(val label: String, val symbol: String, val metres: Double) {
    MILES("Miles", "mi", 1609.344), KM("Kilometers", "km", 1000.0);

    fun fromKm(km: Double) = km * 1000.0 / metres
    fun pace(secondsPerKm: Double) = secondsPerKm * metres / 1000.0
    fun formatKm(km: Double, decimals: Int = 2) =
        "%.${decimals}f $symbol".format(Locale.getDefault(), fromKm(km))
}

private object DistancePreference {
    private fun preferences(context: Context) =
        context.getSharedPreferences("measurement_units", Context.MODE_PRIVATE)

    private var selected by mutableStateOf<DistanceUnit?>(null)

    fun read(context: Context): DistanceUnit = selected ?: run {
        val saved = preferences(context).getString("distance", null)
        DistanceUnit.entries.firstOrNull { it.name == saved } ?: DistanceUnit.KM
    }

    fun save(context: Context, value: DistanceUnit) {
        preferences(context).edit().putString("distance", value.name).apply()
        selected = value
    }
}

@Composable
internal fun distanceUnit(): DistanceUnit {
    if (LocalManualActivityPreview.current || LocalTodayPreview.current != null) return DistanceUnit.KM
    return DistancePreference.read(LocalContext.current)
}

@Composable
internal fun DistanceUnitsSheet(
    preview: Boolean, close: () -> Unit, initial: DistanceUnit? = null, picker: DistanceUnit? = null,
    saved: (DistanceUnit) -> Unit = {},
) {
    val context = LocalContext.current
    val current = if (preview) DistanceUnit.KM else distanceUnit()
    var draft by rememberSaveable { mutableStateOf(initial ?: current) }
    var choice by rememberSaveable { mutableStateOf(picker) }
    FitnessSheet("Units of measurement", close) {
        SoftCard(onClick = { choice = draft }) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Distance", Modifier.weight(1f), color = Palette.textPrimary)
                Text(draft.symbol, color = Palette.textSecondary)
                Spacer(Modifier.width(8.dp))
                Chevron(tint = Palette.textSecondary)
            }
        }
        Text("Applies to workouts, maps, pace and splits. Your recorded distances stay the same.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Button(onClick = {
            if (!preview) DistancePreference.save(context, draft)
            saved(draft)
            close()
        }, enabled = draft != current, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
            Text("Save")
        }
    }
    if (choice != null) FitnessSheet("Select distance unit", { choice = null }) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DistanceUnit.entries.forEach { unit ->
                val active = choice == unit
                Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(17.dp))
                    .background(if (active) Palette.textPrimary.copy(alpha = .09f) else Palette.surface)
                    .selectable(active, role = Role.RadioButton) { choice = unit }
                    .padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(unit.label, Modifier.weight(1f), color = Palette.textPrimary)
                    RadioButton(active, null)
                }
            }
        }
        dev.watchtracker.ui.onboarding.BigButton("Done", { choice?.let { draft = it }; choice = null })
    }
}
