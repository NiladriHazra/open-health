package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.math.BigDecimal
import java.math.RoundingMode

internal enum class ActivityAmount(val label: String, val primary: String, val alternate: String, val factor: Double) {
    ENERGY("Active energy", "kcal", "kJ", 4.184),
    DISTANCE("Distance", "km", "mi", 1.0 / 1.609344);

    fun convert(value: String, toAlternate: Boolean): String {
        val number = value.toDoubleOrNull() ?: return ""
        val converted = if (toAlternate) number * factor else number / factor
        if (!converted.isFinite()) return ""
        return BigDecimal.valueOf(converted).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    fun valid(value: String) = value.isBlank() || value.toDoubleOrNull()?.let {
        if (this == ENERGY) it in 0.0..999999.0 else it in 0.001..99999.0
    } == true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityNumber(
    kind: ActivityAmount, value: String, alternate: Boolean, enabled: Boolean,
    initiallyOpen: Boolean = false, apply: (String, Boolean) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    val unit = if (alternate) kind.alternate else kind.primary
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { open = true }
        .heightIn(min = 52.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(kind.label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
        Row(Modifier.background(Palette.surfaceHigh, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value.ifEmpty { "—" }, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(unit, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Palette.textMuted)
        }
    }
    if (!open) return
    var draft by rememberSaveable { mutableStateOf(value) }
    var sourceUnit by rememberSaveable { mutableStateOf(alternate) }
    var targetUnit by rememberSaveable { mutableStateOf(alternate) }
    val display = if (targetUnit == sourceUnit) draft else kind.convert(draft, targetUnit)
    val valid = kind.valid(display) && draft != "."
    OpenHealthBottomSheet(onDismissRequest = { open = false }, containerColor = Palette.background,
        contentColor = Palette.textPrimary, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton({ open = false }) { Text("Cancel") }
                Text(kind.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                GlassTextButton({
                    apply(display.toDoubleOrNull()?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }.orEmpty(), targetUnit)
                    open = false
                }, enabled = valid, prominent = true) { Text("Save") }
            }
            Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(display.ifEmpty { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton({ draft = ""; sourceUnit = targetUnit }) { Text("Clear", color = Palette.textSecondary) }
            }
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(kind.primary, kind.alternate).forEachIndexed { i, label ->
                    val selected = targetUnit == (i == 1)
                    Box(Modifier.clip(RoundedCornerShape(24.dp)).background(if (selected) Palette.textPrimary else Palette.surface)
                        .selectable(selected, role = Role.RadioButton) { targetUnit = i == 1 }
                        .sizeIn(minWidth = 64.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = if (selected) Palette.background else Palette.textPrimary)
                    }
                }
            }
            if (!valid) Text(if (kind == ActivityAmount.DISTANCE) "Choose a distance from 0.001 to 99,999." else "Choose an energy value up to 999,999.",
                style = MaterialTheme.typography.bodySmall, color = Palette.critical)
            listOf("123", "456", "789", ".0<").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        Box(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
                            .background(Palette.surface).clickable(role = Role.Button) {
                                val result = when (key) {
                                    '<' -> display.dropLast(1)
                                    '.' -> if ('.' in display) display else display.ifBlank { "0" } + "."
                                    else -> if (display == "0") key.toString() else display + key
                                }
                                if (result.length <= 14 && result.substringAfter('.', "").length <= 6) {
                                    sourceUnit = targetUnit
                                    draft = result
                                }
                            }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            if (key == '<') Icon(Icons.Outlined.Backspace, "Backspace")
                            else Text(key.toString(), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}
