package dev.watchtracker.ui.components

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.liquid.TimeInput
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.LocalTime

/**
 * Pick your usual bedtime and wake time. Saved times drive tonight's bedtime card and Atom's
 * plan, so the app stops suggesting a bedtime you never keep.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepScheduleSheet(settings: UserSettings, onSave: (UserSettings) -> Unit, onDismiss: () -> Unit) {
    val use24h = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val bed = rememberTimePickerState(settings.bedtime?.hour ?: 23, settings.bedtime?.minute ?: 30, is24Hour = use24h)
    val wake = rememberTimePickerState(settings.wakeTime?.hour ?: 7, settings.wakeTime?.minute ?: 30, is24Hour = use24h)
    val colors = TimePickerDefaults.colors(
        timeSelectorSelectedContainerColor = Palette.surfaceHigh,
        timeSelectorUnselectedContainerColor = Palette.surface,
        timeSelectorSelectedContentColor = Palette.textPrimary,
        timeSelectorUnselectedContentColor = Palette.textSecondary,
        periodSelectorSelectedContainerColor = Palette.surfaceHigh,
        periodSelectorUnselectedContainerColor = Palette.surface,
        periodSelectorSelectedContentColor = Palette.textPrimary,
        periodSelectorUnselectedContentColor = Palette.textSecondary,
        periodSelectorBorderColor = Palette.textMuted.copy(alpha = 0.3f),
    )
    val bedTime = LocalTime.of(bed.hour, bed.minute)
    val wakeTime = LocalTime.of(wake.hour, wake.minute)
    val inBed = Duration.between(bedTime, wakeTime).let { if (it.isNegative) it.plusDays(1) else it }

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Sleep schedule", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text("When you usually sleep and wake.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            Spacer(Modifier.height(18.dp))
            Text("Bedtime", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            PlatformTimeInput(bed) { TimeInput(bed) }
            Text("Wake up", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            PlatformTimeInput(wake) { TimeInput(wake) }
            Text(
                if (inBed.isZero) "Choose different times for bedtime and wake-up." else "${inBed.toHours()}h ${inBed.toMinutes() % 60}m in bed",
                style = MaterialTheme.typography.bodyMedium,
                color = if (inBed.isZero) Palette.critical else Palette.textPrimary,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (settings.bedtime != null) {
                    PillButton("Clear", {
                        onSave(settings.copy(bedtime = null, wakeTime = null))
                        onDismiss()
                    }, primary = false)
                }
                Spacer(Modifier.weight(1f))
                if (!inBed.isZero) PillButton("Save", {
                    onSave(settings.copy(bedtime = bedTime, wakeTime = wakeTime))
                    onDismiss()
                })
            }
        }
    }
}
