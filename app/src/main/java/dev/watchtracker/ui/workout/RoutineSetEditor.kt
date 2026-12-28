package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import java.text.DecimalFormatSymbols
import java.util.Locale

internal enum class TargetKind(val title: String) { WEIGHT("Weight"), REPS("Reps"), DURATION("Duration"), REST("Rest after set") }
internal data class SetEntry(
    val kind: TargetKind, val position: Int = 0, val pounds: Boolean = false,
    val next: Boolean = false, val initial: String? = null, val startKind: TargetKind = kind,
)

internal fun RoutineExercise.changeTarget(entry: SetEntry, value: Double): RoutineExercise {
    require(entry.position in 0 until sets)
    if (entry.kind == TargetKind.WEIGHT) require(value in 0.0..9999.0)
    else require(value in 1.0..86400.0 && value % 1.0 == 0.0)
    return withTargets(List(sets) { i ->
        val row = target(i)
        when {
            i < entry.position || (i > entry.position && !entry.next) -> row
            entry.kind == TargetKind.WEIGHT -> row.copy(weightKg = value)
            entry.kind == TargetKind.REST -> row.copy(restSec = value.toInt().takeUnless { it == restSec })
            else -> row.copy(reps = value.toInt())
        }
    })
}

/** A logged exercise has a single unit. Never reinterpret untouched seconds as reps. */
internal fun RoutineExercise.changeMeasure(kind: TargetKind, value: Double): RoutineExercise {
    require(kind == TargetKind.DURATION || kind == TargetKind.REPS)
    val id = ExerciseLibrary.withDuration(exerciseId, kind == TargetKind.DURATION)
    require(id != exerciseId)
    return copy(exerciseId = id).changeTarget(SetEntry(kind, next = true), value)
}

private const val KG_PER_LB = .45359237
internal fun displayedWeight(value: Double, pounds: Boolean) = kg(if (pounds) value / KG_PER_LB else value)
internal fun parsedLoad(text: String, pounds: Boolean): Double? {
    val value = text.replace(',', '.').toDoubleOrNull() ?: return null
    return (if (pounds) value * KG_PER_LB else value).takeIf { it in 0.0..9999.0 }
}

internal fun setDuration(seconds: Int) = "%d:%02d".format(Locale.US, seconds / 60, seconds % 60)
internal fun restDuration(seconds: Int) = setDuration(seconds).padStart(5, '0')
internal fun durationDigits(digits: String): Int? {
    if (digits.isEmpty() || digits.length > 6 || digits.any { !it.isDigit() }) return null
    val raw = digits.toIntOrNull() ?: return null
    return (raw / 100 * 60 + raw % 100).takeIf { raw % 100 < 60 && it in 1..86400 }
}

@Composable
internal fun TargetButton(value: String, label: String, action: String, modifier: Modifier, rest: Boolean = false, open: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Box(modifier.heightIn(min = 48.dp).clip(shape).background(Palette.surfaceHigh)
        .clickable(role = Role.Button, onClickLabel = action, onClick = open).padding(horizontal = 3.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            Text(value, color = Palette.textPrimary, modifier = Modifier.alignByBaseline(), textAlign = TextAlign.Center,
                style = headingStyle(if (rest) 16.sp else 18.sp).copy(fontFeatureSettings = "tnum"))
            if (label.isNotEmpty()) Text(label, color = Palette.textSecondary, style = headingStyle(16.sp),
                modifier = Modifier.alignByBaseline())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineSetEditor(
    exercise: RoutineExercise, entry: SetEntry, close: () -> Unit, save: (RoutineExercise, Boolean) -> Unit,
) {
    val target = exercise.target(entry.position)
    val weight = entry.kind == TargetKind.WEIGHT
    var kind by rememberSaveable { mutableStateOf(entry.startKind) }
    val switching = kind != entry.kind
    val timed = kind == TargetKind.DURATION || kind == TargetKind.REST
    var pounds by rememberSaveable { mutableStateOf(entry.pounds) }
    var applyNext by rememberSaveable { mutableStateOf(entry.next) }
    var replace by rememberSaveable { mutableStateOf(true) }
    var raw by rememberSaveable {
        mutableStateOf(entry.initial ?: when (entry.kind) {
            TargetKind.WEIGHT -> displayedWeight(target.weightKg, pounds)
            TargetKind.REPS -> target.reps.toString()
            TargetKind.REST -> exercise.restAfter(entry.position).let { (it / 60 * 100 + it % 60).toString() }
            TargetKind.DURATION -> (target.reps / 60 * 100 + target.reps % 60).toString()
        })
    }
    // Keep the unrounded canonical value when switching display units repeatedly.
    var exact by rememberSaveable {
        mutableStateOf(if (entry.initial == null) target.weightKg else parsedLoad(raw, pounds))
    }
    var original by rememberSaveable { mutableStateOf(if (switching) "" else raw) }
    var alternate by rememberSaveable { mutableStateOf(if (switching) raw else "") }
    val value = when (kind) {
        TargetKind.WEIGHT -> exact
        TargetKind.DURATION, TargetKind.REST -> durationDigits(raw)?.toDouble()
        TargetKind.REPS -> raw.toIntOrNull()?.takeIf { it in 1..86400 }?.toDouble()
    }
    val decimal = DecimalFormatSymbols.getInstance().decimalSeparator
    val shown = if (timed) {
        val digits = raw.padStart(if (kind == TargetKind.REST) 4 else 3, '0')
        digits.dropLast(2) + ":" + digits.takeLast(2)
    } else raw.replace('.', decimal)
    fun enter(char: Char) {
        val before = if (replace) "" else raw
        val candidate = when (char) {
            '⌫' -> raw.dropLast(1)
            '.' -> if ('.' in before) return else before.ifBlank { "0" } + "."
            else -> (if (before == "0") "" else before) + char
        }
        if (weight && (candidate.substringBefore('.').length > 5 || candidate.substringAfter('.', "").length > 2)) return
        if (!weight && candidate.length > (if (timed) 6 else 5)) return
        raw = candidate
        if (weight) exact = parsedLoad(raw, pounds)
        replace = false
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp).padding(bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(close) { Text("Cancel") }
                Text(kind.title, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassTextButton({
                    if (value != null) save(
                        if (switching) exercise.changeMeasure(kind, value)
                        else exercise.changeTarget(entry.copy(next = applyNext), value), pounds)
                }, enabled = value != null, prominent = true) { Text("Save") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(14.dp))
                    .border(1.dp, if (value == null) Palette.critical else Palette.textPrimary, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(shown.ifBlank { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                    Text(if (timed) "min : sec" else if (!weight) "reps" else if (pounds) "lb" else "kg",
                        color = Palette.textSecondary)
                }
                if (weight) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(true, false).forEach { lb ->
                        val chosen = pounds == lb
                        Box(Modifier.size(48.dp).clip(CircleShape).background(if (chosen) Palette.textPrimary else Palette.surface)
                            .selectable(chosen, role = Role.RadioButton) {
                                if (!chosen) {
                                    pounds = lb
                                    raw = exact?.let { displayedWeight(it, pounds) }.orEmpty()
                                    replace = true
                                }
                            }, contentAlignment = Alignment.Center) {
                            Text(if (lb) "lb" else "kg", color = if (chosen) Palette.background else Palette.textPrimary)
                        }
                    }
                }
                if (!weight && kind != TargetKind.REST && ExerciseLibrary.find(exercise.exerciseId) != null) {
                    Segmented(listOf("Reps", "Duration"), if (timed) 1 else 0, { index ->
                        val nextKind = if (index == 1) TargetKind.DURATION else TargetKind.REPS
                        if (nextKind != kind) {
                            if (switching) alternate = raw else original = raw
                            raw = if (switching) original else alternate
                            kind = nextKind
                            replace = true
                        }
                    }, Modifier.fillMaxWidth())
                    if (switching && exercise.sets > 1) Text(
                        "Changing units sets the same target for all ${exercise.sets} sets.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (value == null && raw.isNotEmpty()) Text(when (kind) {
                    TargetKind.WEIGHT -> "Enter a weight up to 9,999 kg."
                    TargetKind.REPS -> "Enter at least one rep, up to 86,400."
                    TargetKind.DURATION, TargetKind.REST -> "Enter minutes and seconds, up to 24 hours."
                }, color = Palette.critical, style = MaterialTheme.typography.bodySmall)
                listOf("123", "456", "789", if (weight) ".0⌫" else " 0⌫").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { key ->
                            Box(Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                                .then(if (key == ' ') Modifier else Modifier.background(Palette.surface)
                                    .clickable(role = Role.Button) { enter(key) }), contentAlignment = Alignment.Center) {
                                if (key == '⌫') Icon(Icons.Outlined.Backspace, "Delete digit", tint = Palette.textPrimary)
                                else Text(if (key == '.') decimal.toString() else key.toString(), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                            }
                        }
                    }
                }
                if (!switching && entry.position < exercise.sets - 1) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .toggleable(applyNext, role = Role.Checkbox) { applyNext = it },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text("Apply to next sets", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(10.dp))
                    Checkbox(applyNext, onCheckedChange = null)
                }
            }
        }
    }
}
