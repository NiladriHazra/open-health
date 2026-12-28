package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.IntakeLog
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

internal enum class TrackingIntent(val label: String) { TARGET("Target"), LIMIT("Limit"), NONE("None") }

internal enum class DrinkGroup { DAY, NIGHT, PIN }

internal data class DrinkOptions(
    val quick: Double, val night: Boolean = false, val pinned: Boolean = false, val defaultAmount: Double? = null,
    val alcoholLimit: Double? = null,
    val alcoholTarget: Double? = null,
) {
    val intent: TrackingIntent get() = when {
        alcoholLimit != null -> TrackingIntent.LIMIT
        alcoholTarget != null -> TrackingIntent.TARGET
        else -> TrackingIntent.NONE
    }

    fun tracking(mode: TrackingIntent, amount: Double) = copy(
        alcoholLimit = amount.takeIf { mode == TrackingIntent.LIMIT },
        alcoholTarget = amount.takeIf { mode == TrackingIntent.TARGET },
    )

    // An explicit zero is a chosen limit. No limit means log amounts without grading them.
    fun overAlcoholLimit(total: Double): Boolean? =
        alcoholLimit?.let { kotlin.math.round(total * 10) > kotlin.math.round(it * 10) }

    val group: DrinkGroup get() = when {
        pinned -> DrinkGroup.PIN
        night -> DrinkGroup.NIGHT
        else -> DrinkGroup.DAY
    }

    fun save(context: Context, kind: Intake) {
        context.getSharedPreferences("journal", 0).edit()
            .putFloat("quick_${kind.name}", quick.toFloat())
            .putBoolean("night_${kind.name}", night)
            .putBoolean("pin_${kind.name}", pinned)
            .putString("default_intake_${kind.name}", defaultAmount?.toString())
            .apply {
                if (kind == Intake.ALCOHOL) {
                    putString("alcohol_limit", alcoholLimit?.toString())
                    putString("alcohol_target", alcoholTarget?.toString())
                }
            }
            .apply()
    }

    companion object {
        fun load(context: Context, kind: Intake): DrinkOptions {
            val prefs = context.getSharedPreferences("journal", 0)
            return DrinkOptions(
                prefs.getFloat("quick_${kind.name}", kind.quick.toFloat()).toString().toDouble().takeIf { it > 0 && it.isFinite() } ?: kind.quick,
                prefs.getBoolean("night_${kind.name}", false),
                prefs.getBoolean("pin_${kind.name}", false),
                prefs.getString("default_intake_${kind.name}", null)?.let { IntakeLog.amount(it, allowZero = true) },
                if (kind == Intake.ALCOHOL) prefs.getString("alcohol_limit", null)?.let { IntakeLog.amount(it, allowZero = true) } else null,
                if (kind == Intake.ALCOHOL) prefs.getString("alcohol_target", null)?.let { IntakeLog.amount(it, allowZero = true) } else null,
            )
        }
    }
}

internal fun drinkSuggestions(
    options: Map<Intake, DrinkOptions>, enabled: Set<Intake>, answered: Set<Intake>, healthConnectWater: Double,
): Map<Intake, Double> = enabled.mapNotNull { kind ->
    if (kind in answered || (kind == Intake.WATER && healthConnectWater > 0)) return@mapNotNull null
    options[kind]?.defaultAmount?.let { kind to it }
}.toMap()

@Composable
internal fun DrinkSettings(kind: Intake, initial: DrinkOptions, onSave: (DrinkOptions) -> Unit, close: () -> Unit) {
    DrinkSettings(kind, initial, onSave, initial, false, close)
}

@Composable
internal fun DrinkSettings(
    kind: Intake, initial: DrinkOptions, onSave: (DrinkOptions) -> Unit,
    draft: DrinkOptions, showIntent: Boolean, close: () -> Unit, editDailyAmount: Boolean = false,
) {
    if (kind == Intake.ALCOHOL) {
        AlcoholSettings(initial, draft, showIntent, editDailyAmount, onSave, close)
        return
    }
    var quick by rememberSaveable { mutableStateOf(initial.quick) }
    var typing by rememberSaveable { mutableStateOf(false) }
    if (typing) DrinkAmountDialog(kind, quick, { quick = it }) { typing = false }
    var night by rememberSaveable { mutableStateOf(initial.night) }
    var pinned by rememberSaveable { mutableStateOf(initial.pinned) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(kind.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Quick add amount", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    StepButton(Icons.Filled.Remove) { quick = IntakeLog.step(kind, quick, false) }
                    Text(quickLabel(kind, quick), Modifier.clickable { typing = true }, style = MaterialTheme.typography.titleLarge)
                    StepButton(Icons.Filled.Add) { quick = IntakeLog.step(kind, quick, true) }
                }
                Text("Log time", style = MaterialTheme.typography.titleSmall)
                Text("This changes where your entry appears in the journal. Its date stays the same.", style = MaterialTheme.typography.bodySmall)
                Segmented(listOf("Daytime", "Nighttime"), if (night) 1 else 0, { night = it == 1 })
                TextButton({ pinned = !pinned }) { Text(if (pinned) "Unpin from journal" else "Pin to top of journal") }
            }
        },
        confirmButton = { TextButton({ onSave(initial.copy(quick = quick, night = night, pinned = pinned)); close() }) { Text("Save") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

@Composable
internal fun DrinkAmountDialog(
    kind: Intake, initial: Double, change: (Double) -> Unit, forDefault: Boolean = false, limit: Boolean = false,
    title: String? = null, emptyForZero: Boolean = false, close: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    var text by rememberSaveable { mutableStateOf(drinkEditorText(initial, emptyForZero)) }
    val amount = IntakeLog.amount(text, allowZero = forDefault || limit)
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title ?: if (limit) "Daily limit" else if (forDefault) "${kind.label} default" else "Edit amount") },
        text = {
            LaunchedEffect(focus) { focus.requestFocus() }
            TextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text(kind.unit) },
                singleLine = true, isError = text.isNotBlank() && amount == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = {
                    if (forDefault || limit) Text("Use zero for none. Enter up to one decimal place.")
                    else if (amount == null) Text("Enter a positive amount with up to one decimal place.")
                })
        },
        confirmButton = { TextButton({ amount?.let(change); close() }, enabled = amount != null) { Text("Done") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}

internal fun drinkEditorText(amount: Double, emptyForZero: Boolean) =
    if (amount == 0.0 && emptyForZero) "" else amount.toString().removeSuffix(".0")

@Composable
internal fun DrinkStepper(kind: Intake, value: Double, change: (Double) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    if (typing) DrinkAmountDialog(kind, value, change) { typing = false }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        @Composable
        fun Adjust(increase: Boolean) {
            val next = IntakeLog.step(kind, value, increase)
            GlassIconButton({ change(next) }, enabled = next != value) {
                Icon(if (increase) Icons.Filled.Add else Icons.Filled.Remove,
                    if (increase) "Increase amount" else "Decrease amount")
            }
        }
        Adjust(false)
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable { typing = true },
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(quickLabel(kind, value), Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Icon(Icons.Outlined.Edit, "Edit amount", Modifier.padding(start = 6.dp).size(16.dp), tint = Palette.textSecondary)
        }
        Adjust(true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlcoholSettings(
    initial: DrinkOptions, draft: DrinkOptions, showIntent: Boolean, editDailyAmount: Boolean,
    onSave: (DrinkOptions) -> Unit, close: () -> Unit,
) {
    var quick by rememberSaveable { mutableStateOf(draft.quick) }
    var night by rememberSaveable { mutableStateOf(draft.night) }
    var pinned by rememberSaveable { mutableStateOf(draft.pinned) }
    var mode by rememberSaveable { mutableStateOf(draft.intent) }
    var amount by rememberSaveable { mutableStateOf(draft.alcoholLimit ?: draft.alcoholTarget ?: 0.0) }
    var selecting by rememberSaveable { mutableStateOf(showIntent) }
    var editing by rememberSaveable { mutableStateOf<String?>(if (editDailyAmount) "daily" else null) }
    val edited = initial.copy(quick = quick, night = night, pinned = pinned).tracking(mode, amount)
    val amountTitle = if (mode == TrackingIntent.TARGET) "Daily target" else "Daily limit"
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Alcohol", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Cancel changes", tint = Palette.textSecondary)
                }
            }
            Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
                DrinkPreference("Tracking intent", "Choose how to display your total", { selecting = true }) {
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(mode.label, color = Palette.textSecondary)
                            Icon(Icons.Outlined.UnfoldMore, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
                        }
                        GlassMenu(expanded = selecting, onDismissRequest = { selecting = false }) {
                            TrackingIntent.entries.forEach { option ->
                                GlassMenuItem(option.label, { mode = option; selecting = false }, selected = mode == option)
                            }
                        }
                    }
                }
                if (mode != TrackingIntent.NONE) {
                    DrinkPreference(amountTitle, if (mode == TrackingIntent.TARGET) "Your reference amount" else "Your upper limit",
                        { editing = "daily" }) {
                        Text(quickLabel(Intake.ALCOHOL, amount), color = Palette.textSecondary)
                        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
                    }
                }
            }
            DrinkPreference("Quick add amount", "Amount per tap", { editing = "quick" }) {
                Text(quickLabel(Intake.ALCOHOL, quick), color = Palette.textSecondary)
                Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
            }
            Column(Modifier.clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
                DrinkPreference("Nighttime entry", "Show in the nighttime section") {
                    Switch(night, { night = it }, Modifier.semantics { contentDescription = "Nighttime entry" })
                }
                DrinkPreference("Pin to top", if (pinned) "Shown above day and night" else null) {
                    Switch(pinned, { pinned = it }, Modifier.semantics { contentDescription = "Pin to top of journal" })
                }
            }
            Button({ onSave(edited); close() }, enabled = initial != edited,
                modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
                Text("Save")
            }
        }
        if (editing == "daily") DrinkAmountDialog(Intake.ALCOHOL, amount, { amount = it }, limit = true,
            title = amountTitle, emptyForZero = initial.intent == TrackingIntent.NONE) { editing = null }
        if (editing == "quick") DrinkAmountDialog(Intake.ALCOHOL, quick, { quick = it },
            title = "Quick add amount") { editing = null }
    }
}

@Composable
private fun DrinkPreference(title: String, subtitle: String?, action: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)
        .then(if (action == null) Modifier else Modifier.clickable(role = Role.Button, onClick = action))
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        trailing()
    }
}
