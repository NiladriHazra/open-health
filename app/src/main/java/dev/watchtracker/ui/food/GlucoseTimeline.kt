package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.units.BloodGlucose
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.GlucoseDay
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val dayLabel = DateTimeFormatter.ofPattern("MMM d, yyyy")

/** A general Health Connect refresh can finish with no change to this day's glucose. */
internal fun addedGlucoseReadings(
    day: GlucoseDay, before: Set<TimedValue>?, refreshing: Boolean, failed: Boolean,
): Int = if (before == null || refreshing || failed) 0 else day.readings.count { it !in before }

internal fun glucoseNumber(value: Double, mg: Boolean): String =
    if (mg) BloodGlucose.millimolesPerLiter(value).inMilligramsPerDeciliter.roundToInt().toString()
    else String.format(Locale.getDefault(), "%.1f", value)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlucoseTimeline(
    date: LocalDate, zone: ZoneId, readings: List<TimedValue>, entries: List<FoodEntry>,
    allowed: Boolean, refreshing: Boolean, failed: Boolean,
    settings: (() -> Unit)?, refresh: (() -> Unit)?,
    displayMg: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    initialCoverage: Boolean = false,
    initialMeal: Boolean = false,
    initialHistory: Boolean = false,
    persistPrompt: Boolean = false,
    initialPromptHidden: Boolean = false,
    onLog: ((GlucoseMealAction) -> Unit)? = null,
) {
    val day = remember(date, zone, readings, entries, allowed) { GlucoseDay(date, zone, readings, entries, allowed) }
    var beforeRefresh by remember(date, zone, allowed) { mutableStateOf<Set<TimedValue>?>(null) }
    LaunchedEffect(beforeRefresh, refreshing, failed) {
        if (beforeRefresh != null && !refreshing) {
            if (!failed) delay(4500)
            beforeRefresh = null
        }
    }
    var history by rememberSaveable(date, allowed) { mutableStateOf(initialHistory) }
    var setup by rememberSaveable { mutableStateOf<GlucosePage?>(null) }
    var coverage by rememberSaveable(date, allowed) { mutableStateOf(initialCoverage || initialMeal) }
    var logging by rememberSaveable(date) { mutableStateOf(false) }
    var mealFocus by remember(day.markers) { mutableStateOf(day.markers.lastOrNull().takeIf { initialMeal }) }
    fun reviewMeal(marker: GlucoseDay.Marker) {
        history = false
        mealFocus = marker
        coverage = true
    }
    fun showCoverage(show: Boolean) {
        coverage = show
        mealFocus = null
    }
    var mg by displayMg
    val inspection = remember(day) { mutableStateOf<TimedValue?>(null) }
    var inspected by inspection
    val browsing by remember(day) { derivedStateOf { inspected != null } }
    val latest = day.readings.lastOrNull()
    val unit = if (mg) "mg/dL" else "mmol/L"
    val tint = if (Palette.isDark) Color(0xFFB8AFFE) else Color(0xFF7560C7)
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = remember(zone, use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(zone) }
    fun time(instant: Instant) = clock.format(instant)
    val heading = date.format(dayLabel)
    setup?.let { page ->
        val last = remember(allowed, readings) { GlucoseDay.latestReading(readings, allowed) }
        GlucoseSetup(allowed, last?.let { "${it.time.atZone(zone).format(dayLabel)} · ${time(it.time)}" },
            refreshing, failed, tint, settings, refresh, page) { setup = null }
    }
    if (logging && onLog != null) GlucoseMealSheet(date, close = { logging = false }) {
        logging = false
        onLog(it)
    }
    if (!allowed) {
        GlucoseConnectPrompt(persistPrompt, initialPromptHidden) { setup = GlucosePage.SENSOR }
        return
    }
    // A day with nothing to plot takes one line; setup and syncing stay a tap away.
    if (latest == null && day.markers.isEmpty() && !failed && !refreshing) {
        dev.watchtracker.ui.components.MissingReadings(listOf("Blood glucose"), "No readings for this day",
            icon = Icons.Outlined.Bloodtype) { setup = GlucosePage.MANAGE }
        return
    }
    Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(tint.copy(.12f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Bloodtype, null, Modifier.size(20.dp), tint)
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text("Blood glucose", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(heading,
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            if (refresh != null) GlassIconButton({
                beforeRefresh = day.readings.toSet()
                refresh()
            }, enabled = !refreshing) {
                if (refreshing) ActivityIndicator(Modifier.size(18.dp), color = tint)
                else Icon(Icons.Outlined.Refresh, "Refresh Health Connect", Modifier.size(20.dp), Palette.textSecondary)
            }
            GlassIconButton({ setup = GlucosePage.MANAGE }) {
                Icon(Icons.Outlined.Settings, "Manage glucose access", Modifier.size(20.dp), Palette.textSecondary)
            }
        }
        val added = remember(day, beforeRefresh, refreshing, failed) {
            addedGlucoseReadings(day, beforeRefresh, refreshing, failed)
        }
        if (added > 0) Text(if (added == 1) "1 new reading for this day" else "$added new readings for this day",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge, color = tint)
        if (failed && !refreshing) Text(
            when {
                latest != null -> "Sync incomplete. Showing saved readings."
                refresh != null -> "Sync incomplete. Tap refresh to retry."
                else -> "Health Connect couldn’t finish syncing."
            },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        val openLog: (() -> Unit)? = if (onLog == null) null else ({ logging = true })
        if (latest == null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    if (!failed || refreshing) Text(
                        if (refreshing) "Checking Health Connect…" else "No readings for this day",
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    TextButton({ setup = GlucosePage.SENSOR }) { Text("Check monitor setup", color = tint) }
                }
                SensorIcon(72.dp)
            }
            if (day.markers.isNotEmpty()) MealGlucoseCoverage(day, zone, readings, mg, tint, coverage, ::showCoverage, openLog, mealFocus)
            else if (openLog != null) GlassTextButton(openLog) { Text("+ Log food") }
            return@Column
        }
        DayGlucosePlot(day, zone, inspection, tint, mg, clock, { mg = !mg }, ::reviewMeal)
        if (day.markers.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(
                    day.markers,
                    key = { "${it.meal.name}_${it.time.epochSecond}_${it.time.nano}" },
                    contentType = { "meal_marker" },
                ) { marker ->
                    Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Review meal readings") {
                        reviewMeal(marker)
                    }.padding(vertical = 5.dp).background(marker.meal.tint().copy(.10f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(marker.meal.icon(), null, Modifier.size(16.dp), tint = marker.meal.tint())
                        Text("${marker.meal.label} · ${time(marker.time)}", style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ history = true }, Modifier.weight(1f)) {
                val count = day.readings.size
                Text(if (count == 1) "View reading" else "View $count readings", color = tint)
            }
            if (browsing) TextButton({ inspected = null }) { Text("Latest", color = tint) }
            else if (onLog != null) GlassTextButton({ logging = true }) { Text("+ Log food") }
        }
        HorizontalDivider(color = Palette.divider)
        MealGlucoseCoverage(day, zone, readings, mg, tint, coverage, ::showCoverage, openLog, mealFocus)
    }
    if (history && allowed && latest != null) {
        OpenHealthBottomSheet(onDismissRequest = { history = false },
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.background) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Blood glucose", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    GlassIconButton({ history = false }) { Icon(Icons.Outlined.Close, "Close readings", tint = Palette.textPrimary) }
                }
                Text("$heading · Health Connect", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Text("Readings can arrive late. Meal markers use log times. Entries added for past days can have default times.",
                    Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                val events = remember(day) {
                    (day.readings.map { it.time to it } + day.markers.map { it.time to it }).sortedByDescending { it.first }
                }
                val start = events.indexOfFirst { it.second == inspected }.coerceAtLeast(0)
                val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(
                        events,
                        key = { (at, event) ->
                            when (event) {
                                is GlucoseDay.Marker -> "marker_${event.meal.name}_${at.epochSecond}_${at.nano}"
                                is TimedValue -> "reading_${at.epochSecond}_${at.nano}_${event.value.toBits()}"
                                else -> "event_${at.epochSecond}_${at.nano}_${event.hashCode()}"
                            }
                        },
                        contentType = { (_, event) ->
                            when (event) {
                                is GlucoseDay.Marker -> "marker"
                                is TimedValue -> "reading"
                                else -> "other"
                            }
                        },
                    ) { (at, event) ->
                        HorizontalDivider(color = Palette.divider)
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .background(if (event == inspected) tint.copy(.10f) else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClickLabel = if (event is TimedValue) "Show on chart" else "Review meal readings") {
                                when (event) {
                                    is GlucoseDay.Marker -> reviewMeal(event)
                                    is TimedValue -> {
                                        inspected = event
                                        history = false
                                    }
                                    else -> Unit
                                }
                            }.padding(horizontal = 8.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(time(at), Modifier.width(90.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                            when (event) {
                                is TimedValue -> Text("${glucoseNumber(event.value, mg)} $unit",
                                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                is GlucoseDay.Marker -> {
                                    Icon(event.meal.icon(), null, Modifier.size(20.dp), tint = event.meal.tint())
                                    Text("${event.meal.label} · ${event.foods.joinToString()}", Modifier.weight(1f).padding(start = 8.dp),
                                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                                    Chevron()
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

internal enum class GlucoseMealAction { GALLERY, CAMERA, SCAN, DESCRIBE, SEARCH, LIBRARY }

// Scrubbing changes the readout and cursor, independently of the surrounding meal list and settings.
@Composable
private fun DayGlucosePlot(
    day: GlucoseDay, zone: ZoneId, inspection: MutableState<TimedValue?>, tint: Color,
    mg: Boolean, clock: DateTimeFormatter, switchUnit: () -> Unit, reviewMeal: (GlucoseDay.Marker) -> Unit,
) {
    val selected = inspection.value
    val shown = selected ?: day.readings.last()
    GlucoseReadingHeader(shown.value, (if (selected == null) "Latest · " else "") + clock.format(shown.time),
        mg, tint, switchUnit)
    val markers = remember(day) { day.markers.map { it.time to it.meal } }
    val window = remember(day, zone) {
        glucoseWindow(day.readings.map { it.time } + day.markers.map { it.time },
            day.date.atStartOfDay(zone).toInstant(), day.date.plusDays(1).atStartOfDay(zone).toInstant())
    }
    GlucoseReadingPlot(day.readings, shown, window, tint, mg, clock, markers, openMeal = { at, meal ->
        day.markers.firstOrNull { it.time == at && it.meal == meal }?.let(reviewMeal)
    }) { inspection.value = it }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlucoseMealSheet(date: LocalDate, close: () -> Unit, choose: (GlucoseMealAction) -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close", tint = Palette.textPrimary) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Log food", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(date.format(dayLabel), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                Spacer(Modifier.width(48.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LogTile(Icons.Outlined.PhotoLibrary, "Import", Modifier.weight(1f)) { choose(GlucoseMealAction.GALLERY) }
                LogTile(Icons.Outlined.CameraAlt, "Capture", Modifier.weight(1f)) { choose(GlucoseMealAction.CAMERA) }
                LogTile(Icons.Outlined.QrCodeScanner, "Scan", Modifier.weight(1f)) { choose(GlucoseMealAction.SCAN) }
            }
            Column(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp)) {
                listOf(
                    Triple("Describe food", Icons.Outlined.Edit, GlucoseMealAction.DESCRIBE),
                    Triple("Search food", Icons.Outlined.Search, GlucoseMealAction.SEARCH),
                    Triple("My foods", Icons.Outlined.Restaurant, GlucoseMealAction.LIBRARY),
                ).forEachIndexed { index, (title, icon, action) ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { choose(action) }
                        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Icon(icon, null, Modifier.size(21.dp), tint = Palette.textSecondary)
                    }
                }
            }
        }
    }
}

/** Only the invitation is dismissed. Read access and the display preference remain independent. */
@Composable
private fun GlucoseConnectPrompt(persist: Boolean, initiallyHidden: Boolean, connect: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context, persist) {
        if (persist) context.getSharedPreferences("nutrition_goals", 0) else null
    }
    var hidden by rememberSaveable { mutableStateOf(prefs?.getBoolean("hide_cgm_prompt", false) ?: initiallyHidden) }
    val shape = RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().softCard(shape).easeHeight()) {
        if (hidden) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = connect).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SensorIcon(36.dp)
                Text("Connect CGM", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), Palette.textSecondary)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Connect CGM", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("See glucose readings shared through Health Connect.",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, fontWeight = FontWeight.Medium)
                    }
                    SensorIcon(78.dp)
                }
                val rounded = RoundedCornerShape(12.dp)
                val inset = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                val buttons: @Composable (Modifier) -> Unit = { modifier ->
                    GlassButton(onClick = {
                        hidden = true
                        prefs?.edit()?.putBoolean("hide_cgm_prompt", true)?.apply()
                    }, modifier = modifier.heightIn(min = 46.dp), contentPadding = inset) {
                        Text("Dismiss", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                    Button(onClick = connect, modifier = modifier.heightIn(min = 42.dp),
                        contentPadding = inset) {
                        Text("Connect", style = MaterialTheme.typography.labelLarge)
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth < 200.dp * LocalDensity.current.fontScale) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { buttons(Modifier.fillMaxWidth()) }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons(Modifier.weight(1f)) }
                }
            }
        }
    }
}
