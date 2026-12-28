package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.data.records.LabMarker
import dev.watchtracker.data.records.LabReport
import dev.watchtracker.data.records.MarkerEdit
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val LocalLabPreview = staticCompositionLocalOf<HealthRecordStore?> { null }

@Composable
internal fun LabMarkerEditor(
    store: HealthRecordStore, target: MarkerEdit?, saved: (Boolean) -> Unit, close: () -> Unit,
) {
    val marker = target?.original
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(marker?.name.orEmpty()) }
    var lab by rememberSaveable { mutableStateOf(target?.report?.lab.orEmpty()) }
    var date by rememberSaveable { mutableStateOf(target?.report?.date ?: LocalDate.now()) }
    var value by rememberSaveable { mutableStateOf(marker?.value?.toString().orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(marker?.unit.orEmpty()) }
    var low by rememberSaveable { mutableStateOf(marker?.low?.toString().orEmpty()) }
    var high by rememberSaveable { mutableStateOf(marker?.high?.toString().orEmpty()) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    fun submit(remove: Boolean) {
        if (saving) return
        fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
        val result = number(value)
        val lower = number(low)
        val upper = number(high)
        if (!remove) {
            issue = when {
                name.isBlank() -> "Enter a biomarker name."
                result == null -> "Enter a numeric result."
                low.isNotBlank() && lower == null || high.isNotBlank() && upper == null -> "Enter numeric limits or leave them blank."
                lower != null && upper != null && lower >= upper -> "Check the lower and upper limits."
                else -> null
            }
            if (issue != null) return
        }
        val updated = if (remove) null else LabMarker(name.trim(), requireNotNull(result), unit.trim(),
            lower, upper, marker?.category ?: "Other")
        saving = true
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (target == null) store.add(LabReport(date = date, lab = lab.trim(), markers = listOf(requireNotNull(updated))))
                    else store.edit(target, updated)
                }
            }.onSuccess { saved(remove) }.onFailure {
                saving = false
                issue = if (it is IllegalArgumentException || it is IllegalStateException) it.message
                    else "Couldn’t save this result. Try again."
            }
        }
    }
    Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (marker == null) "Add biomarker" else "Edit biomarker",
            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
        val stamp = date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
        if (target == null) {
            TextButton(onClick = dev.watchtracker.ui.components.datePickerAction(date) { date = it }) { Text("Report date · $stamp", color = Palette.textPrimary) }
            LabField("Lab (optional)", lab, Modifier.fillMaxWidth()) { lab = it }
        } else Text(lab.ifBlank { "Lab report" } + " · " + stamp, color = Palette.textSecondary)
        LabField("Biomarker", name, Modifier.fillMaxWidth()) { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabField("Value", value, Modifier.weight(1f), true) { value = it }
            LabField("Unit", unit, Modifier.weight(1f)) { unit = it }
        }
        Text("Use the reference range printed on your report. Leave missing limits blank.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabField("Lower limit", low, Modifier.weight(1f), true) { low = it }
            LabField("Upper limit", high, Modifier.weight(1f), true) { high = it }
        }
        issue?.let { Text(it, color = Palette.critical) }
        Button(onClick = { submit(false) }, enabled = !saving, busy = saving, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
            StatusText(if (saving) "Saving…" else "Save biomarker")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            GlassTextButton(onClick = close, enabled = !saving) { Text("Cancel") }
            if (marker != null) TextButton(onClick = { confirm = true }, enabled = !saving, destructive = true) {
                Text("Remove biomarker")
            }
        }
    }
    if (confirm && marker != null) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Remove ${marker.name}?") },
        text = { Text(if (target?.report?.markers?.size == 1) "This is the only result in this report. The report will also be removed."
            else "Other results in this report will stay unchanged.") },
        confirmButton = { TextButton(onClick = { confirm = false; submit(true) }, destructive = true) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
internal fun LabField(label: String, value: String, modifier: Modifier, number: Boolean = false, change: (String) -> Unit) {
    TextField(value = value, onValueChange = change, modifier = modifier,
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))
}
