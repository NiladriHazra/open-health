package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.SkeletonRows
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberLiftSummaries(sessions: List<StrengthSession>, records: List<PersonalRecord>): List<LiftSummary>? {
    val zone = ZoneId.systemDefault()
    val result = remember(sessions, records, zone) {
        mutableStateOf<List<LiftSummary>?>(if (sessions.isEmpty()) emptyList() else null)
    }
    LaunchedEffect(result) {
        if (result.value == null) result.value = withContext(Dispatchers.Default) { summarizeLifts(sessions, records, zone) }
    }
    return result.value
}

@Composable
private fun HistoryHeading(title: String, count: Int, noun: String, open: () -> Unit) {
    SectionHeader(title) {
        if (count > StrengthPreviewCount) {
            TextButton(open, Modifier.semantics { contentDescription = "View all $count $noun" }) {
                Text("View all ($count)", color = Palette.accent)
            }
        }
    }
}

internal fun LazyListScope.workoutPreview(
    sessions: List<StrengthSession>, open: (StrengthSession) -> Unit, viewAll: () -> Unit,
) {
    item("histHead") { HistoryHeading("History", sessions.size, "workouts", viewAll) }
    items(sessions.take(StrengthPreviewCount), key = { "s:${it.id}" }) { session -> SessionRow(session) { open(session) } }
}

internal fun LazyListScope.liftPreview(lifts: List<LiftSummary>, open: (String) -> Unit, viewAll: () -> Unit) {
    item("exHead") { HistoryHeading("Your lifts", lifts.size, "lifts", viewAll) }
    items(lifts.take(StrengthPreviewCount), key = { "ex:${it.id}" }) { lift -> LiftRow(lift) { open(lift.id) } }
}

/** Reuse the same detail screens. Closing a lift returns to the session that opened it, then
 * to the previous search and scroll position. No filtered list is saved across data changes. */
@Composable
internal fun StrengthHistoryScreen(
    page: StrengthHistoryPage, sessions: List<StrengthSession>, records: List<PersonalRecord>,
    lifts: List<LiftSummary>?, close: () -> Unit, delete: ((Long) -> Unit)? = null,
) {
    val scroll = rememberLazyListState()
    var query by rememberSaveable { mutableStateOf("") }
    var sessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var exerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    val details = rememberSaveableStateHolder()
    val workouts = page == StrengthHistoryPage.WORKOUTS
    val zone = ZoneId.systemDefault()
    val months = remember(workouts, sessions, zone) {
        if (workouts) strengthMonths(sessions, zone) else emptyMap()
    }
    val monthFormat = remember { DateTimeFormatter.ofPattern("MMMM yyyy") }
    val term = query.trim()
    val filtered = remember(months, term) {
        if (term.isEmpty()) months else months.mapValues { (month, rows) ->
            if (month.format(monthFormat).contains(term, ignoreCase = true)) rows
            else rows.filter { it.name.contains(term, ignoreCase = true) }
        }.filterValues { it.isNotEmpty() }
    }
    val matches = remember(lifts, term) {
        if (term.isEmpty()) lifts.orEmpty() else lifts.orEmpty().filter { it.matchesLift(term) }
    }
    exerciseId?.let { id ->
        ExerciseProgress(id, sessions, records, onBack = { exerciseId = null })
        return
    }
    val session = sessionId?.let { id -> sessions.firstOrNull { it.id == id } }
    if (session != null) {
        details.SaveableStateProvider(session.id) {
            SessionDetail(session, records, onBack = {
                details.removeState(session.id)
                sessionId = null
            }, onOpenExercise = { exerciseId = it }, onDelete = delete?.let { remove -> { remove(session.id) } })
        }
        return
    }
    BackHandler(onBack = close)
    val count = if (workouts) remember(filtered) { filtered.values.sumOf { it.size } } else matches.size
    val noun = if (workouts) "workout" else "lift"
    val summary = if (!workouts && lifts == null) null else "$count $noun" + if (count == 1) "" else "s"
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().imePadding()
        .padding(horizontal = 16.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader(page.title, close, summary) {
            if (query.isNotEmpty()) TextButton({
                query = ""
                scroll.requestScrollToItem(0)
            }) { Text("Clear", color = Palette.accent) }
        }
        SearchField(query, {
            query = it
            scroll.requestScrollToItem(0)
        }, if (workouts) "Search workouts or months" else "Search lifts, muscles or equipment")
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = scroll,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!workouts && lifts == null) {
                item { SkeletonRows(6, "Loading lifts") }
            } else if (count == 0) {
                item {
                    Text(if (term.isNotEmpty()) "No matches" else if (workouts) "No workouts yet" else "No lifts yet",
                        style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
                }
            } else if (workouts) {
                filtered.forEach { (month, rows) ->
                    item(key = "month:$month", contentType = "month") {
                        Text(month.format(monthFormat), Modifier.padding(top = 4.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    }
                    items(rows, key = { "s:${it.id}" }, contentType = { "workout" }) { row ->
                        SessionRow(row) { sessionId = row.id }
                    }
                }
            } else {
                items(matches, key = { "ex:${it.id}" }) { lift -> LiftRow(lift) { exerciseId = lift.id } }
            }
        }
    }
}
