package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.ChartNote
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.HistoryColors
import dev.watchtracker.ui.components.HistoryPeriodControls
import dev.watchtracker.ui.components.rememberHistoryPeriod
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

internal val fitDate = DateTimeFormatter.ofPattern("MMM d, yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FitnessSheet(
    title: String, close: () -> Unit, scrollToEnd: Boolean = false, chart: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(scrollToEnd) { if (scrollToEnd) scroll.scrollTo(Int.MAX_VALUE) }
    val surface = if (chart) Palette.surface else Palette.background
    OpenHealthBottomSheet(
        onDismissRequest = close, containerColor = surface, contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center) {
            GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Filled.Close, "Close $title", Modifier.size(22.dp))
            }
            Text(title, Modifier.padding(horizontal = 48.dp).semantics { heading() },
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.fillMaxWidth().then(if (chart) Modifier.fillMaxHeight(.94f) else Modifier)
            .background(Palette.background).navigationBarsPadding().imePadding().verticalScroll(scroll)
            .then(if (chart) Modifier else Modifier.padding(horizontal = 16.dp, vertical = 12.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun FitnessPeriod(
    end: LocalDate, earliest: LocalDate,
    details: @Composable ColumnScope.(ClosedRange<LocalDate>) -> Unit,
    content: @Composable ColumnScope.(ClosedRange<LocalDate>) -> Unit,
) {
    var period by rememberHistoryPeriod(end)
    val dates = period.start..period.end
    Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 16.dp)
        .padding(top = 10.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        content(dates)
        HistoryPeriodControls(period, minOf(earliest, end), end, HistoryColors()) { period = it }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        details(dates)
    }
}

@Composable
internal fun HistoryLine(
    points: List<Pair<LocalDate, Double>>, color: Color, format: (Double) -> String,
    range: ClosedRange<LocalDate>,
    selected: Int = points.lastIndex, select: ((Int) -> Unit)? = null,
) {
    if (points.isEmpty()) return
    val dates = remember { DateTimeFormatter.ofPattern("MMM d") }
    val values = remember(points, range) {
        points.map { (date, value) -> (date.toEpochDay() - range.start.toEpochDay()).toDouble() to value }
    }
    LineChart(
        values, color,
        xLabel = { range.start.plusDays(it.roundToLong()).format(dates) },
        yLabel = format, average = false, dots = points.size < 32,
        periodDays = (range.endInclusive.toEpochDay() - range.start.toEpochDay() + 1).toInt(),
        selected = selected, select = select,
    )
}

@Composable
internal fun FitnessValue(value: String, unit: String, date: String, source: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Row {
            val small = value.length > 6 || LocalDensity.current.fontScale > 1.35f
            Text(value, Modifier.alignByBaseline(),
                style = headingStyle(if (small) 34.sp else 42.sp, -1.1f).copy(fontFeatureSettings = "tnum"),
                color = Palette.textPrimary)
            if (unit.isNotEmpty()) Text(unit, Modifier.padding(start = 6.dp).alignByBaseline(),
                style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(date, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
            if (source != null) Text(source, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        }
    }
}

@Composable
internal fun StrengthOverview(
    sessions: List<StrengthSession>, onOpen: (String) -> Unit, initial: StrengthMeasure = StrengthMeasure.VOLUME,
    showMenu: Boolean = false, showHistory: Boolean = false,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val recent = remember(sessions, today) {
        sessions.filter { it.start.atZone(zone).toLocalDate() in today.minusDays(29)..today && it.workSets.isNotEmpty() }
    }
    if (sessions.none { it.workSets.isNotEmpty() }) return
    var measure by rememberSaveable { mutableStateOf(initial) }
    var menu by remember { mutableStateOf(showMenu) }
    var history by rememberSaveable { mutableStateOf(showHistory) }
    val totals = remember(recent, measure) { strengthGroups(recent, measure) }
    val exercises = remember(recent) { recent.flatMap { s -> s.workSets.map { it.exerciseId }.distinct() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (recent.isNotEmpty()) SoftCard {
            Box {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { menu = true }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(measure.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Icon(Icons.Filled.UnfoldMore, "Change metric", tint = Palette.textSecondary)
                }
                GlassMenu(menu, { menu = false }) {
                    StrengthMeasure.entries.forEach { choice ->
                        GlassMenuItem(choice.label, { measure = choice; menu = false }, selected = choice == measure)
                    }
                }
            }
            MuscleWheel(totals, measure)
            if (measure == StrengthMeasure.LOAD) ChartNote("30 days · Hard sets",
                "Each hard set counts fully for the primary muscle and half for supporting muscles.")
            else Text("30 days · Primary muscle", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        SoftCard(onClick = { history = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Strength progression", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Icon(Icons.Filled.ChevronRight, null, tint = Palette.textSecondary)
            }
            if (recent.isEmpty()) Text("No working sets in 30 days",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            exercises.take(3).forEach { (id, count) ->
                val ex = ExerciseLibrary.find(id)
                val series = remember(recent, id) { strengthSeries(recent, id, zone) }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ex?.name ?: id, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text("${ex?.equipmentLabel.orEmpty()} · $count ${if (count == 1) "session" else "sessions"}",
                            color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Sparkline(series.map { it.second }, FitInk.cardio, Modifier.size(90.dp, 38.dp))
                }
            }
        }
    }
    if (history) {
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        val ids = remember(sessions) { sessions.flatMap { it.workSets }.map { it.exerciseId }.distinct() }
        FitnessSheet("Strength progression", { history = false }, chart = true) {
            val earliest = sessions.minOf { it.start }.atZone(zone).toLocalDate()
            FitnessPeriod(today, earliest, details = {
                Text("Exercises", style = MaterialTheme.typography.titleSmall)
                ids.filter { selected == null || it == selected }.forEach { id ->
                    ExerciseLibrary.find(id)?.let { ex -> ExerciseRow(ex, { history = false; onOpen(id) }) }
                }
            }) { range ->
                val series = remember(range, selected, sessions, zone) {
                    strengthSeries(sessions.filter { it.start.atZone(zone).toLocalDate() in range }, selected, zone)
                }
                val unit = when (selected?.let { ExerciseLibrary.find(it)?.measure }) {
                    Measure.REPS -> "reps"
                    Measure.SECONDS -> "s"
                    else -> "kg"
                }
                var inspected by remember(series) { mutableIntStateOf(series.lastIndex) }
                val reading = series.getOrNull(inspected)
                Text("Cumulative total", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                FitnessValue(reading?.let { kg(it.second) } ?: "—", if (reading == null) "" else unit,
                    reading?.first?.format(fitDate) ?: "No completed sets")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoicePill("All", selected == null, { selected = null })
                    ids.forEach { id -> ChoicePill(ExerciseLibrary.find(id)?.name ?: id, selected == id, { selected = id }) }
                }
                HistoryLine(series, FitInk.cardio, ::kg, range, inspected) { inspected = it }
            }
        }
    }
}

@Composable
private fun MuscleWheel(values: Map<MuscleGroup, Double>, measure: StrengthMeasure) {
    val groups = listOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.LEGS, MuscleGroup.SHOULDERS, MuscleGroup.CORE, MuscleGroup.ARMS)
    val maximum = groups.maxOf { values[it] ?: 0.0 }.coerceAtLeast(1.0)
    val colors = listOf(Color(0xFFE3AE16), Color(0xFF9AB940), Color(0xFF19ADAB),
        Color(0xFF63A6EB), Color(0xFFED9649), Color(0xFF78BD62))
    val fractions = groups.map { animateFloatAsState(((values[it] ?: 0.0) / maximum).toFloat(), label = it.label) }
    val track = Palette.surfaceHigh
    val compact = LocalDensity.current.fontScale > 1.15f
    @Composable fun label(i: Int) {
        val value = values[groups[i]] ?: 0.0
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${kg(value)} ${if (measure == StrengthMeasure.FREQUENCY && value == 1.0) "session" else measure.unit}",
                style = MaterialTheme.typography.labelMedium, color = FitInk.deep(colors[i]))
            Text(groups[i].label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
    @Composable fun wheel(modifier: Modifier) {
        Canvas(modifier) {
            val stroke = size.minDimension / 8.5f
            for (sector in groups.indices) for (ring in 0..2) {
                val r = (ring + 1.6f) * stroke
                val d = Offset(center.x - r, center.y - r)
                val arc = Size(r * 2, r * 2)
                val amount = (fractions[sector].value * 3 - ring).coerceIn(0f, 1f)
                val style = Stroke(stroke * .90f)
                drawArc(track, sector * 60f - 119f, 58f, false, d, arc, style = style)
                if (amount > 0f) drawArc(colors[sector], sector * 60f - 119f, 58f * amount, false, d, arc, style = style)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (compact) {
            wheel(Modifier.size(155.dp))
            groups.indices.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { i -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { label(i) } }
                }
            }
        } else {
            label(0)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) { label(5); label(4) }
                wheel(Modifier.weight(1.7f).aspectRatio(1f))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) { label(1); label(2) }
            }
            label(3)
        }
    }
}
