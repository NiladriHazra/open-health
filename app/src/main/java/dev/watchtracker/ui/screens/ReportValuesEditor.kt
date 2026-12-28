package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.data.records.LabMarker
import dev.watchtracker.data.records.LabReport
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ResultFields(val value: String, val unit: String, val low: String, val high: String) {
    constructor(marker: LabMarker) : this(labNumber(marker.value), marker.unit,
        marker.low?.let(::labNumber).orEmpty(), marker.high?.let(::labNumber).orEmpty())

    fun parsed(marker: LabMarker): LabMarker? {
        fun number(raw: String) = raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        val result = number(value) ?: return null
        val lower = if (low.isBlank()) null else number(low) ?: return null
        val upper = if (high.isBlank()) null else number(high) ?: return null
        if (lower != null && upper != null && lower >= upper) return null
        return marker.copy(value = result, unit = unit.trim(), low = lower, high = upper)
    }
}

@Composable
internal fun ReportValuesEditor(
    store: HealthRecordStore, report: LabReport, initialValues: List<LabMarker>?,
    onClose: () -> Unit, onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val fields = remember(report) { (initialValues ?: report.markers).map { ResultFields(it) }.toMutableStateList() }
    val values = fields.mapIndexed { i, item -> item.parsed(report.markers[i]) }
    var saving by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val valid = values.none { it == null }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(onClose, enabled = !saving) { Icon(Icons.Outlined.Close, "Cancel edits") }
            Text("Edit biomarkers", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Button({
                saving = true
                issue = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { store.updateValues(report, values.requireNoNulls()) }
                        onSaved()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        issue = "Couldn’t save. Reopen this report and try again."
                        saving = false
                    }
                }
            }, enabled = !saving && valid && values != report.markers) { StatusText(if (saving) "Saving…" else "Save") }
        }
        Text("Use the units and limits on your report. Changing a unit won’t convert the value.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        issue?.let { Text(it, color = Palette.critical) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(fields.size) { i ->
                val marker = report.markers[i]
                val field = fields[i]
                val original = remember(marker) { ResultFields(marker) }
                Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(marker.name, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        if (field != original) TextButton({ fields[i] = original }, enabled = !saving) { Text("Reset") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabField("Value", field.value, Modifier.weight(1f), true) { fields[i] = field.copy(value = it) }
                        LabField("Unit", field.unit, Modifier.weight(1f)) { fields[i] = field.copy(unit = it) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabField("Lower", field.low, Modifier.weight(1f), true) { fields[i] = field.copy(low = it) }
                        LabField("Upper", field.high, Modifier.weight(1f), true) { fields[i] = field.copy(high = it) }
                    }
                    if (values[i] == null) Text("Check the result and range. Leave missing limits blank.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.critical)
                }
            }
        }
    }
}
