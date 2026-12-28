package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.*
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.theme.Palette
import java.time.YearMonth
import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.domain.*
import dev.watchtracker.ui.workout.*
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin

/** Synthetic fixtures use the manual log's in-memory model and never save a status. */
@Composable
internal fun ActivityFlowReview(route: String, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val date = today.minusDays(1)
    when {
        route.startsWith("summary") -> SummaryFixture(route, today, zone, close)
        route.startsWith("period") -> PeriodFixture(route, date, zone, close)
        route.startsWith("status") -> {
            val schedule = when (route) {
                "statusperiod", "statussick" -> ActivitySchedule(ActivityStatus.SICK, today.plusDays(7), StatusDuration.WEEK)
                "statuskept", "statusunlimited" -> ActivitySchedule(ActivityStatus.SICK)
                else -> ActivitySchedule()
            }
            ActivityStatusSheet(schedule, today, 
                showPeriod = route == "statusperiod" || route == "statusunlimited", onSave = { close() }, onDismiss = close)
        }
        route.startsWith("title") || route in setOf("activitydetail", "activityzones", "activitysplits",
                "activityimpact", "activityeffort", "activityrecovery", "activityshort", "activitynext") -> {
            val day = remember(date, zone) { activityFixture(date, zone) }
            val row = day.workouts.first()
            val session = remember(row) { row.toCardio(day.hrSamples) }
            var title by remember(route) { mutableStateOf(if (route == "titlesaved") "Treadmill" else session.title) }
            val samples = if (route == "activityshort") day.hrSamples.filter {
                it.time < row.end || it.time in row.end.plusSeconds(30)..row.end.plusSeconds(70)
            } else day.hrSamples
            val nearby = if (route == "activitynext") day.workouts + row.copy(
                start = row.end.plusSeconds(50), end = row.end.plusSeconds(650), source = null
            ) else day.workouts
            ActivityHighlights(row, session.copy(title = title), day, samples, 192, zone,
                preview = true, nearby = nearby, initialTitleAction = route, onTitle = { title = it },
                initialIndex = when (route) {
                    "activityimpact", "activityeffort" -> 1
                    "activityzones" -> 2
                    "activitysplits", "activityrecovery", "activityshort", "activitynext" -> 4
                    else -> 0
                },
                close = close, more = close)
        }
        else -> CompositionLocalProvider(LocalManualActivityPreview provides true) {
            val model = manualActivityModel(true)
            var ready by remember(route) { mutableStateOf(false) }
            val selected = route != "activitypicker"
            val edit = route !in setOf("activitypicker", "activitypicked", "activitysaved")
            val filled = route in setOf("activityfilled", "activityhard", "activitysaved")
            val draft = ManualActivity("manual:review", "Indoor Walk", "Indoor Walk", date.atTime(20, 38).atZone(zone).toInstant(),
                30, if (filled || route == "activityenergy200") 200.0 else null, false, if (filled) 5.0 else null,
                false, if (route == "activityhard" || route == "activitysaved") 7 else 5)
            LaunchedEffect(route) {
                listOf("Strength Training", "Outdoor Walk", "Indoor Walk", "Cooldown", "Mixed Cardio").forEachIndexed { i, type ->
                    model.log.save(draft.copy(id = "recent:$i", type = type, title = type, start = draft.start.minusSeconds((i+1)*86400L)))
                }
                if (route == "activitysaved") model.log.save(draft)
                ready = true
            }
            if (ready) ManualActivitySheet(onDismiss = close, preview = true, date = date, zone = zone,
                selectedId = if (route == "activitysaved") draft.id else "",
                start = ActivityStart(if (selected) draft.type else null, edit, draft,
                    if (route.startsWith("activityenergy")) ActivityAmount.ENERGY else null,
                    previewSavedAt = if (route == "activitysaved") draft.end.plusSeconds(60).toEpochMilli() else null))
        }
    }
}

private fun activityFixture(date: LocalDate, zone: ZoneId): DayMetrics {
    val start = date.atTime(8, 22).atZone(zone).toInstant()
    val end = start.plusSeconds(2717)
    val laps = listOf(0L, 933L, 1707L, 2500L, 2717L).zipWithNext().mapIndexed { i, (from, to) ->
        WorkoutLap(start.plusSeconds(from), start.plusSeconds(to), if (i < 3) 1000.0 else 220.0)
    }
    val workout = Workout(start, end, "Walking", "Indoor Walk", distanceM = 3220.0, totalKcal = 294.0, laps = laps)
    val pulse = List(272) { i -> HrSample(start.plusSeconds(i * 10L), 128 + (sin(i * .2) * 12).toInt() + i % 7 - 3) } +
        List(13) { i -> HrSample(end.plusSeconds(i * 10L), 134 - i * 2) }
    val raw = RawHealthData(zone, pulse, emptyList(), emptyList(), emptyList(), listOf(workout), emptyList(), emptyList(), emptyMap())
    return Scoring.buildDays(raw, UserSettings(maxHrOverride = 192), date, 1).single()
}

@Composable
private fun SummaryFixture(route: String, today: LocalDate, zone: ZoneId, close: () -> Unit) {
    val cardio = remember(today) {
        val sessions = (0..59).filter { it % 4 != 1 }.map { index ->
            val at = today.minusDays(index.toLong()).atTime(8,22).atZone(zone).toInstant()
            val run = index % 3 == 1
            CardioSession("review-$index", CardioSource.HEALTH_CONNECT, if (run) CardioType.RUN else CardioType.WALK,
                if (run) "Outdoor run" else "Indoor walk", at, at.plusSeconds(1200L + index % 5 * 242L),
                1100.0 + (index % 4) * 335.0, if (run) 70.0 else null, emptyList(), emptyList())
        }
        CardioState(sessions = sessions, loaded = true)
    }
    val lifts = remember(today) { (0..60 step 5).map {
        val time = today.minusDays(it.toLong()).atTime(19, 40).atZone(zone).toInstant()
        StrengthSession(it.toLong(), "Strength training", time, time.plusSeconds(3000L), null, emptyList())
    } }
    if (route == "summaryhome") {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Fitness", style = headingStyle(27.sp), color = Palette.textPrimary)
            Text("Last 30 days", color = Palette.textSecondary)
            Spacer(Modifier.height(12.dp))
            val days = remember(today, zone) {
                val sample = activityFixture(today, zone)
                List(30) { index ->
                    val date = today.minusDays(29L - index)
                    // Keep sessions anchored to the correct date. Missing strain remains a gap.
                    val workouts = cardio.sessions.filter { it.start.atZone(zone).toLocalDate() == date }
                    sample.copy(date = date, strain = if (index == 8) null else
                        8.2 + 3.8 * sin(index * .8) + (index * 3 % 7) * .67,
                        workouts = workouts.map { sample.workouts.first().copy(start = it.start, end = it.end) },
                        hrSamples = emptyList(), steps = null, activeKcal = null, peakHr = null)
                }
            }
            TrainingOverview(lifts, cardio, emptyList(), close, true, days) { close() }
        }
    } else {
        val rows = remember(today) { summaryRows(lifts, cardio.sessions, emptyList(), zone) }
        ActivitySummarySheet(rows, today, close, { close() }, preview = true,
            initial = if (route == "summarydistance") SummaryMetric.DISTANCE else SummaryMetric.TIME,
            filter = when (route) {
                "summaryfilter" -> SummaryMetric.TIME
                "summarypicked" -> SummaryMetric.DISTANCE
                else -> null
            },
            startAtList = route == "summarylist")
    }
}

@Composable
private fun PeriodFixture(route: String, date: LocalDate, zone: ZoneId, close: () -> Unit) {
    val earlier = date.minusMonths(1).withDayOfMonth(19)
    val span = if (route == "periodmonth") HistorySpan.M1 else HistorySpan.Y1
    val start = PeriodStart(HistoryPeriod(if (route == "periodsaved") earlier else date, span),
        month = when (route) {
            "periodpicker" -> YearMonth.from(date)
            "periodprior", "periodpicked" -> YearMonth.from(earlier)
            else -> null
        }, choice = if (route == "periodpicked") earlier else null)
    val days = remember(date) {
        val sample = activityFixture(date, zone)
        List(450) { i ->
            sample.copy(date = date.minusDays(449L-i), strain = 6.0 + 3.0 * sin(i * 1.8) + (i%9)*.63,
                avgHr = 61 + i%15, hrSamples = emptyList())
        }
    }
    CompositionLocalProvider(LocalPeriodStart provides start) {
        MetricDetailSheet("Strain score", onDismiss = close) {
            MetricHistory(categoryReadings.getValue(Detail.STRAIN), days, date, card = false)
        }
    }
}
