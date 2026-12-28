@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.watchtracker.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidCalendar
import dev.liquiddroid.compose.LiquidDatePicker
import dev.liquiddroid.compose.LiquidTimePicker
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TimeInput
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioDatePickerStyle
import java.time.LocalDate
import java.time.LocalTime

@Composable
internal fun PlatformTimeInput(
    state: TimePickerState, forceDark: Boolean = false, keyboard: @Composable () -> Unit,
) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val colors = if (forceDark) remember { defaultGlassColors(true) } else LocalGlassColors.current
    CompositionLocalProvider(LocalGlassColors provides colors) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (typing) keyboard() else {
                LiquidTimePicker(
                    LocalTime.of(state.hour, state.minute),
                    { next -> state.hour = next.hour; state.minute = next.minute },
                    Modifier.fillMaxWidth().height(160.dp),
                    style = GlasmioDatePickerStyle.Wheels, is24Hour = state.is24hour,
                )
            }
            IconButton({ typing = !typing }, Modifier.align(Alignment.End)) {
                Icon(if (typing) Icons.Outlined.Schedule else Icons.Outlined.Keyboard,
                    if (typing) "Use time wheels" else "Use time input", tint = colors.content)
            }
        }
    }
}

@Composable
internal fun PlatformCalendarInput(
    date: LocalDate, minimum: LocalDate, maximum: LocalDate, change: (LocalDate) -> Unit,
) {
    // Month cells have a fixed width. Wheels keep large text whole.
    if (LocalDensity.current.fontScale > 1.3f) DateWheels(date, minimum, maximum, change)
    else LiquidCalendar(date, change, Modifier.fillMaxWidth(), minimumDate = minimum, maximumDate = maximum)
}

@Composable
private fun DateWheels(date: LocalDate, minimum: LocalDate, maximum: LocalDate, change: (LocalDate) -> Unit) = LiquidDatePicker(
    date, change, Modifier.fillMaxWidth(), style = GlasmioDatePickerStyle.Wheels, minimumDate = minimum, maximumDate = maximum,
)

@Composable
internal fun timePickerAction(
    initial: LocalTime, use24: Boolean = DateFormat.is24HourFormat(LocalContext.current), change: (LocalTime) -> Unit,
): () -> Unit {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) {
        val state = rememberTimePickerState(initial.hour, initial.minute, use24)
        PickerDialog("Choose time", { open = false }, {
            change(LocalTime.of(state.hour, state.minute))
            open = false
        }) {
            PlatformTimeInput(state) { TimeInput(state) }
        }
    }
    return { open = true }
}

@Composable
internal fun datePickerAction(
    initial: LocalDate, minimum: LocalDate = LocalDate.of(1900, 1, 1), maximum: LocalDate = LocalDate.now(),
    clear: (() -> Unit)? = null, change: (LocalDate) -> Unit,
): () -> Unit {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open && minimum <= maximum) {
        var draft by rememberSaveable { mutableStateOf(initial.coerceIn(minimum, maximum)) }
        PickerDialog("Choose date", { open = false }, {
            change(draft.coerceIn(minimum, maximum))
            open = false
        }, clear = clear) {
            DateWheels(draft, minimum, maximum) { draft = it }
        }
    }
    return { open = minimum <= maximum }
}

@Composable
private fun PickerDialog(
    title: String, close: () -> Unit, apply: () -> Unit, clear: (() -> Unit)? = null, content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f))
                if (clear != null) IconButton({ clear(); close() }) {
                    Icon(Icons.Outlined.DeleteOutline, "Clear", tint = Palette.critical, modifier = Modifier.size(20.dp))
                }
            }
        },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { content() } },
        confirmButton = { TextButton(apply) { Text("Done") } },
        dismissButton = { TextButton(close) { Text("Cancel") } })
}
