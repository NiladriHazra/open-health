package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.calendar.*
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter

internal enum class CalendarPage { GOOGLE, ICLOUD, MANAGE, FREE_TIME, DENIED, EMPTY, FAILED, MISSING }

internal data class CalendarSample(
    val page: CalendarPage? = null,
    val calendars: List<DeviceCalendar> = emptyList(),
    val selected: Set<String> = emptySet(),
    val disconnect: Boolean = false,
    val busy: List<BusyTime> = emptyList(),
    val clock: Clock = Clock.systemDefaultZone(),
)
internal val LocalCalendarSample = staticCompositionLocalOf<CalendarSample?> { null }

internal class CalendarLink(
    val source: AtomCalendars?,
    private val prefs: SharedPreferences?,
    val key: String,
    val sample: CalendarSample?,
) {
    var selected by mutableStateOf(read())
        private set
    var allowed by mutableStateOf(source?.allowed() ?: (sample?.page != CalendarPage.DENIED))
    private fun read() = prefs?.getStringSet(key, null)?.toSet() ?: sample?.selected.orEmpty()
    fun refresh() { if (prefs != null) selected = read() }
    fun save(value: Set<String>) {
        prefs?.edit()?.putStringSet(key, value)?.apply()
        selected = value
    }
}

@Composable
internal fun rememberCalendarLink(preview: Boolean): CalendarLink {
    val context = LocalContext.current
    val sample = LocalCalendarSample.current
    val prefs = remember(context, preview, sample) {
        if (preview || sample != null) null else context.getSharedPreferences("atom_calendars", 0)
    }
    val user = if (prefs != null) remember(context) { AccountStore(context) }.account.collectAsState().value?.sub else null
    val link = remember(prefs, sample, user) {
        CalendarLink(if (prefs == null) null else AtomCalendars(context), prefs, calendarKey(user ?: "on_device"), sample)
    }
    DisposableEffect(link) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> link.refresh() }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { link.source?.let { link.allowed = it.allowed() } }
    return link
}

@Composable
internal fun AtomCalendarRows(preview: Boolean) {
    val link = rememberCalendarLink(preview)
    var page by rememberSaveable(link) { mutableStateOf(link.sample?.page) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice) {
        if (notice != null) { kotlinx.coroutines.delay(3000); notice = null }
    }
    IntelligenceSection("Calendars")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (link.selected.isNotEmpty()) {
            CalendarButton("Selected calendars", if (link.allowed) "${link.selected.size} connected" else "Permission needed",
                color = Palette.accent) { page = CalendarPage.MANAGE }
            if (link.allowed) CalendarButton("Find free time", "Today or tomorrow", color = Palette.good) {
                page = CalendarPage.FREE_TIME
            }
        }
        CalendarButton("Connect Google Calendar", artwork = dev.watchtracker.R.drawable.google_calendar) {
            page = CalendarPage.GOOGLE
        }
        CalendarButton("Other calendars", "Includes iCloud synced to Android", artwork = dev.watchtracker.R.drawable.calendar_local) {
            page = CalendarPage.ICLOUD
        }
    }
    notice?.let { Text(it, Modifier.padding(10.dp), color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall) }
    page?.let { first ->
        AtomCalendarSheet(link, first, { page = null }, onSaved = { notice = it })
    }
}

@Composable
private fun CalendarButton(
    title: String, hint: String? = null, color: Color = Palette.accent, artwork: Int? = null, open: () -> Unit,
) {
    val edge = Palette.textSecondary.copy(alpha = .34f)
    val treatment = if (artwork == null) Modifier.background(Palette.surface) else Modifier.drawWithCache {
        val stroke = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
        val inset = stroke.width / 2
        onDrawBehind {
            drawRoundRect(edge, androidx.compose.ui.geometry.Offset(inset, inset),
                androidx.compose.ui.geometry.Size(size.width - stroke.width, size.height - stroke.width),
                CornerRadius(18.dp.toPx() - inset), style = stroke)
        }
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).then(treatment)
        .clickable(role = Role.Button, onClick = open).padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (artwork != null) Image(painterResource(artwork), null, Modifier.size(36.dp))
        else Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(32.dp).background(color.copy(.12f), RoundedCornerShape(9.dp))
            .padding(5.dp), tint = color)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (hint != null) Text(hint, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        }
        if (artwork != null) Icon(Icons.Outlined.Add, null, Modifier.size(32.dp)
            .background(Palette.textSecondary.copy(.09f), androidx.compose.foundation.shape.CircleShape)
            .padding(5.dp), tint = Palette.textPrimary) else Chevron()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AtomCalendarSheet(
    link: CalendarLink, first: CalendarPage, close: () -> Unit,
    onSaved: (String) -> Unit = {}, draft: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val clock = link.sample?.clock ?: Clock.systemDefaultZone()
    val today = LocalDate.now(clock)
    var day by rememberSaveable { mutableStateOf(today) }
    var page by rememberSaveable { mutableStateOf(first) }
    var choice by remember(link) { mutableStateOf(link.selected) }
    var confirm by rememberSaveable { mutableStateOf(link.sample?.disconnect == true) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    var windows by remember(day, link.selected) { mutableStateOf<List<OpenTime>?>(null) }
    var settingsIssue by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        link.allowed = granted
        page = if (granted) CalendarPage.MANAGE else CalendarPage.DENIED
    }
    fun choose() {
        when {
            link.source == null -> page = if (link.allowed) CalendarPage.MANAGE else CalendarPage.DENIED
            link.source.allowed() -> { link.allowed = true; page = CalendarPage.MANAGE }
            else -> permission.launch(Manifest.permission.READ_CALENDAR)
        }
    }
    fun openSettings(access: Boolean) {
        val intent = if (access) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            else Intent(Settings.ACTION_SYNC_SETTINGS)
        settingsIssue = link.source == null || runCatching { context.startActivity(intent) }.isFailure
    }
    LaunchedEffect(page, day, link.allowed, link.selected) {
        if (page !in setOf(CalendarPage.MANAGE, CalendarPage.FREE_TIME)) return@LaunchedEffect
        if (!link.allowed && link.source != null) {
            page = CalendarPage.DENIED
            return@LaunchedEffect
        }
        try {
            if (page == CalendarPage.MANAGE) {
                calendars = null
                val available = withContext(Dispatchers.IO) {
                    link.source?.available() ?: link.sample?.calendars.orEmpty()
                }
                calendars = available.sortedByDescending { it.google == (first == CalendarPage.GOOGLE) }
                choice = choice.intersect(available.map { it.key }.toSet())
                if (available.isEmpty()) page = CalendarPage.EMPTY
            } else {
                windows = null
                val selected = link.selected
                if (selected.isEmpty()) { page = CalendarPage.MISSING; return@LaunchedEffect }
                val date = day
                windows = withContext(Dispatchers.IO) {
                    val blocks = link.source?.busy(selected, date, clock.zone) ?: link.sample?.busy.orEmpty()
                    freeTimes(date, clock.zone, clock.instant(), blocks)
                }
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: SecurityException) { link.allowed = false; page = CalendarPage.DENIED }
        catch (_: MissingCalendar) { page = CalendarPage.MISSING }
        catch (_: Exception) { page = CalendarPage.FAILED }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val title = when (page) {
            CalendarPage.GOOGLE -> "Google Calendar"
            CalendarPage.ICLOUD -> "Other calendars"
            CalendarPage.FREE_TIME -> "Find free time"
            else -> "Connected calendars"
        }
        IntelligenceHeader(title, close)
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (page) {
                CalendarPage.GOOGLE, CalendarPage.ICLOUD -> {
                    val google = page == CalendarPage.GOOGLE
                    Image(painterResource(if (google) dev.watchtracker.R.drawable.google_calendar else dev.watchtracker.R.drawable.calendar_local),
                        null, Modifier.align(Alignment.CenterHorizontally).size(64.dp))
                    CalendarNote(if (google) "Sync your Google calendar with Android first."
                        else "For iCloud, first sync the calendar to Android using a compatible calendar app. Open Health never asks for your Apple password.")
                    IntelligenceCard {
                        CalendarStep("1", "Allow read access", "Android grants calendar access. Choose which calendars to use next.")
                        IntelligenceDivider()
                        CalendarStep("2", "Pick free time", "Busy times stay on this phone. Only a time you choose can go into a chat draft.")
                    }
                    if (link.source != null) TextButton({ openSettings(false) }) { Text("Android sync settings", color = Palette.accent) }
                }
                CalendarPage.MANAGE -> {
                    CalendarNote("Only selected calendars are checked when you look for free time.")
                    if (calendars?.let { found -> link.selected.any { key -> found.none { it.key == key } } } == true) {
                        CalendarNote("A previous selection is unavailable. Save a new selection or disconnect.")
                    }
                    if (calendars == null) ActivityIndicator()
                    else IntelligenceCard {
                        calendars.orEmpty().forEachIndexed { index, cal ->
                            if (index > 0) IntelligenceDivider()
                            val checked = cal.key in choice
                            fun change(value: Boolean) { choice = if (value) choice + cal.key else choice - cal.key }
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = ::change)
                                .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(Modifier.size(14.dp).background(Color(cal.color).copy(alpha = 1f), RoundedCornerShape(4.dp)))
                                Text(cal.name, Modifier.weight(1f), color = Palette.textPrimary)
                                SquishSwitch(checked, ::change, Modifier.clearAndSetSemantics {})
                            }
                        }
                    }
                }
                CalendarPage.FREE_TIME -> {
                    dev.watchtracker.ui.components.RubberSegment(listOf("Today", "Tomorrow"), if (day == today) 0 else 1,
                        { day = today.plusDays(it.toLong()) }, height = 46.dp)
                    CalendarNote("Gaps of 30 minutes or more between 8 am and 9 pm in your selected calendars.")
                    if (draft != null) CalendarNote("Choose a time to review a workout request before sending.")
                    val slots = windows
                    if (slots == null) ActivityIndicator()
                    else if (slots.isEmpty()) CalendarNote("No open time in this window. Try another day.")
                    else IntelligenceCard {
                        slots.forEachIndexed { index, window ->
                            if (index > 0) IntelligenceDivider()
                            val fmt = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
                            val label = "${window.start.format(fmt)} – ${window.end.format(fmt)}"
                            if (draft == null) Text(label, Modifier.padding(16.dp), color = Palette.textPrimary)
                            else IntelligenceLink(label, null) {
                                draft("I’m free on ${day.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))} from $label. Suggest a short workout for this window.")
                                close()
                            }
                        }
                    }
                }
                else -> {
                    val denied = page == CalendarPage.DENIED
                    CalendarNote(when (page) {
                        CalendarPage.DENIED -> "Calendar permission is off. You can change it in Android settings."
                        CalendarPage.EMPTY -> "No visible calendars found. Sync a calendar on your phone, then try again."
                        CalendarPage.MISSING -> "A selected calendar is no longer available. Check your selection before planning."
                        else -> "Couldn’t read calendars. Try again in a moment."
                    })
                    if (link.source != null) TextButton({ openSettings(denied) }) {
                        Text(if (denied) "Open app settings" else "Android sync settings", color = Palette.accent)
                    }
                }
            }
            if (settingsIssue) CalendarNote("Open Settings on your phone to change calendar access.")
            if (link.selected.isNotEmpty() && page !in setOf(CalendarPage.GOOGLE, CalendarPage.ICLOUD, CalendarPage.FREE_TIME)) {
                TextButton({ confirm = true }, Modifier.fillMaxWidth(), destructive = true) { Text("Disconnect calendars") }
            }
        }
        val manage = page == CalendarPage.MANAGE
        Button({
            when (page) {
                CalendarPage.MANAGE -> { link.save(choice); onSaved("Calendar selection saved"); close() }
                CalendarPage.FREE_TIME -> close()
                else -> choose()
            }
        }, Modifier.ownRow().navigationBarsPadding().padding(18.dp).heightIn(min = 42.dp),
            enabled = !manage || (calendars != null && choice.isNotEmpty() && choice != link.selected)) {
            Text(when (page) {
                CalendarPage.MANAGE -> "Save calendars"
                CalendarPage.FREE_TIME -> "Done"
                CalendarPage.DENIED, CalendarPage.EMPTY, CalendarPage.FAILED -> "Try again"
                else -> "Choose calendars"
            })
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Disconnect calendars?") },
            text = { Text("Open Health will forget your selection. Events on your phone won’t change. You can revoke calendar permission in Android settings.") },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
            confirmButton = { TextButton({ link.save(emptySet()); onSaved("Calendars disconnected"); close() }, destructive = true) {
                Text("Disconnect")
            } })
    }
}

@Composable
private fun CalendarStep(number: String, title: String, detail: String) {
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(number, color = Palette.accent, style = MaterialTheme.typography.titleLarge)
        Column {
            Text(title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            CalendarNote(detail)
        }
    }
}

@Composable
private fun CalendarNote(note: String) {
    Text(note, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
}
