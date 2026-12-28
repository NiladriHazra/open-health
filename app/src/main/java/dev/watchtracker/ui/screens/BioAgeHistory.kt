package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.watchtracker.ui.components.datePickerAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.R
import dev.watchtracker.UiState
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.PillTabs
import dev.watchtracker.ui.components.TrendLine
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Keep the weekly axis continuous. Never reuse an older report for a missing week. */
internal fun weeklyAgeReports(
    today: BioAgeReport, state: UiState, labs: List<BioAgeReports.Lab>,
): List<Pair<LocalDate, BioAgeReport?>> {
    val raw = state.raw
    val dates = state.days.mapTo(mutableSetOf()) { it.date }
    val start = dates.minOrNull() ?: today.asOf
    return (52L downTo 0L).map { today.asOf.minusWeeks(it) }
        .filter { it >= start || it >= today.asOf.minusWeeks(1) }
        .map { date ->
            date to when {
                date == today.asOf -> today
                raw == null || date !in dates -> null
                else -> {
                    // Exclude future chart samples too, even when they wouldn't affect the estimate.
                    val snapshot = raw.copy(
                        vo2max = raw.vo2max.filter { it.time.atZone(raw.zone).toLocalDate() <= date },
                        bodyFatPct = raw.bodyFatPct.filter { it.time.atZone(raw.zone).toLocalDate() <= date },
                    )
                    val days = state.days.filter { it.date <= date && it.date > date.minusDays(37) }
                    BioAgeReports.build(days, snapshot, today.chronological, state.settings.sex, labs.filter { it.date <= date })
                        ?.takeIf { it.asOf == date }
                }
            }
        }
}

internal data class AgeMovement(val current: AgeMarker, val earlier: AgeMarker) {
    val difference = current.years - earlier.years
}

internal fun BioAgeReport.movements(earlier: BioAgeReport?): List<AgeMovement> {
    if (earlier == null || earlier.asOf != asOf.minusWeeks(1)) return emptyList()
    val baseline = earlier.markers.associateBy { it.key }
    // The main report holds lab results constant for the weekly comparison.
    return markers.filterNot { it.group == AgeGroup.BLOOD }.mapNotNull { now ->
        baseline[now.key]?.let { AgeMovement(now, it) }
    }.sortedByDescending { abs(it.difference) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BioAgeHistory(
    state: UiState, report: BioAgeReport, initialEmpty: Boolean = false,
    requestDays: (Int) -> Unit = {}, initialWindow: Int = 0, openResources: Boolean = false,
    openIllustration: Boolean = false, close: () -> Unit,
) {
    val context = LocalContext.current
    val store = LocalLabPreview.current ?: remember(context) { HealthRecordStore.get(context) }
    val labs by store.reports.collectAsState()
    val history by produceState<List<Pair<LocalDate, BioAgeReport?>>?>(null, report, state.days, state.raw, labs) {
        value = withContext(Dispatchers.Default) {
            weeklyAgeReports(report, state, labs.flatMap { r ->
                r.markers.map { BioAgeReports.Lab(it.name, it.value, it.unit, it.low, it.high, r.date) }
            })
        }
    }
    var selected by rememberSaveable(report.asOf) {
        mutableStateOf(if (initialEmpty) report.asOf.minusWeeks(1) else report.asOf)
    }
    var period by rememberSaveable { mutableIntStateOf(initialWindow.coerceIn(0, 2)) }
    val windows = listOf(4, 13, 52)
    val points = history.orEmpty().takeLast(windows[period] + 1)
    val index = points.indexOfFirst { it.first == selected }
    val current = points.getOrNull(index)?.second
    val previous = history?.firstOrNull { it.first == selected.minusWeeks(1) }?.second
    var explain by rememberSaveable { mutableStateOf(false) }
    var coverage by rememberSaveable { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    var labsOpen by rememberSaveable { mutableStateOf(false) }
    var marker by remember { mutableStateOf<AgeMarker?>(null) }
    var expand by rememberSaveable(selected) { mutableStateOf(false) }
    val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Close biological age", tint = Palette.textPrimary)
                }
                Text("Biological age", Modifier.padding(horizontal = 48.dp).semantics { heading() }, textAlign = TextAlign.Center,
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                if (selected != report.asOf) GlassIconButton({ selected = report.asOf }, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Today, "Back to latest", tint = Palette.textPrimary)
                }
            }
            if (history == null) {
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center) { AgePreparation(report, "Preparing age history") }
            } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState(if (openResources) Int.MAX_VALUE else 0))
                .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(current?.let { "%.1f".format(Locale.US, it.biological) } ?: "No data",
                            style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Heading,
                                fontSize = if (current == null) 28.sp else 40.sp, lineHeight = 44.sp), color = Palette.textPrimary)
                        Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Choose a week",
                            onClick = datePickerAction(selected, points.first().first, report.asOf) { date ->
                                selected = points.last { it.first <= date }.first
                            }), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(selected.format(format), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(16.dp), tint = Palette.textSecondary)
                        }
                    }
                    if (current != null) Column(Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "View coverage") { coverage = true },
                        horizontalAlignment = Alignment.End) {
                        Text(ageDifference(current.delta), textAlign = TextAlign.End, color = AgeInk.text(current.delta),
                            style = MaterialTheme.typography.titleSmall)
                        Text("${current.confidence}% coverage", textAlign = TextAlign.End,
                            color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (points.count { it.second != null } >= 2) TrendLine(
                    points.map { (d, r) -> d to r?.biological }, selected, { selected = it },
                    AgeInk.of(current?.delta ?: report.delta), format = { "%.1f".format(Locale.US, it) }, summary = false)
                else Text("At least two weekly estimates are needed for a trend.",
                    Modifier.fillMaxWidth().padding(vertical = 42.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ selected = points[index - 1].first }, enabled = index > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous week")
                    }
                    PillTabs(listOf("1M", "3M", "1Y"), period, { next ->
                        period = next
                        selected = report.asOf
                        requestDays(windows[next] * 7 + 30)
                    }, Modifier.weight(1f))
                    IconButton({ selected = points[index + 1].first }, enabled = index >= 0 && index < points.lastIndex) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week")
                    }
                }
                HorizontalDivider(color = Palette.divider)
                Text(if (selected == report.asOf) "This week’s changes" else "Weekly changes", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                val changes = current?.movements(previous).orEmpty()
                val baseline = previous?.biological ?: current?.weekAgo
                if (current != null && baseline != null) {
                    val delta = current.biological - baseline
                    Text(if (abs(delta) < .05) "Same estimate as last week" else
                        "%+.1f years since last week".format(Locale.US, delta),
                        style = MaterialTheme.typography.bodyMedium, color = AgeInk.text(delta))
                }
                if (changes.isEmpty()) Text("No comparable readings for these two weeks.", color = Palette.textSecondary)
                changes.take(if (expand) changes.size else 4).forEach { move ->
                    Surface(onClick = { marker = move.current }, modifier = Modifier.fillMaxWidth().pressSquish(),
                        color = Palette.surface, shape = RoundedCornerShape(18.dp)) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(move.current.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text(if (move.current.display == move.earlier.display) move.current.display
                                    else "${move.earlier.display} → ${move.current.display}",
                                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            }
                            Text(if (abs(move.difference) < .05) "No change" else "%+.1f yr".format(Locale.US, move.difference),
                                style = MaterialTheme.typography.labelLarge, color = AgeInk.text(move.difference))
                        }
                    }
                }
                if (changes.size > 4) TextButton({ expand = !expand }, Modifier.fillMaxWidth()) {
                    Text(if (expand) "Show less" else "All ${changes.size} changes", color = Palette.accent)
                }
                AgeComparison(history.orEmpty(), selected, report, state.profile, requestDays, openIllustration) {
                    selected = report.asOf
                }
                Text("Resources", Modifier.semantics { heading() }, color = Palette.textPrimary,
                    style = MaterialTheme.typography.titleMedium)
                AgeResource("How age is estimated", R.drawable.profile_age_orb) { guide = true }
                AgeResource("Sources and limits", R.drawable.recovery_valley) { explain = true }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (explain || coverage) ConfidenceSheet(current ?: report, initialInfo = explain,
            onLabs = { explain = false; coverage = false; labsOpen = true }) { explain = false; coverage = false }
        if (labsOpen) HealthRecordsSheet { labsOpen = false }
        if (guide) Dialog(onDismissRequest = { guide = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            BioAgeGuide(current ?: report) { guide = false }
        }
        if (current != null) marker?.let { AgeMarkerSheet(current, it) { marker = null } }
    }
}

@Composable
private fun AgeResource(label: String, art: Int, open: () -> Unit) {
    Surface(onClick = open, modifier = Modifier.fillMaxWidth().pressSquish(), color = Palette.surface, shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = Palette.surfaceHigh) {
                Image(painterResource(art), null, Modifier.size(64.dp, 54.dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            }
            Text(label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            dev.watchtracker.ui.components.CardArrow()
        }
    }
}

/** Keep missing weeks missing. A past comparison is available only for two actual reports. */
internal fun ageComparison(
    history: List<Pair<LocalDate, BioAgeReport?>>, end: LocalDate, weeks: Int,
): Double? {
    if (weeks !in 1..52) return null
    fun value(at: LocalDate) = history.firstOrNull { it.first == at }?.second
        ?.takeIf { it.asOf == at && it.biological.isFinite() }?.biological
    val current = value(end) ?: return null
    val earlier = value(end.minusWeeks(weeks.toLong())) ?: return null
    return current - earlier
}

@Composable
private fun AgeComparison(
    history: List<Pair<LocalDate, BioAgeReport?>>, end: LocalDate, report: BioAgeReport, profile: UserProfile,
    requestDays: (Int) -> Unit, openIllustration: Boolean, selectLatest: () -> Unit,
) {
    val latest = report.asOf
    var illustrating by rememberSaveable { mutableStateOf(openIllustration) }
    val spans = listOf(1, 4, 13, 52)
    var interval by rememberSaveable { mutableIntStateOf(1) }
    val weeks = spans[interval]
    val change = ageComparison(history, end, weeks)
    val start = end.minusWeeks(weeks.toLong())
    val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Age comparison", Modifier.weight(1f).semantics { heading() }, color = Palette.textPrimary,
            style = MaterialTheme.typography.titleMedium)
        TextButton({ illustrating = !illustrating }) {
            Text(if (illustrating) "View history" else "What if?", color = Palette.accent)
        }
    }
    Surface(Modifier.fillMaxWidth(), color = Palette.surface, shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (illustrating) {
                if (end != latest) {
                    Text("The illustration uses the latest estimate.", color = Palette.textSecondary,
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(selectLatest) { Text("Use ${latest.format(format)}", color = Palette.accent) }
                } else AgeIllustrationCard(report, profile)
                return@Column
            }
            PillTabs(listOf("1W", "4W", "13W", "52W"), interval, { index ->
                interval = index
                val from = end.minusWeeks(spans[index].toLong())
                if (from >= latest.minusWeeks(52)) requestDays((latest.toEpochDay() - from.toEpochDay()).toInt() + 30)
            })
            Text("${start.format(format)} – ${end.format(format)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (change == null) Text("Both weeks need an estimate.", color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            else {
                Text(if (abs(change) < .05) "No change" else "%+.1f years".format(Locale.US, change),
                    color = AgeInk.text(change), style = MaterialTheme.typography.headlineSmall)
                val values = history.filter { it.first in start..end }.map { it.second?.biological }
                dev.watchtracker.ui.components.TrendSparkline(values, AgeInk.of(change), Modifier.fillMaxWidth().height(70.dp))
            }
            Text("This compares past estimates only.", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
