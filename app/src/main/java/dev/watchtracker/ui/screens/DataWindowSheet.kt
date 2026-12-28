package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.HistoryWindow
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.components.WheelColumn
import dev.watchtracker.ui.components.WheelPicker
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette

internal data class SettingsStart(
    val appearance: Boolean = false, val widgets: Boolean = false,
    val customize: Boolean = false, val window: HistoryWindow? = null,
    val picker: HistoryWindow? = null, val saved: Boolean = false, val resources: Boolean = false,
    val reload: Boolean = false, val confirmReload: Boolean = false,
    val account: Boolean = false, val confirmDelete: Boolean = false, val confirmSignOut: Boolean = false,
    val shortcuts: Boolean = false,
)

internal val LocalSettingsStart = staticCompositionLocalOf { SettingsStart() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DataWindowSheet(initial: HistoryWindow, picker: HistoryWindow?, close: () -> Unit, save: (HistoryWindow) -> Unit) {
    var extended by rememberSaveable { mutableStateOf(initial != HistoryWindow.RECENT) }
    var period by rememberSaveable { mutableStateOf(initial.takeUnless { it == HistoryWindow.RECENT } ?: HistoryWindow.YEAR) }
    var choosing by rememberSaveable { mutableStateOf(picker != null) }
    var pending by rememberSaveable { mutableStateOf(picker ?: period) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(64.dp)) {
                    GlassIconButton(close) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
                    }
                }
                Text("Data loading window", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center, color = Palette.textPrimary)
                GlassTextButton({ save(if (extended) period else HistoryWindow.RECENT) }, Modifier.widthIn(min = 64.dp), prominent = true) {
                    Text("Save")
                }
            }
            HorizontalDivider(color = Palette.divider)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
                    Row(Modifier.fillMaxWidth().toggleable(extended, role = Role.Switch) { extended = it }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Load extended data", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text("Start with more than 30 days", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        SquishSwitch(extended, { extended = it })
                    }
                    if (extended) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { pending = period; choosing = true }
                            .heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Time period", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text(period.label, color = Palette.textSecondary)
                            Icon(Icons.Outlined.UnfoldMore, null, tint = Palette.textSecondary)
                        }
                    }
                }
                Text(if (extended) "Longer periods can take more time to sync. Older readings depend on the history shared in Health Connect."
                    else "Open Health loads the last 30 days. You can still open older dates in the calendar.",
                    Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
    }
    if (choosing) {
        val choices = remember { HistoryWindow.entries.filterNot { it == HistoryWindow.RECENT } }
        val row = maxOf(48.dp, with(LocalDensity.current) { 32.sp.toDp() + 12.dp })
        OpenHealthBottomSheet(onDismissRequest = { choosing = false }, containerColor = Palette.surface,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                WheelPicker(listOf(
                    WheelColumn(choices.map { it.label }, choices.indexOf(pending), "Time period") { pending = choices[it] },
                ), row)
                Button({ period = pending; choosing = false }, Modifier.ownRow().heightIn(min = 42.dp)) {
                    Text("Done")
                }
            }
        }
    }
}
