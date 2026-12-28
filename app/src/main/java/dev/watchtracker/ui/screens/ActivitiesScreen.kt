package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.ui.workout.ActivityLogCard
import dev.watchtracker.ui.workout.manualActivityModel

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.contracts.ExerciseRouteRequestContract
import dev.watchtracker.UiState
import dev.watchtracker.data.workout.CardioRepository
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RouteStatus
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.domain.workout.HrPoint
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.CardioDetail
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** Which activity to open when the Activities screen appears (a tapped row on Home). */
object ActivitySelection {
    var pending by mutableStateOf<Instant?>(null)
}

/**
 * Every activity on a day, full screen: type, duration, strain, heart rate, calories, distance
 * and a small heart-rate trace each. Swipe sideways or use the arrows for other days; tap one
 * to open it with its map (when the watch shared a route) and heart-rate detail.
 */
@Composable
internal fun ActivitiesScreen(
    state: UiState,
    day: DayMetrics,
    zone: ZoneId,
    onBack: () -> Unit,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onOpenCalendar: () -> Unit,
    onOpenSleep: () -> Unit = {},
) {
    val titles = localActivityTitles()
    val subject = state.account?.sub
    val manual by manualActivityModel().log.entries.collectAsStateWithLifecycle()
    val local = remember(manual, day.date, zone) { manual.filter { it.start.atZone(zone).toLocalDate() == day.date } }
    var open by remember(day.date, subject) { mutableStateOf<CardioSession?>(null) }
    var selected by remember(day.date, subject) { mutableStateOf<WorkoutSummary?>(null) }
    // A row tapped on Home opens straight into that activity.
    LaunchedEffect(day.date, ActivitySelection.pending) {
        val start = ActivitySelection.pending ?: return@LaunchedEffect
        ActivitySelection.pending = null
        day.workouts.firstOrNull { it.start == start }?.let { selected = it }
    }
    val routeConsent = rememberLauncherForActivityResult(ExerciseRouteRequestContract()) { result ->
        val current = open ?: return@rememberLauncherForActivityResult
        if (result != null) open = current.copy(route = CardioRepository.toPoints(result), routeNeedsConsent = false)
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(onPrev, onNext) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        if (dx > 120f) onPrev?.invoke() else if (dx < -120f) onNext?.invoke()
                    },
                ) { _, drag -> dx += drag }
            },
    ) {
        DetailScaffold("Activities", day.date, onBack, onPrev, onNext, onOpenCalendar = onOpenCalendar) {
            val sleep = day.sleep
            item(key = "manual") { ActivityLogCard(local, date = day.date, zone = zone) }
            if (day.workouts.isEmpty() && sleep == null && local.isEmpty()) {
                item {
                    EmptyActivities(if (day.date == LocalDate.now(zone)) "Nothing logged yet today" else "Nothing logged this day")
                }
            }
            // Sleep is part of the day too: it leads the list, as on Home.
            if (sleep != null) item(key = "sleep") { SleepActivityCard(sleep, zone, onOpenSleep) }
            day.workouts.forEachIndexed { index, w ->
                item(key = "w${w.start.epochSecond}:$index") {
                    val key = remember(subject, w) { w.titleKey(subject) }
                    LaunchedEffect(key) { titles.load(key) }
                    ActivityCard(titles[key]?.let { w.copy(title = it) } ?: w, day, zone) { selected = w }
                }
            }
        }
        selected?.let { workout ->
            val samples = remember(state.days, workout, zone) {
                val first = workout.start.atZone(zone).toLocalDate()
                val last = workout.end.plusSeconds(120).atZone(zone).toLocalDate()
                state.days.filter { it.date in first..last }.flatMap { it.hrSamples }.ifEmpty { day.hrSamples }
            }
            val session = remember(workout, samples) { workout.toCardio(samples) }
            val key = remember(subject, workout) { workout.titleKey(subject) }
            LaunchedEffect(key) { titles.load(key) }
            val named = titles[key]?.let { session.copy(title = it) } ?: session
            val nearby = remember(state.days, workout, zone, day) {
                val first = workout.end.atZone(zone).toLocalDate()
                val last = workout.end.plusSeconds(120).atZone(zone).toLocalDate()
                state.days.filter { it.date in first..last }.flatMap { it.workouts }.ifEmpty { day.workouts }
            }
            ActivityHighlights(workout, named, day, samples, state.settings.maxHr, zone, onTitle = { titles.save(key, it) },
                subject = subject, nearby = nearby,
                close = { selected = null }, more = { selected = null; open = named })
        }
        open?.let { session ->
            CardioDetail(
                session = session,
                zoneScale = day.heartZones ?: state.settings.heartZones,
                onBack = { open = null },
                onLoadDetail = {},
                onRequestRoute = { s -> CardioRepository.healthConnectId(s.id)?.let(routeConsent::launch) },
            )
        }
    }
}

@Composable
private fun EmptyActivities(text: String) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(18.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text("Walks and workouts from your watch land here.", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One activity: icon, name and time, a row of stats, and its heart-rate trace. */
@Composable
private fun ActivityCard(w: WorkoutSummary, day: DayMetrics, zone: ZoneId, onClick: () -> Unit) {
    val style = activityStyle(w.title ?: w.type)
    val shape = RoundedCornerShape(20.dp)
    val hr = remember(w, day.hrSamples) { day.hrSamples.filter { it.time >= w.start && it.time <= w.end } }
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(style.color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(style.icon, null, tint = style.color, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.title ?: w.type, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${w.start.formatCompact(zone)} to ${w.end.formatCompact(zone)} · ${w.duration.formatHm()}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
            w.strain?.let { Text(it.oneDecimal(), style = MaterialTheme.typography.titleLarge, color = Palette.strain) }
        }
        val distance = dev.watchtracker.ui.workout.distanceUnit()
        val stats = buildList {
            w.avgHr?.let { add("Avg HR" to "$it bpm") }
            w.maxHr?.let { add("Max HR" to "$it bpm") }
            w.source?.totalKcal?.let { add("Calories" to "${it.roundToInt()} kcal") }
            w.source?.distanceM?.takeIf { it > 0 }?.let { add("Distance" to distance.formatKm(it / 1000)) }
        }
        if (stats.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            val columns = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 1 else 2
            stats.chunked(columns).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (label, value) ->
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                            Text(value, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        }
                    }
                }
            }
        }
        if (hr.size >= 2) {
            Spacer(Modifier.height(10.dp))
            HrTrace(hr, w.start, w.end, style.color)
        }
    }
}

/** A small heart-rate line for one session, no axes. */
@Composable
private fun HrTrace(samples: List<HrSample>, from: Instant, to: Instant, color: androidx.compose.ui.graphics.Color) {
    Spacer(Modifier.fillMaxWidth().height(36.dp).drawWithCache {
        if (samples.isEmpty()) return@drawWithCache onDrawBehind {}
        val lo = samples.minOf { it.bpm } - 4
        val hi = samples.maxOf { it.bpm } + 4
        val span = (to.epochSecond - from.epochSecond).coerceAtLeast(1).toFloat()
        val range = (hi - lo).toFloat()
        val path = Path().apply {
            samples.forEachIndexed { i, sample ->
                val x = (sample.time.epochSecond - from.epochSecond) / span * size.width
                val y = size.height - (sample.bpm - lo).toFloat() / range * size.height
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            drawPath(path, color, style = stroke)
        }
    })
}

/** The session as the Workouts tab's cardio detail understands it, with this day's heart rate. */
internal fun WorkoutSummary.toCardio(samples: List<HrSample>): CardioSession {
    val w = source
    return CardioSession(
        id = w?.id?.takeIf { it.isNotBlank() }?.let { "hc:$it" } ?: "day:${start.epochSecond}",
        source = CardioSource.HEALTH_CONNECT,
        type = cardioTypeOf(type).takeUnless { it == CardioType.OTHER } ?: cardioTypeOf(title.orEmpty()),
        title = title ?: type,
        start = start,
        end = end,
        distanceM = w?.distanceM,
        elevationGainM = w?.elevationM,
        route = w?.route.orEmpty().map { dev.watchtracker.domain.workout.RoutePoint(it.time, it.latitude, it.longitude, it.altitudeM) },
        heartRate = samples.filter { it.time >= start && it.time < end && it.bpm > 0 }.sortedBy { it.time }.map { HrPoint(it.time, it.bpm) },
        summaryAvgHr = avgHr,
        calories = w?.totalKcal,
        routeNeedsConsent = w?.routeStatus == RouteStatus.CONSENT_REQUIRED,
    )
}

private fun cardioTypeOf(type: String): CardioType = when {
    type.contains("Walk", ignoreCase = true) -> CardioType.WALK
    type.contains("Run", ignoreCase = true) -> CardioType.RUN
    type.contains("Hik", ignoreCase = true) -> CardioType.HIKE
    type.contains("Cycl", ignoreCase = true) || type.contains("Bik", ignoreCase = true) -> CardioType.RIDE
    type.contains("Swim", ignoreCase = true) -> CardioType.SWIM
    type.contains("Row", ignoreCase = true) -> CardioType.ROW
    else -> CardioType.OTHER
}
