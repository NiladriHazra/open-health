package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.cycle.Contraceptive
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.CyclePhase
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal enum class CycleSetupStep(val title: String, val description: String) {
    START("Cycle tracking", "Log flow and symptoms, review your history and compare your watch trends."),
    PRIVACY("Your data, your choice", "Manual entries stay on this phone. You control Health Connect imports and Atom access separately."),
    CONNECT("Import cycle data", "Choose what Open Health can read from Health Connect."),
    MODE("How do you track your cycle?", "You can change this in Cycle settings at any time."),
    LENGTH("How long is your cycle?", "Count from the start of one period to the next."),
    PERIOD("How long is your period?", "Choose your usual number of bleeding days."),
    PAST("Log past periods", "Tap a start date, then adjust individual days. Existing logs stay unchanged."),
    ATOM("Cycle insights with Atom", "Allow Atom to send estimated phases, period timing and related activity summaries to the AI service. Your notes and contraceptive records are excluded."),
    READY("Review your settings", "Check your selections before saving."),
    COMPLETE("You’re all set", "Your settings are saved. Log flow and symptoms from your cycle calendar."),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CycleSetupSheet(
    state: CycleUiState,
    onConnect: () -> Unit,
    onSave: suspend (CycleSetup, Set<LocalDate>, Boolean) -> Unit,
    onComplete: (CycleSetup) -> Unit,
    initialStep: CycleSetupStep? = null,
    pastFocus: LocalDate? = null,
    onDismiss: () -> Unit,
) {
    val outlook = state.outlook ?: return
    val setup = state.log.setup ?: CycleSetup()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var stage by rememberSaveable { mutableStateOf(initialStep ?: if (state.log.setup == null) CycleSetupStep.START else CycleSetupStep.PRIVACY) }
    var cycle by rememberSaveable { mutableStateOf(setup.cycleDays) }
    var period by rememberSaveable { mutableStateOf(setup.periodDays) }
    var usesMethod by rememberSaveable { mutableStateOf<Boolean?>(state.log.setup?.usesContraception) }
    var reviewingConsent by rememberSaveable { mutableStateOf(false) }
    var consent by rememberSaveable { mutableStateOf(state.cycleConsent) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<LocalDate>()) }
    // Health Connect may finish importing while the setup sheet is open.
    val additions = remember(selected, outlook.periods, outlook.today) {
        selected.filterTo(sortedSetOf()) { date ->
            date <= outlook.today && outlook.periods.none { it.contains(date, outlook.today) }
        }
    }
    val dismiss = { if (!saving) onDismiss() }
    OpenHealthBottomSheet(onDismissRequest = dismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !saving }),
        containerColor = Palette.background,
        // The wash belongs to the sheet, so it starts at its top edge and not below the grabber.
        backgroundBrush = Brush.verticalGradient(listOf(lerp(Palette.background, PhaseInk.period, .12f), Palette.background))) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f)
            .navigationBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (stage == CycleSetupStep.COMPLETE || saving) Spacer(Modifier.size(44.dp))
                else RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", {
                    when {
                        reviewingConsent -> { reviewingConsent = false; stage = CycleSetupStep.PRIVACY }
                        stage == CycleSetupStep.START || (state.log.setup != null && stage == CycleSetupStep.PRIVACY) -> onDismiss()
                        else -> stage = CycleSetupStep.entries[stage.ordinal - 1]
                    }
                })
                LinearProgressIndicator(progress = { (stage.ordinal + 1f) / CycleSetupStep.entries.size },
                    modifier = Modifier.weight(1f).padding(horizontal = 24.dp), color = PhaseInk.period)
                RoundButton(Icons.Filled.Close, "Close", dismiss)
            }
            AnimatedContent(stage, modifier = Modifier.weight(1f), label = "cycle setup") { step ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(step.title, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
                    Text(step.description, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
                    when (step) {
                        CycleSetupStep.START, CycleSetupStep.READY -> {
                            if (step == CycleSetupStep.START) {
                                CycleRing(List(28) { CyclePhase.entries[it / 7] }, 28, size = 186.dp, stroke = 13.dp) {
                                    Drop(PhaseInk.period, Modifier.size(44.dp))
                                }
                            } else {
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.surface)
                                    .padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    ReviewRow("Tracking", if (usesMethod == true) "Contraception" else "Natural cycle")
                                    ReviewRow("Cycle length", durationLabel(cycle))
                                    ReviewRow("Period length", durationLabel(period))
                                    ReviewRow("New period days", additions.size.toString())
                                    ReviewRow("Atom access", if (consent && state.atomEnabled) "On" else "Off")
                                    val dateFormat = DateTimeFormatter.ofPattern("MMM d, yyyy")
                                    periodRanges(additions).forEach { (start, end) ->
                                        val label = if (start == end) start.format(dateFormat)
                                            else "${start.format(dateFormat)} – ${end.format(dateFormat)}"
                                        Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                                    }
                                }
                            }
                            Text(CYCLE_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, textAlign = TextAlign.Center)
                        }
                        CycleSetupStep.PRIVACY -> {
                            CycleRing(List(28) { CyclePhase.entries[it / 7] }, null, size = 154.dp, stroke = 10.dp) {
                                Drop(PhaseInk.period, Modifier.size(34.dp))
                            }
                            TextButton(onClick = { reviewingConsent = true; stage = CycleSetupStep.ATOM }) {
                                Text("Review Atom access", color = Palette.textPrimary)
                            }
                        }
                        CycleSetupStep.CONNECT -> {
                            Box(Modifier.size(84.dp).background(PhaseInk.period.copy(alpha = .10f),
                                androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                                Drop(PhaseInk.period, Modifier.size(42.dp))
                            }
                            Text(when {
                                !state.healthConnect -> "Health Connect is unavailable on this device."
                                state.missing.isEmpty() -> "Health Connect permissions granted"
                                else -> "Review access to period and flow logs, ovulation, temperature, cervical mucus and sexual activity."
                            }, color = Palette.textPrimary, textAlign = TextAlign.Center)
                            if (state.healthConnect && state.missing.isNotEmpty()) {
                                GlassButton(onClick = onConnect, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
                                    Text("Review permissions", color = Palette.textPrimary)
                                }
                            }
                        }
                        CycleSetupStep.COMPLETE -> {
                            Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier
                                .padding(top = 28.dp).size(96.dp).background(
                                    Brush.radialGradient(listOf(PhaseInk.period, PhaseInk.period.copy(alpha = .76f))),
                                    androidx.compose.foundation.shape.CircleShape).padding(22.dp))
                        }
                        CycleSetupStep.MODE -> {
                            CycleModeChoice("Natural cycle", "Track periods, symptoms and cycle phases.", usesMethod == false) { usesMethod = false }
                            CycleModeChoice("Contraception", "Add your method and dates after setup.", usesMethod == true) { usesMethod = true }
                        }
                        CycleSetupStep.LENGTH -> NumberChoice(cycle, CycleMath.PLAUSIBLE_CYCLE, CycleMath.DEFAULT_CYCLE,
                            "My cycles are unpredictable") { cycle = it }
                        CycleSetupStep.PERIOD -> NumberChoice(period, 1..12, CycleMath.DEFAULT_PERIOD,
                            "My periods are inconsistent", solid = true) { period = it }
                        CycleSetupStep.PAST -> RecentPeriodPicker(outlook, period, additions, pastFocus ?: outlook.today) { selected = ArrayList(it) }
                        CycleSetupStep.ATOM -> {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Reproductive health", Modifier.weight(1f), color = Palette.textPrimary)
                                Switch(checked = consent && state.atomEnabled, enabled = state.atomEnabled, onCheckedChange = { consent = it })
                            }
                            if (!state.atomEnabled) Text("Enable Atom first in Settings. Cycle tracking works without Atom.", color = Palette.textSecondary)
                        }
                    }
                }
            }
            if (saveFailed && stage == CycleSetupStep.READY) Text("Couldn’t save settings. Try again.",
                Modifier.padding(bottom = 10.dp), color = Palette.textPrimary)
            BlackButton(when {
                saving -> "Saving…"
                stage == CycleSetupStep.COMPLETE -> "View cycle"
                stage == CycleSetupStep.CONNECT && state.missing.isNotEmpty() -> "Continue manually"
                reviewingConsent -> "Back to setup"
                stage == CycleSetupStep.READY -> "Save and continue"
                stage == CycleSetupStep.PAST && additions.isEmpty() -> "Skip for now"
                stage == CycleSetupStep.PAST -> "Continue"
                else -> "Next"
            }, {
                when {
                    reviewingConsent -> { reviewingConsent = false; stage = CycleSetupStep.PRIVACY }
                    stage == CycleSetupStep.COMPLETE -> onComplete(CycleSetup(cycle, period, usesMethod == true))
                    stage == CycleSetupStep.READY -> {
                        saving = true
                        saveFailed = false
                        scope.launch {
                            try {
                                onSave(CycleSetup(cycle, period, usesMethod == true), additions, consent && state.atomEnabled)
                                stage = CycleSetupStep.COMPLETE
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                saveFailed = true
                            } finally {
                                saving = false
                            }
                        }
                    }
                    else -> stage = CycleSetupStep.entries[stage.ordinal + 1]
                }
            }, enabled = !saving && (stage != CycleSetupStep.MODE || usesMethod != null))
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (selected) Palette.textPrimary else Palette.surface)
        .clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val ink = if (selected) Palette.background else Palette.textPrimary
        Text(label, Modifier.weight(1f), color = ink)
        if (selected) Icon(Icons.Filled.Check, "Selected", tint = ink)
    }
}

private fun durationLabel(days: Int?): String = when (days) {
    null -> "Varies"
    1 -> "1 day"
    else -> "$days days"
}

@Composable
private fun ReviewRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
    }
}

private val methods = listOf("Pill", "Patch", "Hormonal IUD", "Implant", "Vaginal ring", "Injection", "Other (hormonal)",
    "Other (non-hormonal)", "Pill (combined)", "Pill (progestin only)", "Copper IUD", "Condoms")

internal const val NEW_METHOD = -1
internal const val METHOD_HISTORY = -2

internal fun Contraceptive.durationDays(today: LocalDate): Long? {
    val first = start ?: return null
    if (!valid(today)) return null
    return java.time.temporal.ChronoUnit.DAYS.between(first, end ?: today) + 1
}

internal fun Contraceptive.dateRange(): String {
    val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
    val first = start?.format(format)
    val last = end?.format(format)
    return when {
        first == null && last == null -> "Start date unknown"
        first == null -> "Ended $last"
        last == null -> "Started $first"
        else -> "$first – $last"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContraceptionSheet(
    records: List<Contraceptive>,
    onSave: suspend (List<Contraceptive>) -> Unit,
    initialEditor: Int = NEW_METHOD,
    initialMethod: String = "",
    onDismiss: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(initialEditor) }
    val today = LocalDate.now()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    fun save(updated: List<Contraceptive>) {
        if (saving) return
        failed = false
        saving = true
        scope.launch {
            try {
                onSave(updated)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
    OpenHealthBottomSheet(onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving }),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val index = editing
            val previous = records.getOrNull(index)
            val history = index == METHOD_HISTORY
            val back = !history && initialEditor == METHOD_HISTORY
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(enabled = !saving, onClick = {
                    if (back) { editing = METHOD_HISTORY; failed = false } else onDismiss()
                }) {
                    Icon(if (back) Icons.AutoMirrored.Filled.ArrowBack else Icons.Filled.Close,
                        if (back) "Back" else "Close", tint = Palette.textPrimary)
                }
                Text(when {
                    history -> "Contraception"
                    previous == null -> "Add contraceptive"
                    else -> "Edit contraceptive"
                }, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Spacer(Modifier.width(48.dp))
            }
            if (history) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    records.withIndex().sortedByDescending { it.value.start }.forEach { (i, item) ->
                        Choice("${item.method}\n${item.dateRange()}", false) { editing = i }
                    }
                }
                BlackButton("Add contraceptive", { editing = NEW_METHOD })
            } else if (index >= 0 && previous == null) {
                Text("This entry is no longer available.", color = Palette.textSecondary)
            } else {
                var method by rememberSaveable(index) { mutableStateOf(previous?.method ?: initialMethod) }
                var start by rememberSaveable(index) { mutableStateOf(if (previous == null) today else previous.start) }
                var end by rememberSaveable(index) { mutableStateOf(previous?.end) }
                val item = Contraceptive(method, start, end)
                val options = if (previous == null || previous.method in methods) methods else listOf(previous.method) + methods
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { name ->
                        val active = method == name
                        val shape = RoundedCornerShape(15.dp)
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape)
                            .then(if (active) Modifier.background(Palette.surface).border(1.dp, Palette.textPrimary, shape) else Modifier)
                            .selectable(selected = active, enabled = !saving, role = Role.RadioButton) { method = name }
                            .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            if (active) Icon(Icons.Filled.Check, null, tint = Palette.textPrimary)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(18.dp))
                    .background(Palette.surface).verticalScroll(rememberScrollState())) {
                    DateChoice("Started on", start, "Unknown", !saving) { start = it }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.hairline)
                    DateChoice("Ended on", end, "Not yet", !saving) { end = it }
                    if (end != null) TextButton(enabled = !saving, onClick = { end = null }) {
                        Text("Still using this method", color = Palette.textPrimary)
                    }
                }
                if (failed) Text("Couldn’t save. Please try again.", color = Palette.textPrimary)
                if (method.isNotEmpty() && !item.valid(today)) Text("End date must be on or after the start date.", color = Palette.textPrimary)
                BlackButton(if (saving) "Saving…" else if (previous == null) "Add" else "Save", {
                    save(if (index == NEW_METHOD) records + item else records.toMutableList().apply { set(index, item) })
                }, enabled = !saving && item.valid(today))
                if (previous != null) {
                    TextButton(modifier = Modifier.align(Alignment.CenterHorizontally), enabled = !saving, onClick = { remove = true }) {
                        Text("Remove entry", color = Palette.textSecondary)
                    }
                    if (remove) AlertDialog(
                        onDismissRequest = { remove = false },
                        title = { Text("Remove ${previous.method}?") },
                        text = { Text("This deletes the entry from your history.") },
                        dismissButton = { TextButton(onClick = { remove = false }) { Text("Cancel") } },
                        confirmButton = { TextButton(onClick = {
                            remove = false
                            save(records.filterIndexed { i, _ -> i != index })
                        }, destructive = true) { Text("Remove") } })
                }
            }
        }
    }
}

@Composable
private fun DateChoice(label: String, value: LocalDate?, empty: String, enabled: Boolean, onDate: (LocalDate) -> Unit) {
    val pickDate = dev.watchtracker.ui.components.datePickerAction(value ?: LocalDate.now(), change = onDate)
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(enabled = enabled, role = Role.Button,
        onClick = pickDate).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        Text(value?.format(DateTimeFormatter.ofPattern("MMM d, yyyy")) ?: empty, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
    }
}
