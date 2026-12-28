package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.tile
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import dev.watchtracker.ui.components.RangeLine
import dev.watchtracker.ui.components.CardHeading
import dev.watchtracker.ui.components.Standing
import dev.watchtracker.ui.components.Better
import dev.watchtracker.ui.food.softCard
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Spa
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.navigationBarsPadding

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.MetricThemes
import dev.watchtracker.ui.components.SmoothTrendChart
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.TrendBuckets
import dev.watchtracker.ui.components.TrendCard
import dev.watchtracker.ui.components.TrendEmptyRow
import dev.watchtracker.ui.components.TrendHeader
import dev.watchtracker.ui.components.TrendPoint
import dev.watchtracker.ui.components.TrendsEmptyCard
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val rangeDay = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** Strain levels in one blue family, lighter for easy days and deeper for all out. */
private val strainLight = Color(0xFFB3CDF4)
private val strainModerate = Color(0xFF6A9BE6)
private val strainHigh = Color(0xFF2F6FD1)
private val strainAllOut = Color(0xFF1F4E9A)

private fun strainColor(v: Double): Color = when {
    v < 10 -> strainLight
    v < 14 -> strainModerate
    v < 18 -> strainHigh
    else -> strainAllOut
}

/** One metric's series for the current window and the window before it. */
private class Series(
    val now: List<Pair<LocalDate, Double?>>,
    val before: List<Double>,
) {
    val present = now.mapNotNull { it.second }
    val average = present.takeIf { it.isNotEmpty() }?.average()
    /** Change against the previous window, once both have a few readings. */
    val change: Double? = average?.let { a -> before.takeIf { it.size >= 3 }?.average()?.let { a - it } }
}

/**
 * Biology: every metric as a compact trend card (value, how it sits against your
 * own baseline, a sparkline for the selected period). Tap a card for the full chart with ranges and breakdown.
 */
@Composable
fun TrendsScreen(
    state: UiState,
    onSelectDate: (LocalDate) -> Unit,
    onEnsureDays: (Int) -> Unit,
    bottomInset: Dp,
    onOpenSetup: () -> Unit = {},
    onFullScreen: (Boolean) -> Unit = {},
) {
    LaunchedEffect(Unit) { onEnsureDays(60) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var alertsOpen by rememberSaveable { mutableStateOf(false) }
    if (alertsOpen) dev.watchtracker.notify.AlertsSheet(onDismiss = { alertsOpen = false })
    val display = state.settings.calculations.caloriesDisplay
    val specs = remember(display) {
        listOf(
            dev.watchtracker.ui.components.MetricSpecs.recovery,
            dev.watchtracker.ui.components.MetricSpecs.strain,
            dev.watchtracker.ui.components.MetricSpecs.sleepHours,
            dev.watchtracker.ui.components.MetricSpecs.hrv,
            dev.watchtracker.ui.components.MetricSpecs.restingHr,
            dev.watchtracker.ui.components.MetricSpecs.breathing,
            dev.watchtracker.ui.components.MetricSpecs.steps,
            dev.watchtracker.ui.components.MetricSpecs.dailyEnergy(display),
            dev.watchtracker.ui.components.MetricSpecs.avgHr,
            dev.watchtracker.ui.components.MetricSpecs.sleepScore,
        )
    }
    val context = LocalContext.current
    val preview = LocalLabPreview.current != null
    val prefs = remember(context, preview) { if (preview) null else context.getSharedPreferences("biology", 0) }
    val labels = remember(specs) { specs.map { it.label } }
    var pins by remember(prefs, labels) {
        mutableStateOf(BiomarkerPins.restore(prefs?.getString("trend_pins", null), labels))
    }
    var editingPins by rememberSaveable { mutableStateOf(false) }
    if (editingPins) PinEditor(labels, pins, close = { editingPins = false }) { updated ->
        prefs?.edit { putString("trend_pins", updated.labels.joinToString("|")) }
        pins = updated
        editingPins = false
    }
    var period by rememberSaveable { mutableIntStateOf(1) }
    val recent = remember(state.days, period) { state.days.takeLast(listOf(7, 30, 60)[period]) }
    val nothing = remember(specs, recent) { specs.all { spec -> recent.none { spec.pick(it) != null } } }
    // Keep favorites in place even when a shorter period has no readings.
    val pinned = remember(pins, specs) {
        pins.labels.mapNotNull { label -> specs.firstOrNull { it.label == label } }
    }
    val (pinnedReadPairs, pinnedUnread) = remember(pinned, recent) {
        val (read, unread) = pinned.partition { spec -> recent.any { spec.pick(it) != null } }
        read.chunked(2) to unread
    }
    val (withDataPairs, empty) = remember(specs, pins, recent) {
        val (withData, noData) = specs.filterNot { it.label in pins.labels }
            .partition { spec -> recent.any { spec.pick(it) != null } }
        withData.chunked(2) to noData
    }
    // Biological age from the view model, the same number Home and Profile show.
    val report = state.bioReport
    var marker by remember { mutableStateOf<dev.watchtracker.domain.AgeMarker?>(null) }
    var guideOpen by rememberSaveable { mutableStateOf(false) }
    if (guideOpen && report != null) {
        Dialog(
            onDismissRequest = { guideOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val profile = remember(context) { context.getSharedPreferences("profile", 0) }
            val owner = state.account?.sub ?: "local"
            val notesKey = "biology_notes_" + java.util.UUID.nameUUIDFromBytes(owner.toByteArray())
            val saved = remember(profile, notesKey, preview) {
                if (preview) AgeHabits() else AgeHabits.decode(profile.getString(notesKey, null))
            }
            BioAgeGuide(report, initialHabits = saved, saveNotes = { updated ->
                if (!preview) profile.edit { putString(notesKey, updated.encode()) }
            }) { guideOpen = false }
        }
    }
    var confidenceOpen by remember { mutableStateOf(false) }
    var changeOpen by remember { mutableStateOf(false) }
    if (changeOpen && report != null) BioAgeHistory(state, report, requestDays = onEnsureDays) { changeOpen = false }
    var labsOpen by remember { mutableStateOf(false) }
    if (labsOpen) HealthRecordsSheet { labsOpen = false }
    report?.let { r ->
        marker?.let { m -> AgeMarkerSheet(r, m) { marker = null } }
        if (confidenceOpen) ConfidenceSheet(r, onLabs = { confidenceOpen = false; labsOpen = true }) {
            confidenceOpen = false
        }
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The tint fades out as the page scrolls and the status bar fades in with it, so the two never meet in a hard line.
    fun scrolled(over: Float) = if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / over).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize()) {
        val warmth = if ((report?.delta ?: 0.0) > 0) Color(0xFFFFC26A) else Color(0xFF68DEC4)
        val strength = if (Palette.isDark) 0.15f else 0.32f
        Box(Modifier.graphicsLayer { alpha = 1f - scrolled(140.dp.toPx()) }.fillMaxWidth().height(406.dp).background(
            Brush.linearGradient(listOf(Color(0xFFADA5FF).copy(alpha = strength), warmth.copy(alpha = strength))),
        ).background(Brush.verticalGradient(listOf(Color.Transparent, Palette.background))))
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 12.dp,
                bottom = bottomInset + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "title", contentType = "title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (report != null) {
                        TextButton(onClick = { guideOpen = true }) {
                            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = Palette.textPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("How it works", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    dev.watchtracker.ui.components.TitleAction(Icons.Outlined.Notifications, "Alerts", { alertsOpen = true })
                }
            }
            item(key = "bioage", contentType = "bioage") {
                if (report != null) BioAgeHero(report, onChange = { changeOpen = true }) { confidenceOpen = true }
                else AgeIntroduction(onOpenSetup)
            }
            report?.let { r ->
                item(key = "markers_title", contentType = "section_title") {
                    Text("Age Biomarkers", Modifier.padding(top = 14.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                }
                item(key = "markers", contentType = "markers") { AgeBiomarkers(r.completeGroups()) { marker = it } }
            }
            item(key = "labs", contentType = "labs") { LabResultsCard { labsOpen = true } }
            item(key = "body_readings", contentType = "body_readings") { BiologyReadings(state) }
            item(key = "pressure", contentType = "pressure") {
                PressureLogCard(state.raw?.bloodPressure.orEmpty(), state.raw?.zone ?: java.time.ZoneId.systemDefault())
            }
            item(key = "trend_period", contentType = "trend_period") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Biomarker trends", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        GlassTextButton(onClick = { editingPins = true }) { Text("Edit pins") }
                    }
                    dev.watchtracker.ui.components.PillTabs(listOf("7 days", "30 days", "60 days"), period, { period = it })
                }
            }
            if (nothing && report != null) item(key = "empty", contentType = "empty") { TrendsEmptyCard(onOpenSetup) }
            if (pinned.isNotEmpty()) {
                item(key = "pinned_heading", contentType = "pin_heading") { PinHeading("Pinned") }
                items(
                    pinnedReadPairs,
                    key = { "pin_" + it.first().label },
                    contentType = { if (it.size == 1) "trend_single" else "trend_pair" },
                ) { pair -> TrendPair(pair, recent) { open = it } }
                items(pinnedUnread, key = { it.label }, contentType = { "trend_unread" }) { spec ->
                    Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(16.dp)) {
                        Text(spec.label, Modifier.weight(1f), color = Palette.textPrimary)
                        Text("No readings", color = Palette.textSecondary)
                    }
                }
                if (withDataPairs.isNotEmpty()) item(key = "other_heading", contentType = "pin_heading") { PinHeading("Other trends") }
            }
            items(
                withDataPairs,
                key = { it.first().label },
                contentType = { if (it.size == 1) "trend_single" else "trend_pair" },
            ) { pair -> TrendPair(pair, recent) { open = it } }
            if (empty.isNotEmpty()) {
                item(key = "waiting", contentType = "waiting") {
                    dev.watchtracker.ui.components.MissingReadings(empty.map { it.label }, "Appears after your watch records it")
                }
            }
        }
        StatusBarScrim(Modifier.graphicsLayer { alpha = scrolled(20.dp.toPx()) })
        open?.let { label ->
            val spec = specs.firstOrNull { it.label == label } ?: specs.first()
            MetricSheet(spec, specs, state, onEnsureDays) { open = null }
        }
    }
}

/** The dial is a clock, never a made-up age or confidence score. */
@Composable
private fun AgeIntroduction(onOpenSetup: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Biological age", style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
        Text(
            "See how sleep, activity and fitness contribute to your estimate.",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
        )
        val ink = Palette.textPrimary
        AgeGuideDial(Modifier.padding(vertical = 12.dp).size(160.dp))
        Text(
            "Sync health data", Modifier.clip(CircleShape).background(ink)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpenSetup)
                .padding(vertical = 14.dp, horizontal = 26.dp),
            color = Palette.background, style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(10.dp))
    }
}

/** A metric's full chart as a bottom sheet: close on the left, the name centred, then the chart. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MetricSheet(
    spec: dev.watchtracker.ui.components.MetricSpec,
    specs: List<dev.watchtracker.ui.components.MetricSpec>,
    state: UiState,
    onEnsureDays: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    MetricDetailSheet(spec.label, onDismiss) {
        androidx.compose.runtime.CompositionLocalProvider(dev.watchtracker.ui.components.LocalEnsureDays provides onEnsureDays) {
            dev.watchtracker.ui.components.MetricHistory(
                listOf(spec) + specs.filter { it != spec }.take(3), state.days, state.selectedDate, card = false,
            )
        }
    }
}

private fun themeFor(spec: dev.watchtracker.ui.components.MetricSpec): dev.watchtracker.ui.components.CardTheme = when (spec.label) {
    "Recovery" -> CardThemes.recovery
    "Strain" -> CardThemes.strain
    "Sleep", "Sleep score" -> CardThemes.sleep
    "HRV" -> MetricThemes.hrv
    "Resting HR", "Daytime HR" -> MetricThemes.heartRate
    "Breathing" -> MetricThemes.respiration
    "Steps" -> MetricThemes.steps
    else -> MetricThemes.calories
}

/** Two trends side by side; an odd one out takes the full width. */
@Composable
private fun TrendPair(pair: List<dev.watchtracker.ui.components.MetricSpec>, days: List<DayMetrics>, open: (String) -> Unit) {
    if (pair.size == 1) MetricTrendCard(pair[0], days) { open(pair[0].label) }
    else dev.watchtracker.ui.components.Tray {
        ProfilePair(
            { MetricTrendCard(pair[0], days, it, stacked = true) { open(pair[0].label) } },
            { MetricTrendCard(pair[1], days, it, stacked = true) { open(pair[1].label) } },
        )
    }
}

/** One metric at a glance: icon and name, the latest value, its place against baseline, and a sparkline. */
@Composable
private fun MetricTrendCard(
    spec: dev.watchtracker.ui.components.MetricSpec, days: List<DayMetrics>, modifier: Modifier = Modifier.fillMaxWidth(),
    stacked: Boolean = false, onOpen: () -> Unit,
) {
    val values = remember(days, spec) { days.map { spec.pick(it) } }
    val present = remember(values) { values.filterNotNull() }
    val latest = remember(present) { present.lastOrNull() }
    val date = remember(days, values) { days.getOrNull(values.indexOfLast { it != null })?.date }
    val range = remember(present) { dev.watchtracker.ui.components.usualRange(present.dropLast(1)) }
    // Steps, energy and strain only add up through the day, so an unfinished day isn't called low.
    val adding = spec.label in setOf("Steps", "Active energy", "Total energy", "Strain")
    val partial = adding && date == LocalDate.now()
    val better = when (spec.label) {
        "Strain", "Daytime HR", "Breathing" -> Better.NEITHER
        else -> if (spec.higherIsBetter) Better.HIGHER else Better.LOWER
    }
    val standing = if (latest == null) Standing.BUILDING else dev.watchtracker.ui.components.standing(latest, range, partial)
    val reveal = rememberReveal(values.size)
    LaunchedEffect(reveal) { reveal.animateTo(1f, androidx.compose.animation.core.tween(760, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    Column(
        modifier.then(if (stacked) Modifier.tile() else Modifier.softCard())
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen).pressSquish(0.98f)
            .padding(start = 14.dp, end = 12.dp, top = 13.dp, bottom = 12.dp),
    ) {
        CardHeading(trendIcon(spec.label), spec.label) {
            if (!stacked) dev.watchtracker.ui.components.CardArrow()
        }
        @Composable
        fun reading() {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(latest?.let(spec.format) ?: "—", Modifier.alignByBaseline(), style = dev.watchtracker.ui.workout.headingStyle(24.sp),
                    color = Palette.textPrimary, maxLines = 1)
                if (latest != null && spec.unit.isNotEmpty()) Text(" ${spec.unit}", Modifier.alignByBaseline().weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
            }
        }
        @Composable
        fun day() {
            if (date != null && date != LocalDate.now()) Text(rangeDay.format(date), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        if (stacked) {
            RangeLine(values, range, better, Modifier.padding(top = 12.dp, bottom = 8.dp).fillMaxWidth().height(54.dp), partial) { reveal.value }
            reading()
            dev.watchtracker.ui.components.StandingLabel(standing, better, Modifier.padding(top = 2.dp))
            day()
        } else Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                reading()
                dev.watchtracker.ui.components.StandingLabel(standing, better)
                day()
            }
            RangeLine(values, range, better, Modifier.weight(1.1f).height(66.dp), partial) { reveal.value }
        }
    }
}

private fun trendIcon(label: String): androidx.compose.ui.graphics.vector.ImageVector = when (label) {
    "Recovery" -> androidx.compose.material.icons.Icons.Filled.Spa
    "Strain" -> androidx.compose.material.icons.Icons.Filled.Speed
    "HRV" -> androidx.compose.material.icons.Icons.Filled.MonitorHeart
    "Breathing" -> androidx.compose.material.icons.Icons.Filled.Air
    "Steps" -> androidx.compose.material.icons.Icons.AutoMirrored.Filled.DirectionsWalk
    "Active energy", "Total energy" -> androidx.compose.material.icons.Icons.Filled.LocalFireDepartment
    "Sleep", "Sleep score" -> androidx.compose.material.icons.Icons.Filled.Bedtime
    else -> androidx.compose.material.icons.Icons.Filled.Favorite
}

@Composable
private fun BarTrend(
    title: String,
    theme: CardTheme,
    series: Series,
    unit: String,
    format: (Double) -> String,
    changeText: (Double) -> String,
    better: Boolean?,
    range: String,
    empty: String,
    trailing: (@Composable () -> Unit)? = null,
    chart: @Composable (List<TrendPoint>) -> Unit,
) {
    val average = series.average
    if (average == null) {
        TrendEmptyRow(title, empty, theme)
        return
    }
    val points = remember(series.now) { TrendBuckets.of(series.now) }
    TrendCard {
        TrendHeader(title, theme, format(average), unit, series.change, changeText, better, range, trailing)
        chart(points)
    }
}

@Composable
private fun LineTrend(
    title: String,
    theme: CardTheme,
    series: Series,
    unit: String,
    color: Color,
    format: (Double) -> String,
    changeText: (Double) -> String,
    better: Boolean?,
    range: String,
    empty: String,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
) {
    val average = series.average
    if (average == null) {
        TrendEmptyRow(title, empty, theme)
        return
    }
    val points = remember(series.now) { TrendBuckets.of(series.now) }
    TrendCard {
        TrendHeader(title, theme, format(average), unit, series.change, changeText, better, range)
        Spacer(Modifier.height(6.dp))
        SmoothTrendChart(points, color, format, selected, onSelect)
    }
}

/** This preference stores only an ordered list of metric names, never their readings. */
internal data class BiomarkerPins(val labels: List<String>) {
    fun toggle(label: String) = BiomarkerPins(if (label in labels) labels - label else labels + label)

    fun move(label: String, direction: Int): BiomarkerPins {
        val from = labels.indexOf(label)
        val to = from + direction
        if (from < 0 || to !in labels.indices) return this
        return BiomarkerPins(labels.toMutableList().apply { add(to, removeAt(from)) })
    }

    companion object {
        fun restore(saved: String?, available: List<String>): BiomarkerPins {
            // The daily energy pin follows the selected measure without losing its place.
            val energy = available.firstOrNull { it == "Active energy" || it == "Total energy" }
            return BiomarkerPins(saved.orEmpty().split('|').mapNotNull { label ->
                when (label) {
                    in available -> label
                    "Active energy", "Total energy" -> energy
                    else -> null
                }
            }.distinct())
        }
    }
}

@Composable
private fun PinHeading(label: String) {
    Text(label, Modifier.padding(top = 8.dp), color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PinEditor(
    labels: List<String>, saved: BiomarkerPins, close: () -> Unit,
    initial: BiomarkerPins = saved, busy: Boolean = false, issue: String? = null,
    save: (BiomarkerPins) -> Unit,
) {
    var draft by remember(saved) { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val available = labels.filter { it !in draft.labels && it.contains(query.trim(), ignoreCase = true) }
    OpenHealthBottomSheet(
        onDismissRequest = close,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(onClick = close) { Text("Cancel") }
                Text("Edit pins", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassTextButton(enabled = !busy && draft != saved, onClick = { save(draft) }, prominent = true) {
                    Text("Save")
                }
            }
            issue?.let { Text(it, color = Palette.critical) }
            LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (query.isBlank() && draft.labels.isNotEmpty()) {
                    item(key = "pinned_heading", contentType = "pin_heading") { PinHeading("Pinned") }
                    items(draft.labels, key = { it }, contentType = { "pinned_row" }) { label ->
                        val index = draft.labels.indexOf(label)
                        Row((if (reduced) Modifier else Modifier.animateItem()).fillMaxWidth()
                            .background(Palette.surface, RoundedCornerShape(16.dp)),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { draft = draft.toggle(label) }) {
                                Icon(Icons.Filled.Remove, "Unpin $label", tint = Palette.critical)
                            }
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                            IconButton(onClick = { draft = draft.move(label, -1) }, enabled = index > 0) {
                                Icon(Icons.Filled.KeyboardArrowUp, "Move $label up")
                            }
                            IconButton(onClick = { draft = draft.move(label, 1) }, enabled = index < draft.labels.lastIndex) {
                                Icon(Icons.Filled.KeyboardArrowDown, "Move $label down")
                            }
                        }
                    }
                }
                item(key = "unpinned_heading", contentType = "pin_heading") {
                    PinHeading(if (query.isBlank()) "Unpinned" else "Matching unpinned biomarkers")
                }
                if (available.isEmpty()) item(key = "empty_available", contentType = "empty_message") {
                    Text(if (query.isBlank()) "All biomarkers pinned" else "No matches",
                        Modifier.padding(vertical = 14.dp), color = Palette.textSecondary)
                }
                items(available, key = { it }, contentType = { "unpinned_row" }) { label ->
                    Row((if (reduced) Modifier else Modifier.animateItem()).fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp)).background(Palette.surface)
                        .clickable(onClickLabel = "Pin $label") {
                            draft = draft.toggle(label)
                            query = ""
                        }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Add, null, tint = Palette.accent)
                        Text(label, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                }
            }
            TextField(
                value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                placeholder = { Text("Search biomarkers") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        }
    }
}
