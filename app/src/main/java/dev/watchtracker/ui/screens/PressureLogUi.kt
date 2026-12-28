package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.ManualPressureStore
import dev.watchtracker.domain.BloodPressure
import dev.watchtracker.domain.PressureEntry
import dev.watchtracker.domain.PressureReadings
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal val LocalPressureLog = staticCompositionLocalOf<ManualPressureStore?> { null }
private val pressureDate = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val ink = Color(0xffec587d)
private fun BloodPressure.display() = "${systolic.roundToInt()}/${diastolic.roundToInt()} mmHg"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PressureLogCard(
    imported: List<BloodPressure>, zone: ZoneId, initialDay: LocalDate = LocalDate.now(zone),
    startAdding: Boolean = false, initialSaved: BloodPressure? = null,
    prompt: (@Composable (() -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = LocalPressureLog.current ?: remember(context) { ManualPressureStore.get(context) }
    val local by store.readings.collectAsState()
    val rows = remember(imported, local) { PressureReadings.history(imported, local) }
    val latest = rows.firstOrNull { it.reading.time.atZone(zone).toLocalDate() <= initialDay }?.reading
    var history by rememberSaveable { mutableStateOf(initialSaved != null) }
    var form by rememberSaveable { mutableStateOf(startAdding) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var saved by rememberSaveable { mutableStateOf(if (initialSaved != null) "Blood pressure added" else null) }
    var savedTime by rememberSaveable { mutableStateOf(initialSaved?.time?.toEpochMilli()) }
    val shape = dev.watchtracker.ui.components.CardShape
    if (prompt != null) prompt { editing = null; form = true }
    else Row(Modifier.fillMaxWidth().cardSurface(shape)
        .clickable(role = Role.Button, onClickLabel = "View blood pressure") {
            if (rows.isEmpty()) { editing = null; form = true } else { saved = null; history = true }
        }.padding(start = 16.dp, end = 10.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        dev.watchtracker.ui.components.ObjectArt(dev.watchtracker.R.drawable.art_pressure, 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Blood pressure", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(latest?.let { it.display() + " · " + pressureDate.format(it.time.atZone(zone)) }
                ?: if (rows.isEmpty()) "Log a reading from your cuff" else "No reading by this date",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        GlassIconButton(onClick = { editing = null; form = true }) {
            Icon(Icons.Outlined.Add, "Add blood pressure", tint = Palette.textPrimary)
        }
    }
    if (form || history) OpenHealthBottomSheet(
        onDismissRequest = { form = false; history = false },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        if (form) {
            val entry = local.find { it.time.toEpochMilli() == editing }
            PressureForm(entry, rows, zone, initialDay, onClose = { form = false }) { current ->
                store.replace(entry, current)
                savedTime = current?.time?.toEpochMilli()
                saved = when {
                    current == null -> "Reading deleted"
                    entry == null -> "Blood pressure added"
                    else -> "Reading updated"
                }
                form = false
                history = true
            }
        } else if (saved != null && savedTime != null) {
            val reading = local.find { it.time.toEpochMilli() == savedTime }
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(64.dp).background(ink.copy(alpha = .12f), CircleShape).padding(15.dp), tint = ink)
                Text(saved.orEmpty(), color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                if (reading != null) {
                    Text(reading.display(), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
                    Text(pressureDate.format(reading.time.atZone(zone)) + " · " + reading.time.formatTime(zone), color = Palette.textSecondary)
                }
                PressureButton("View readings") { saved = null }
                GlassTextButton({ saved = null; history = false }, prominent = true) { Text("Done") }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(saved ?: "Blood pressure", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                    Text("Manual readings stay on this phone. Connected readings are read-only.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                item { PressureButton("Add reading") { editing = null; form = true } }
                items(rows) { row ->
                    val value = row.reading
                    Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
                        .clickable(enabled = row.manual, role = Role.Button, onClickLabel = "Edit reading") {
                            editing = value.time.toEpochMilli()
                            form = true
                        }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(value.display(), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            Text(pressureDate.format(value.time.atZone(zone)) + " · " + value.time.formatTime(zone) +
                                if (row.manual) " · Manual" else " · Health Connect",
                                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        if (row.manual) Icon(Icons.Outlined.Edit, "Edit", tint = Palette.textSecondary, modifier = Modifier.size(18.dp))
                    }
                }
                if (imported.isNotEmpty()) item { BloodPressureCard(imported, zone) }
            }
        }
    }
}

@Composable
private fun PressureForm(
    previous: BloodPressure?, rows: List<PressureEntry>, zone: ZoneId, initialDay: LocalDate,
    onClose: () -> Unit, onSave: (BloodPressure?) -> Unit,
) {
    val original = previous?.time?.atZone(zone)
    var sys by rememberSaveable { mutableStateOf(previous?.systolic?.roundToInt()?.toString().orEmpty()) }
    var dia by rememberSaveable { mutableStateOf(previous?.diastolic?.roundToInt()?.toString().orEmpty()) }
    var date by rememberSaveable { mutableStateOf(original?.toLocalDate() ?: initialDay) }
    var time by rememberSaveable { mutableStateOf((original?.toLocalTime() ?: LocalTime.now(zone)).withSecond(0).withNano(0)) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (previous == null) "Add blood pressure" else "Edit blood pressure",
            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
        Text("Enter the numbers from your cuff in mmHg. This reading stays on this phone.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PressureField("Systolic", sys) { sys = it; problem = null }
            PressureField("Diastolic", dia) { dia = it; problem = null }
        }
        Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = dev.watchtracker.ui.components.datePickerAction(date) {
                date = it
                problem = null
            }) { Text(pressureDate.format(date), color = Palette.textPrimary) }
            TextButton(onClick = dev.watchtracker.ui.components.timePickerAction(time) {
                time = it
                problem = null
            }) { Text(time.formatTime(), color = Palette.textPrimary) }
        }
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PressureButton(if (previous == null) "Save reading" else "Save changes") {
            val instant = date.atTime(time).atZone(zone)
            if (instant.toLocalTime() != time) {
                problem = "This time doesn’t exist on that date. Choose another time."
            } else {
                val reading = BloodPressure(instant.toInstant(), sys.toDoubleOrNull() ?: 0.0, dia.toDoubleOrNull() ?: 0.0)
                problem = PressureReadings.issue(reading, rows, previous, Instant.now())
                if (problem == null) onSave(reading)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            GlassTextButton(onClick = onClose) { Text("Cancel") }
            if (previous != null) TextButton(onClick = { confirm = true }) {
                Text("Delete reading", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete reading?") },
        text = { Text("This removes the manual reading from this phone.") },
        confirmButton = { TextButton(onClick = { onSave(null) }, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
private fun RowScope.PressureField(label: String, value: String, onChange: (String) -> Unit) {
    TextField(value = value, onValueChange = { if (it.length <= 3 && it.all { c -> c in '0'..'9' }) onChange(it) },
        label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
}

@Composable
private fun PressureButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
