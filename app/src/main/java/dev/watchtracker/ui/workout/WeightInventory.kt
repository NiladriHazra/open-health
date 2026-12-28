package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import dev.watchtracker.ui.components.PairAction
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.Equipment
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlin.math.round

private const val POUNDS = 2.2046226218
internal fun enteredWeight(raw: String, pounds: Boolean): Double? {
    val value = raw.replace(',', '.').toDoubleOrNull() ?: return null
    val kg = round(value / (if (pounds) POUNDS else 1.0) * 100) / 100
    return kg.takeIf { it in 0.1..100.0 }
}

internal data class WeightInventory(
    val bars: List<Double>, val plates: List<Double> = plateSizes,
    val disabledBars: Set<Double> = emptySet(), val disabledPlates: Set<Double> = emptySet(),
    val pounds: Boolean = false,
) : java.io.Serializable {
    val enabledBars get() = bars - disabledBars
    val enabledPlates get() = plates - disabledPlates
    val valid get() = enabledBars.isNotEmpty() && enabledPlates.isNotEmpty()
    fun label(value: Double) = if (pounds) "${kg(value * POUNDS)} lb" else "${kg(value)} kg"
    fun save(context: Context, equipment: Equipment) {
        if (!valid) return
        context.getSharedPreferences("loads_${equipment.name}", Context.MODE_PRIVATE).edit()
            .putString("bars", bars.joinToString(",")).putString("plates", plates.joinToString(","))
            .putString("disabledBars", disabledBars.joinToString(",")).putString("disabledPlates", disabledPlates.joinToString(","))
            .putBoolean("pounds", pounds).apply()
    }

    companion object {
        fun load(context: Context?, equipment: Equipment): WeightInventory {
            val fallback = WeightInventory(if (equipment == Equipment.SMITH) listOf(7.0, 11.0) else listOf(10.0, 15.0, 20.0))
            val prefs = context?.getSharedPreferences("loads_${equipment.name}", Context.MODE_PRIVATE) ?: return fallback
            fun sizes(key: String) = prefs.getString(key, null).orEmpty().split(",").mapNotNull {
                enteredWeight(it, false)
            }.distinct().take(40)
            return WeightInventory(sizes("bars"), sizes("plates"), sizes("disabledBars").toSet(),
                sizes("disabledPlates").toSet(), prefs.getBoolean("pounds", false)).takeIf { it.valid } ?: fallback
        }
    }
}

internal enum class WeightPanel { LIST, MENU, INPUT, SIX, ADDED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeightInventorySheet(
    equipment: Equipment, initial: WeightPanel = WeightPanel.LIST,
    dismiss: () -> Unit, saved: (WeightInventory) -> Unit,
) {
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    var stock by rememberSaveable {
        val original = WeightInventory.load(context.takeUnless { preview }, equipment)
        mutableStateOf(if (initial == WeightPanel.ADDED) original.copy(bars = original.bars + 6.0) else original)
    }
    var menu by rememberSaveable { mutableStateOf(initial == WeightPanel.MENU) }
    var entry by rememberSaveable { mutableStateOf(if (initial in listOf(WeightPanel.INPUT, WeightPanel.SIX)) "Bar" else "") }
    var raw by rememberSaveable { mutableStateOf(if (initial == WeightPanel.SIX) "6" else "") }
    fun units(pounds: Boolean) { stock = stock.copy(pounds = pounds) }
    OpenHealthBottomSheet(dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            ScreenHeader(equipment.label, dismiss, action = {
                Box {
                    PairAction("Add weight", { menu = true }) { Icon(Icons.Filled.Add, null, Modifier.size(24.dp), tint = Palette.textPrimary) }
                    GlassMenu(menu, { menu = false }) {
                        listOf("Bar", "Plate").forEach { type ->
                            GlassMenuItem("$type weight", { raw = ""; entry = type; menu = false })
                        }
                    }
                }
            })
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                UnitChoice(stock.pounds, ::units)
                listOf(true, false).forEach { bar ->
                    val all = if (bar) stock.bars else stock.plates
                    val off = if (bar) stock.disabledBars else stock.disabledPlates
                    fun update(next: Set<Double>) {
                        stock = if (bar) stock.copy(disabledBars = next) else stock.copy(disabledPlates = next)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (bar) "Bars" else "Plates", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        GlassTextButton({ update(if (off.isEmpty()) all.toSet() else emptySet()) }) {
                            Text(if (off.isEmpty()) "Deselect all" else "Select all")
                        }
                    }
                    ChoiceChips(all.sorted(), { it !in off }, stock::label, Modifier.padding(bottom = 12.dp)) {
                        update(if (it in off) off - it else off + it)
                    }
                }
            }
            if (stock.valid) PillButton("Save equipment", {
                if (!preview) stock.save(context, equipment)
                saved(stock)
            }, Modifier.ownRow()) else Text("Select at least one bar and one plate.", color = Palette.textSecondary)
        }
    }
    if (entry.isNotEmpty()) {
        val isBar = entry == "Bar"
        val list = if (isBar) stock.bars else stock.plates
        var pounds by rememberSaveable { mutableStateOf(stock.pounds) }
        val value = enteredWeight(raw, pounds)
        val error = when {
            list.size >= 40 -> "You can save up to 40 sizes."
            value == null && raw.isNotBlank() -> "Enter a weight between 0.1 and 100 kg."
            value in list -> "This weight is already listed."
            else -> null
        }
        OpenHealthBottomSheet({ entry = "" }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ScreenHeader("$entry weight", { entry = "" })
                val focus = remember { FocusRequester() }
                TextField(raw, { if (it.length <= 7 && it.matches(Regex("[0-9]*[.,]?[0-9]{0,2}"))) raw = it },
                    Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("Weight") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = error != null)
                LaunchedEffect(Unit) { focus.requestFocus() }
                UnitChoice(pounds) { pounds = it }
                if (error != null) Text(error, color = Palette.critical)
                Button({
                    if (value != null && error == null) {
                        stock = if (isBar) stock.copy(bars = list + value) else stock.copy(plates = list + value)
                        entry = ""
                    }
                }, enabled = value != null && error == null, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
                    Text("Add weight")
                }
            }
        }
    }
}

@Composable
private fun UnitChoice(pounds: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Unit", Modifier.weight(1f), color = Palette.textPrimary)
        Segmented(listOf("kg", "lb"), if (pounds) 1 else 0, { change(it == 1) })
    }
}
