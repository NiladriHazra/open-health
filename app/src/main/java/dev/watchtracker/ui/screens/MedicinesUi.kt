package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.meds.Dose
import dev.watchtracker.data.meds.DoseState
import dev.watchtracker.data.meds.Medicine
import dev.watchtracker.data.meds.MedicineStore
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TimeInput
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val doseTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val medColors = listOf(0xFF3B82F6, 0xFF2BC48A, 0xFFF2803A, 0xFFE5484D, 0xFF8B7CF6, 0xFFE0A33A)

/**
 * The day's medicines inside the journal: each dose with its time and a Taken / Skip toggle,
 * this week's adherence, and add. Reminders fire at each dose time with Taken and Skip buttons.
 */
@Composable
fun MedicinesSection(date: LocalDate) {
    val context = LocalContext.current
    val store = remember { MedicineStore.get(context) }
    val meds by store.medicines.collectAsState()
    val log by store.log.collectAsState()
    var editing by remember { mutableStateOf<Medicine?>(null) }
    var adding by remember { mutableStateOf(false) }
    val doses = remember(meds, date) { store.doses(date) }
    val (taken, due) = remember(meds, log) { store.adherence() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(top = 14.dp, start = 2.dp), verticalAlignment = Alignment.Bottom) {
            Text("Medicines", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
            if (due > 0) Text("$taken of $due taken this week", style = MaterialTheme.typography.labelMedium, color = if (taken == due) JGood else Palette.textMuted)
        }
        doses.forEach { d -> DoseRow(d, log[d.key], onSet = { store.mark(d.key, it) }, onEdit = { editing = d.medicine }) }
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).border(1.dp, Palette.hairline, shape).clickable(role = Role.Button) { adding = true }.pressSquish(0.98f).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            Spacer(Modifier.width(10.dp))
            Text(if (meds.isEmpty()) "Add a medicine to get reminders" else "Add medicine", style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
        }
    }
    if (adding || editing != null) {
        MedicineSheet(editing, onSave = { store.save(it); adding = false; editing = null }, onDelete = { id -> store.delete(id); editing = null }) { adding = false; editing = null }
    }
}

@Composable
private fun DoseRow(d: Dose, state: DoseState?, onSet: (DoseState?) -> Unit, onEdit: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val late = state == null && d.at.isBefore(LocalDateTime.now())
    EntryRow(Icons.Outlined.Medication, Color(d.medicine.color), d.medicine.name, onClick = onEdit) {
        Column(horizontalAlignment = Alignment.End) {
            Text(doseTime.format(d.time), style = MaterialTheme.typography.labelLarge, color = if (late) JBad else Palette.textPrimary)
            if (d.medicine.dose.isNotBlank()) Text(d.medicine.dose, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        listOf(DoseState.SKIPPED to Icons.Filled.Close, DoseState.TAKEN to Icons.Filled.Check).forEach { (s, icon) ->
            val on = state == s
            val bg by animateColorAsState(if (on) (if (s == DoseState.TAKEN) JGood else JBad) else Palette.surfaceHigh, label = "dose")
            Box(
                Modifier.padding(start = 6.dp).size(34.dp).clip(CircleShape).background(bg)
                    .clickable(role = Role.Button, onClickLabel = if (s == DoseState.TAKEN) "Taken" else "Skipped") {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSet(if (on) null else s)
                    }.pressSquish(),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, Modifier.size(16.dp), tint = if (on) Color.White else Palette.textMuted) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MedicineSheet(existing: Medicine?, onSave: (Medicine) -> Unit, onDelete: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var dose by remember { mutableStateOf(existing?.dose.orEmpty()) }
    var times by remember { mutableStateOf(existing?.times ?: listOf(LocalTime.of(9, 0))) }
    var days by remember { mutableStateOf(existing?.days ?: DayOfWeek.entries.toSet()) }
    var color by remember { mutableStateOf(existing?.color ?: medColors.first()) }
    var picking by remember { mutableStateOf<Int?>(null) }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            Text(if (existing == null) "Add medicine" else "Edit medicine", Modifier.fillMaxWidth().padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Field("Name", name, "e.g. Vitamin D") { name = it }
            Spacer(Modifier.height(10.dp))
            Field("Dose", dose, "e.g. 1 tablet, 1000 IU") { dose = it }
            Spacer(Modifier.height(16.dp))
            Text("Times", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                times.forEachIndexed { i, t ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(if (picking == i) Palette.textPrimary else Palette.surface).hairline(RoundedCornerShape(50))
                            .clickable { picking = if (picking == i) null else i }.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(doseTime.format(t), style = MaterialTheme.typography.labelLarge, color = if (picking == i) Palette.background else Palette.textPrimary)
                        if (times.size > 1) Box(Modifier.padding(start = 4.dp).size(22.dp).clip(CircleShape).clickable { times = times.filterIndexed { j, _ -> j != i }; picking = null }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Close, "Remove time", Modifier.size(13.dp), tint = if (picking == i) Palette.background else Palette.textMuted)
                        }
                    }
                }
                Row(
                    Modifier.clip(RoundedCornerShape(50)).border(1.dp, Palette.hairline, RoundedCornerShape(50)).clickable { times = times + LocalTime.of(21, 0); picking = times.size - 1 }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(15.dp), tint = Palette.textSecondary)
                    Text(" Add time", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
            }
            picking?.let { i ->
                val t = times.getOrNull(i) ?: return@let
                androidx.compose.runtime.key(i) {
                    val st = rememberTimePickerState(t.hour, t.minute, false)
                    androidx.compose.runtime.LaunchedEffect(st.hour, st.minute) {
                        times = times.mapIndexed { j, old -> if (j == i) LocalTime.of(st.hour, st.minute) else old }
                    }
                    Spacer(Modifier.height(10.dp))
                    dev.watchtracker.ui.components.PlatformTimeInput(st) { TimeInput(st) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Days", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DayOfWeek.entries.forEach { d ->
                    val on = d in days
                    GlassIconButton({ days = if (on && days.size > 1) days - d else days + d },
                        Modifier.semantics { selected = on }, prominent = on, size = 40.dp) {
                        Text(d.getDisplayName(TextStyle.NARROW, Locale.US), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Colour", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                medColors.forEach { c ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c)).border(2.5.dp, if (c == color) Palette.textPrimary else Color.Transparent, CircleShape).clickable { color = c })
                }
            }
            Spacer(Modifier.height(20.dp))
            val ok = name.isNotBlank() && times.isNotEmpty()
            Button(
                { onSave((existing ?: Medicine(name = name.trim(), times = times)).copy(name = name.trim(), dose = dose.trim(), times = times.distinct().sorted(), days = days, color = color)) },
                Modifier.ownRow(), enabled = ok,
            ) { Text(if (existing == null) "Add and remind me" else "Save") }
            if (existing != null) {
                TextButton({ onDelete(existing.id) }, Modifier.fillMaxWidth().padding(top = 10.dp), destructive = true) { Text("Remove medicine") }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, hint: String, onChange: (String) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().cardSurface(shape).padding(horizontal = 14.dp, vertical = 13.dp)) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(value, onChange, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary, fontWeight = FontWeight.Medium), cursorBrush = SolidColor(Palette.textPrimary), modifier = Modifier.fillMaxWidth())
        }
    }
}
