package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.liquid.TimeInput
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.components.Chevron
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun macroEntry(macro: Macro, amount: Double, day: LocalDate, time: LocalTime, zone: ZoneId): FoodEntry {
    require(amount in 0.1..10000.0)
    return FoodEntry(time = day.atTime(time).atZone(zone).toInstant(), meal = Meal.now(time),
        name = "Manual ${macro.label.lowercase()}", portion = "${dev.watchtracker.data.food.amountText(amount)} g", kcal = macro.calories * amount,
        protein = if (macro == Macro.PROTEIN) amount else 0.0,
        carbs = if (macro == Macro.CARBS) amount else 0.0,
        fat = if (macro == Macro.FAT) amount else 0.0)
}

internal fun calorieEntry(amount: Double, day: LocalDate, time: LocalTime, zone: ZoneId): FoodEntry {
    require(amount in 0.1..10000.0)
    return FoodEntry(time = day.atTime(time).atZone(zone).toInstant(), meal = Meal.now(time),
        name = "Manual calories", portion = "1 entry", kcal = amount)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MacroEntrySheet(macro: Macro?, date: LocalDate, close: () -> Unit, add: suspend (FoodEntry) -> Unit) {
    val unit = if (macro == null) "kcal" else "g"
    val stepLabel = if (macro == null) "calories" else "grams"
    val zone = ZoneId.systemDefault()
    var input by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf(if (date == LocalDate.now(zone)) LocalTime.now(zone).withSecond(0).withNano(0) else LocalTime.NOON) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val value = customAmount(input)?.takeIf { it in 0.1..10000.0 }
    val future = date.atTime(time).atZone(zone).toInstant() > java.time.Instant.now()
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    OpenHealthBottomSheet(onDismissRequest = { if (!saving) close() }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving })) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val focus = LocalFocusManager.current
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Add ${macro?.label?.lowercase() ?: "calories"}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                GlassTextButton(close, enabled = !saving) { Text("Cancel") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassIconButton({ focus.clearFocus(); input = dev.watchtracker.data.food.amountText(((value ?: 0.0) - 5).coerceAtLeast(0.0)) },
                    enabled = value != null && !saving) { Icon(Icons.Filled.Remove, "Subtract 5 $stepLabel") }
                TextField(input, { input = it; failed = false }, Modifier.weight(1f), singleLine = true, enabled = !saving,
                    textStyle = HeadingNumber.copy(fontSize = 27.sp, textAlign = TextAlign.Center, color = Palette.textPrimary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    suffix = { Text(unit, color = Palette.textSecondary) },
                    placeholder = { Text("0", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = HeadingNumber.copy(fontSize = 27.sp)) },
                    isError = input.isNotEmpty() && value == null, container = Palette.background)
                GlassIconButton({ focus.clearFocus(); input = dev.watchtracker.data.food.amountText((value ?: 0.0) + 5) },
                    enabled = !saving && (value ?: 0.0) <= 9995) { Icon(Icons.Filled.Add, "Add 5 $stepLabel") }
            }
            Row(Modifier.fillMaxWidth().softCard().clickable(enabled = !saving) {
                focus.clearFocus()
                picking = true
            }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (date == LocalDate.now(zone)) "Time" else "Time · ${date.format(DateTimeFormatter.ofPattern("MMM d"))}",
                    Modifier.weight(1f), color = Palette.textPrimary)
                Text(time.format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a")), color = Palette.textPrimary)
                Spacer(Modifier.width(6.dp))
                Chevron()
            }
            if (picking) {
                val state = rememberTimePickerState(time.hour, time.minute, use24)
                OpenHealthBottomSheet(onDismissRequest = { picking = false }, containerColor = Palette.background,
                    sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        dev.watchtracker.ui.components.PlatformTimeInput(state) { TimeInput(state) }
                        PrimaryButton("Done") {
                            time = LocalTime.of(state.hour, state.minute)
                            picking = false
                        }
                    }
                }
            }
            if (future || failed) Text(if (future) "Choose a time that has passed." else "Couldn’t save. Please try again.", color = Palette.critical)
            PrimaryButton(if (saving) "Saving…" else "Add to log",
                enabled = value != null && !future && !saving) {
                if (value != null && !saving) {
                    focus.clearFocus()
                    saving = true
                    val entry = if (macro == null) calorieEntry(value, date, time, zone) else macroEntry(macro, value, date, time, zone)
                    scope.launch {
                        try { add(entry); close() }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { failed = true }
                        finally { saving = false }
                    }
                }
            }
        }
    }
}
