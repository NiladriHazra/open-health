package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.foundation.layout.Box
import dev.watchtracker.ui.components.inProgress
import dev.watchtracker.ui.components.LoadingRow
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.data.workout.ManualActivityLog
import dev.watchtracker.data.workout.activityInstant
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.Slider
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.roundToInt

internal val LocalManualActivityPreview = staticCompositionLocalOf { false }

internal class ActivityLogModel(file: File?) : ViewModel() {
    val log = ManualActivityLog(file)
    var loadFailed by mutableStateOf(false)
        private set

    suspend fun load() {
        try {
            log.load()
            loadFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        }
    }
}

@Composable
internal fun manualActivityModel(preview: Boolean = LocalManualActivityPreview.current): ActivityLogModel {
    val app = LocalContext.current.applicationContext
    val model = viewModel<ActivityLogModel>(key = "manual-activity-$preview") {
        ActivityLogModel(if (preview) null else File(app.filesDir, "manual-activities.json"))
    }
    LaunchedEffect(model) { model.load() }
    return model
}

private val activities = mapOf(
    "Cardio" to listOf("Indoor Walk", "Outdoor Walk", "Indoor Run", "Outdoor Run", "Trail Run", "Hiking", "Indoor Cycling", "Outdoor Cycling", "Elliptical", "Stair Climbing", "Rowing", "Mixed Cardio", "Jump Rope"),
    "Strength" to listOf("Strength Training", "Functional Training", "Cross Training", "Core Training", "HIIT", "Calisthenics"),
    "Mobility" to listOf("Yoga", "Pilates", "Stretching", "Cooldown", "Tai Chi", "Barre"),
    "Sports" to listOf("Archery", "American Football", "Badminton", "Baseball", "Basketball", "Boxing", "Cricket", "Dance", "Football", "Golf", "Hockey", "Martial Arts", "Pickleball", "Rugby", "Squash", "Table Tennis", "Tennis", "Volleyball"),
    "Outdoor" to listOf("Climbing", "Kayaking", "Open Water Swimming", "Pool Swimming", "Skating", "Skiing", "Snowboarding", "Surfing", "Other"),
)
private val allActivities = activities.values.flatten().sorted()
private val dateFormat = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val timeFormat = DateTimeFormatter.ofPattern("h:mm a")
private fun Double.display() = BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()
private fun Int.duration() = if (this < 60) "${this}m" else "${this / 60}h ${this % 60}m"

@Composable
internal fun ActivityLogCard(
    entries: List<ManualActivity>,
    preview: Boolean = LocalManualActivityPreview.current,
    date: LocalDate? = null,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var opened by rememberSaveable(date) { mutableStateOf<String?>(null) }
    var history by rememberSaveable(date) { mutableStateOf(false) }
    val model = manualActivityModel(preview)
    val scope = rememberCoroutineScope()
    SoftCard(shape = RoundedCornerShape(20.dp), padding = 4.dp) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { opened = "" }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(FitInk.strength.copy(alpha = .14f), androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), tint = FitInk.deep(FitInk.strength))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Log activity", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text("Add one your watch missed", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            if (model.loadFailed) {
                TextButton({ scope.launch { model.load() } }, destructive = true) { Text("Retry history") }
            } else if (entries.isNotEmpty()) {
                TextButton({ history = true }) { Text("History (${entries.size})", color = Palette.accent) }
            }
        }
        entries.take(if (date == null) 1 else 3).forEach { row ->
            HorizontalDivider(color = Palette.divider)
            LoggedRow(row, zone) { opened = row.id }
        }
    }
    if (history) ActivityHistory(entries, zone, { history = false }) {
        history = false
        opened = it.id
    }
    opened?.let { id ->
        ManualActivitySheet(onDismiss = { opened = null }, preview = preview, selectedId = id, date = date, zone = zone)
    }
}

@Composable
private fun LoggedRow(row: ManualActivity, zone: ZoneId, open: () -> Unit) {
    val date = row.start.atZone(zone)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActivityIcon(row.type)
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${date.format(DateTimeFormatter.ofPattern("MMM d, h:mm a"))} · Manual",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Text(row.minutes.duration(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
    }
}

@Composable
private fun ActivityIcon(type: String) {
    val style = activityStyle(type)
    Box(Modifier.size(40.dp).background(style.color.copy(.13f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(style.icon, null, tint = FitInk.deep(style.color), modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityHistory(entries: List<ManualActivity>, zone: ZoneId, dismiss: () -> Unit, open: (ManualActivity) -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            item { Text("Manual activities", style = headingStyle(24.sp), color = Palette.textPrimary) }
            items(entries, key = { it.id }) { row -> LoggedRow(row, zone) { open(row) } }
        }
    }
}

internal data class ActivityStart(
    val selected: String? = null, val edit: Boolean = false, val draft: ManualActivity? = null,
    val amount: ActivityAmount? = null,
    val previewSavedAt: Long? = null,
)

private enum class LogStep { PICK, EDIT, RESULT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManualActivitySheet(
    onDismiss: () -> Unit,
    preview: Boolean = LocalManualActivityPreview.current,
    selectedId: String = "",
    date: LocalDate? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    start: ActivityStart = ActivityStart(),
) {
    val model = manualActivityModel(preview)
    val entries by model.log.entries.collectAsStateWithLifecycle()
    val id = rememberSaveable(selectedId) { selectedId.ifEmpty { UUID.randomUUID().toString() } }
    val original = entries.firstOrNull { it.id == id }
    val scope = rememberCoroutineScope()
    var step by rememberSaveable(id) { mutableStateOf(if (start.edit) LogStep.EDIT else if (selectedId.isBlank()) LogStep.PICK else LogStep.RESULT) }
    var saving by remember(id) { mutableStateOf(false) }
    var savedAt by rememberSaveable(id) { mutableStateOf(start.previewSavedAt?.takeIf { preview }) }
    val completionTime = savedAt?.takeIf { step == LogStep.RESULT }
    var confirm by rememberSaveable(id) { mutableStateOf(false) }
    var issue by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var selected by rememberSaveable(id) { mutableStateOf(start.selected) }
    val kind = selected ?: original?.type
    val dismiss = { if (!saving) onDismiss() }
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true, confirmValueChange = { !saving })
    OpenHealthBottomSheet(onDismissRequest = dismiss, sheetState = sheet, containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            if (completionTime == null) Row(verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(dismiss, enabled = !saving) {
                    Text(if (step == LogStep.RESULT) "Close" else "Cancel")
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(when (step) {
                        LogStep.PICK -> "Activities"
                        LogStep.EDIT -> if (original != null) "Edit activity" else "Log activity"
                        LogStep.RESULT -> "Activity"
                    }, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() })
                }
                if (step == LogStep.PICK) {
                    GlassTextButton({ step = LogStep.EDIT }, enabled = kind != null, prominent = true) {
                        Text("Next")
                    }
                } else if (original != null) {
                    GlassIconButton({ confirm = true }, enabled = !saving) {
                        Icon(Icons.Outlined.Delete, "Delete activity", tint = Palette.critical)
                    }
                } else Spacer(Modifier.width(72.dp))
            }
            issue?.let { Text(it, color = Palette.critical, style = MaterialTheme.typography.bodyMedium) }
            if (model.loadFailed) {
                Text("Your manual log couldn’t be read. Existing entries are unchanged.", color = Palette.critical)
                TextButton({ scope.launch { model.load() } }) { Text("Retry") }
            } else when (step) {
                LogStep.PICK -> holder.SaveableStateProvider("pick") {
                    ActivityPicker(entries, kind) { selected = it }
                }
                LogStep.EDIT -> if (kind != null) holder.SaveableStateProvider("editor") {
                    ActivityEditor(id, original, kind, date, zone, start, saving, { issue = null; step = LogStep.PICK },
                        { issue = it }) { activity ->
                        if (!saving) {
                            val isNew = original == null
                            saving = true
                            issue = null
                            scope.launch {
                                try {
                                    model.log.save(activity)
                                    if (isNew) savedAt = System.currentTimeMillis()
                                    holder.removeState("editor")
                                    step = LogStep.RESULT
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: IllegalArgumentException) {
                                    issue = e.message
                                } catch (_: Exception) {
                                    issue = "Couldn’t save this activity. Check your phone storage and retry."
                                } finally { saving = false }
                            }
                        }
                    }
                }
                LogStep.RESULT -> if (original != null) {
                    if (completionTime != null) {
                        ActivityCompletion(original, zone, completionTime, preview, enabled = !saving,
                            view = { savedAt = null; issue = null }, discard = { confirm = true })
                    } else {
                        ActivityResultView(original, zone, preview, enabled = !saving, edit = { step = LogStep.EDIT }, done = dismiss)
                    }
                } else LoadingRow("Loading activity…")
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(if (completionTime != null) "Discard activity?" else "Delete activity?") },
        text = { Text("This removes only this manual entry from your Fitness log.") },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        confirmButton = {
            TextButton({
                confirm = false
                saving = true
                scope.launch {
                    try {
                        model.log.delete(id)
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        issue = "Couldn’t delete this activity. Please retry."
                    } finally { saving = false }
                }
            }, destructive = true) { Text(if (completionTime != null) "Discard" else "Delete") }
        })
}

@Composable
private fun ActivityPicker(rows: List<ManualActivity>, selected: String?, select: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All types") }
    var open by remember { mutableStateOf(false) }
    val recent = remember(rows) { rows.map { it.type }.distinct().take(5) }
    val options = (activities[category]?.sorted() ?: allActivities).filter { it.contains(query.trim(), ignoreCase = true) }
    val featured = if (query.isBlank() && category == "All types") recent else emptyList()
    val remaining = (options - featured.toSet()).groupBy { it.first() }
    TextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
        placeholder = { Text("Search activities") }, singleLine = true,
        leadingIcon = { Icon(Icons.Outlined.Search, null) })
    Box {
        TextButton({ open = true }) {
            Icon(Icons.Outlined.FilterList, null, tint = Palette.textPrimary)
            Text(category, Modifier.padding(start = 8.dp), color = Palette.textPrimary)
        }
        GlassMenu(open, { open = false }) {
            (listOf("All types") + activities.keys).forEach { group ->
                GlassMenuItem(group, { category = group; open = false })
            }
        }
    }
    key(category, query) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (featured.isNotEmpty()) {
                item { Text("Recents", color = Palette.textSecondary) }
                items(featured, key = { it }) { ActivityChoice(it, selected == it, select) }
            }
            if (options.isEmpty()) item {
                Text("No matches. Choose Other to enter a custom name.", color = Palette.textSecondary)
                ActivityChoice("Other", selected == "Other", select)
            }
            remaining.forEach { (letter, group) ->
                item { Text(letter.toString(), Modifier.padding(top = 6.dp), color = Palette.textSecondary) }
                items(group, key = { it }) { ActivityChoice(it, selected == it, select) }
            }
        }
    }
}

@Composable
private fun ActivityChoice(type: String, active: Boolean, select: (String) -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
        .then(if (active) Modifier.border(1.5.dp, Palette.accent, shape) else Modifier)
        .selectable(active, role = Role.RadioButton) { select(type) }.padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ActivityIcon(type)
        Text(type, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        if (active) Icon(Icons.Outlined.Check, null, tint = Palette.textPrimary)
    }
}

@Composable
private fun ActivityEditor(
    id: String, original: ManualActivity?, type: String, date: LocalDate?, zone: ZoneId,
    checkpoint: ActivityStart, saving: Boolean, changeType: () -> Unit, issue: (String?) -> Unit, save: (ManualActivity) -> Unit,
) {
    val seed = original ?: checkpoint.draft
    val initial = remember(id) {
        val default = LocalDateTime.now(zone).minusMinutes(30).truncatedTo(ChronoUnit.MINUTES)
        seed?.start?.atZone(zone)?.toLocalDateTime()
            ?: if (date != null && date.isBefore(LocalDate.now(zone))) date.atTime(default.toLocalTime()) else default
    }
    var startText by rememberSaveable { mutableStateOf(initial.toString()) }
    val start = LocalDateTime.parse(startText)
    var title by rememberSaveable { mutableStateOf(seed?.let { if (it.title != it.type) it.title else "" }.orEmpty()) }
    var duration by rememberSaveable { mutableStateOf((seed?.minutes ?: 30).toString()) }
    var energy by rememberSaveable { mutableStateOf(seed?.energy?.display().orEmpty()) }
    var distance by rememberSaveable { mutableStateOf(seed?.distance?.display().orEmpty()) }
    var kj by rememberSaveable { mutableStateOf(seed?.kilojoules ?: false) }
    val preferredMiles = distanceUnit() == DistanceUnit.MILES
    var miles by rememberSaveable { mutableStateOf(seed?.miles ?: preferredMiles) }
    var effort by rememberSaveable { mutableStateOf(seed?.effort) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SoftCard(onClick = if (saving) null else changeType, shape = RoundedCornerShape(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActivityIcon(type)
                Text(type, Modifier.weight(1f), color = Palette.textPrimary, style = headingStyle(22.sp))
                Icon(Icons.Outlined.Edit, "Change activity", tint = Palette.textSecondary)
            }
        }
        TextField(title, { if (it.length <= 72) title = it }, Modifier.fillMaxWidth(),
            label = { Text("Activity name") }, placeholder = { Text(type) }, enabled = !saving, singleLine = true)
        SoftCard(shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(dev.watchtracker.ui.components.datePickerAction(start.toLocalDate()) {
                    startText = it.atTime(start.toLocalTime()).toString()
                }, enabled = !saving) { Text(start.format(dateFormat), color = Palette.textPrimary) }
                TextButton(dev.watchtracker.ui.components.timePickerAction(start.toLocalTime()) {
                    startText = start.toLocalDate().atTime(it).toString()
                }, enabled = !saving) { Text(start.format(timeFormat), color = Palette.textPrimary) }
            }
            TextField(duration, { if (it.length <= 4 && it.all(Char::isDigit)) duration = it },
                Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                label = { Text("Duration") }, suffix = { Text("min") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        SoftCard(shape = RoundedCornerShape(16.dp)) {
            ActivityNumber(ActivityAmount.ENERGY, energy, kj, !saving, checkpoint.amount == ActivityAmount.ENERGY) { value, alternate ->
                energy = value
                kj = alternate
            }
            HorizontalDivider(color = Palette.divider)
            ActivityNumber(ActivityAmount.DISTANCE, distance, miles, !saving, checkpoint.amount == ActivityAmount.DISTANCE) { value, alternate ->
                distance = value
                miles = alternate
            }
        }
        SoftCard(shape = RoundedCornerShape(16.dp)) {
            CardTitle("Perceived effort", effort?.let { "$it / 10 · ${effortWords[it - 1]}" } ?: "Optional") {
                if (effort != null) TextButton({ effort = null }, enabled = !saving) { Text("Clear") }
            }
            val direction = LocalLayoutDirection.current
            val gradient = remember(direction) {
                val stops = (1..10).map(::effortColor)
                Brush.horizontalGradient(if (direction == LayoutDirection.Rtl) stops.reversed() else stops)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().height(10.dp).background(gradient, CircleShape))
                Slider(value = (effort ?: 5).toFloat(), onValueChange = { effort = it.roundToInt() },
                    modifier = Modifier.semantics {
                        contentDescription = "Perceived effort"
                        stateDescription = effort?.let { "$it of 10, " + effortWords[it - 1] } ?: "Unrated"
                    }, valueRange = 1f..10f, steps = 8, enabled = !saving, tint = Color.Transparent)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("1 · Easy", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                Text("10 · Maximum", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
        }
        Text("Saved on this phone. Watch scores stay unchanged.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        ActivityButton(if (saving) "Saving…" else if (original == null) "Add to log" else "Save changes", !saving) {
            val minutes = duration.toIntOrNull()
            val kcal = energy.replace(',', '.').toDoubleOrNull()
            val km = distance.replace(',', '.').toDoubleOrNull()
            when {
                minutes == null || minutes !in 1..1440 -> issue("Enter a duration from 1 to 1,440 minutes.")
                energy.isNotBlank() && (kcal == null || kcal !in 0.0..999999.0) -> issue("Enter a valid energy value or leave it blank.")
                distance.isNotBlank() && (km == null || km !in 0.001..99999.0) -> issue("Enter a positive distance or leave it blank.")
                else -> {
                    val instant = try {
                        activityInstant(start, zone, original?.start)
                    } catch (e: IllegalArgumentException) {
                        issue(e.message)
                        return@ActivityButton
                    }
                    save(ManualActivity(id, type, title.trim().ifEmpty { type }, instant, minutes, kcal, kj, km, miles, effort))
                }
            }
        }
    }
}

@Composable
private fun ActivityButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, Modifier.ownRow().heightIn(min = 42.dp), enabled = enabled, busy = text.inProgress) {
        StatusText(text)
    }
}

@Composable
private fun ActivityResultView(row: ManualActivity, zone: ZoneId, preview: Boolean, enabled: Boolean, edit: () -> Unit, done: () -> Unit) {
    val start = row.start.atZone(zone)
    val unit = if (row.miles) "mi" else "km"
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ActivityIcon(row.type)
        Text(row.title, style = headingStyle(28.sp), color = Palette.textPrimary)
        Text("${start.format(dateFormat)} · ${start.format(timeFormat)}", color = Palette.textSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftCard(Modifier.weight(1f), shape = RoundedCornerShape(18.dp)) {
                Text("Duration", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Text(row.minutes.duration(), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            }
            SoftCard(Modifier.weight(1f), shape = RoundedCornerShape(18.dp)) {
                Text("Finished", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Text(row.end.atZone(zone).format(timeFormat), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            }
        }
        if (row.distance != null || row.energy != null || row.effort != null) SoftCard(shape = RoundedCornerShape(18.dp)) {
            row.distance?.let { ResultLine("Distance", "${it.display()} $unit") }
            row.paceSeconds?.let {
                val seconds = it.roundToInt()
                ResultLine("Average pace", "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} / $unit")
            }
            row.energy?.let { ResultLine("Active energy", "${it.display()} " + if (row.kilojoules) "kJ" else "kcal") }
            row.effort?.let { ResultLine("Effort", "$it / 10 · ${effortWords[it - 1]}") }
        }
        Text(if (preview) "Sample log · Only available during this preview" else "Manual entry · Saved on this device",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        ActivityButton("Done", enabled, done)
        GlassTextButton(edit, enabled = enabled) { Text("Edit activity") }
    }
}

@Composable
private fun ResultLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = Palette.textSecondary)
        Text(value, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
    }
}
