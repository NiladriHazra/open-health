package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.ManualPressureStore
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class RecordPrompt { PRESSURE, SAVED }

internal fun chooseRecordPrompt(
    pressureLogged: Boolean, pressureHidden: Boolean, addedToday: Long?, lastViewed: Long,
): RecordPrompt? = when {
    addedToday != null && addedToday > lastViewed -> RecordPrompt.SAVED
    addedToday != null || pressureLogged || pressureHidden -> null
    else -> RecordPrompt.PRESSURE
}

/** A single dismissible action under today's scores. Never display record titles or readings on Home. */
@Composable
internal fun HomeRecords(state: UiState, today: LocalDate, zone: ZoneId) {
    val context = LocalContext.current
    val preview = LocalTodayPreview.current != null || LocalLabPreview.current != null || LocalPressureLog.current != null
    if (preview && (LocalLabPreview.current == null || LocalPressureLog.current == null)) return
    val settings = remember(context, preview) {
        if (preview) null else context.getSharedPreferences("home_record_prompts", Context.MODE_PRIVATE)
    }
    val store = LocalLabPreview.current ?: remember(context) { HealthRecordStore.get(context) }
    val pressure = LocalPressureLog.current ?: remember(context) { ManualPressureStore.get(context) }
    val readings by pressure.readings.collectAsState()
    val reports by store.reports.collectAsState()
    val addedToday = remember(reports, today, zone) {
        reports.maxOfOrNull { it.added }?.takeIf { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today }
    }
    var lastViewed by rememberSaveable { mutableLongStateOf(settings?.getLong("viewed", 0L) ?: 0L) }
    var hidden by rememberSaveable { mutableStateOf(settings?.getBoolean("hide_pressure", false) ?: false) }
    var open by rememberSaveable { mutableStateOf(false) }
    val unviewed = remember(reports, lastViewed, today, zone) {
        reports.count { it.added > lastViewed && Instant.ofEpochMilli(it.added).atZone(zone).toLocalDate() == today }
    }
    val imported = state.raw?.bloodPressure.orEmpty()
    val prompt = chooseRecordPrompt(readings.isNotEmpty() || imported.isNotEmpty(), hidden, addedToday, lastViewed)
    if (open) HealthRecordsSheet { open = false }
    fun dismiss() {
        if (prompt == RecordPrompt.SAVED) {
            lastViewed = addedToday ?: return
            settings?.edit()?.putLong("viewed", lastViewed)?.apply()
        } else {
            hidden = true
            settings?.edit()?.putBoolean("hide_pressure", true)?.apply()
        }
    }
    // Stay composed while a newly saved reading replaces the prompt with its confirmation sheet.
    PressureLogCard(imported, zone, today, prompt = { add ->
        if (prompt != null) {
            val saved = prompt == RecordPrompt.SAVED
            val accent = if (saved) Color(0xFF43B496) else Color(0xFFE4749B)
            val action = if (saved) "View records" else "Add blood pressure"
            val shape = RoundedCornerShape(22.dp)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).cardSurface()
                .clickable(role = Role.Button, onClickLabel = action) {
                    if (saved) { dismiss(); open = true } else add()
                }.padding(start = 14.dp, top = 5.dp, bottom = 5.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                dev.watchtracker.ui.workout.GlyphTile(if (saved) Icons.Outlined.Description else Icons.Outlined.FavoriteBorder, accent, 28.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(if (saved) {
                        if (unviewed == 1) "Record ready" else "Records ready"
                    } else "Track blood pressure",
                        style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(if (saved) {
                        if (unviewed == 1) "Saved today" else "$unviewed saved today"
                    } else "Add a reading from your cuff",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                if (saved) Text("View", Modifier.clip(CircleShape).background(Palette.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp), color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                IconButton(::dismiss) {
                    Icon(Icons.Outlined.Close, "Dismiss", Modifier.size(18.dp), tint = Palette.textSecondary)
                }
            }
        }
    })
}
