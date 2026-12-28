package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HeartZones
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.domain.Workout
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin

private fun fitnessStrength(day: LocalDate, zone: ZoneId): List<StrengthSession> = List(6) { i ->
    val start = day.minusDays(i * 4L).atTime(9, 0).atZone(zone).toInstant()
    val ids = listOf("arm_circles", "back_squat", "dumbbell_bench_press", "one_arm_dumbbell_row",
        "ab_crunch_machine", "arnold_press", "dumbbell_curl")
    val sets = ids.flatMapIndexed { position, id ->
        val weight = listOf(0.0, 65.0, 24.0, 30.0, 22.0, 14.0, 10.0)[position]
        List(if (position == 0) 2 else 3) { set ->
            LoggedSet(id, set, (weight - i).coerceAtLeast(0.0), 10, null, position == 0 && set == 0, true, position = position)
        }
    }
    StrengthSession(i.toLong(), "Full Body Workout", start, start.plusSeconds(2700), 1L, sets)
}

private fun fitnessCardio(day: LocalDate, zone: ZoneId, single: Boolean): CardioState {
    val sessions = List(18) { i ->
        val type = listOf(CardioType.WALK, CardioType.RUN, CardioType.RIDE)[i % 3]
        val start = day.minusDays(i * 2L).atTime(15, 0).atZone(zone).toInstant()
        val minutes = 25 + i % 12
        val pulse = List(minutes) { j -> HrPoint(start.plusSeconds(j * 60L), 111 + (i % 3) * 23 + (sin(j * .6) * 12).toInt()) }
        CardioSession("fixture:$i", CardioSource.HEALTH_CONNECT, type, type.label, start,
            start.plusSeconds(minutes * 60L), null, null, emptyList(), pulse)
    }
    val vo2 = List(if (single) 1 else 20) { i ->
        day.minusDays(i * 7L).atTime(7, 30).atZone(zone).toInstant() to (if (single) 48.7 else 29.9 - i * .13 + sin(i * .85))
    }
    return CardioState(sessions, loaded = true, vo2 = vo2)
}

/** Post-exercise samples belong to the day, outside the workout's own pulse series. */
private fun fitnessDays(day: LocalDate, zone: ZoneId, sessions: List<CardioSession>): List<DayMetrics> {
    val raw = RawHealthData(
        zone = zone,
        heartRate = buildList {
            for (i in 1L..35L) {
                val morning = day.minusDays(i).atTime(8, 0).atZone(zone).toInstant()
                repeat(72) { add(HrSample(morning.plusSeconds(it * 300L), 68 + it % 8)) }
            }
            sessions.forEachIndexed { index, session ->
                session.heartRate.forEach { add(HrSample(it.time, it.bpm)) }
                val last = session.heartRate.last().bpm
                add(HrSample(session.end, last))
                if (index % 4 != 3) add(HrSample(session.end.plusSeconds(60), last - 14 - (index * 7 % 17)))
                add(HrSample(session.end.plusSeconds(120), last - 32))
            }
        },
        workouts = sessions.map { Workout(it.start, it.end, it.type.label, it.title) },
        restingHr = emptyList(), hrv = emptyList(), sleep = emptyList(), spo2 = emptyList(),
        respiratoryRate = emptyList(), activity = emptyMap(),
    )
    return Scoring.buildDays(raw, UserSettings(maxHrOverride = 190), day, 36)
}

@Composable
internal fun FitnessReview(route: String, close: () -> Unit) {
    if (route == "historyworkouts" || route == "historylifts" || route == "historypreview") {
        StrengthHistoryReview(route, close)
        return
    }
    val zone = ZoneId.systemDefault()
    val day = LocalDate.now(zone)
    val strength = remember(day) { fitnessStrength(day, zone) }
    val cardio = remember(day, route) {
        val lastSession = if (route == "fitnesscardio") day.minusDays(1) else day
        val data = fitnessCardio(lastSession, zone, route == "vo2single" || route == "vo2singlerange")
        if (route == "vo2flat") data.copy(vo2 = data.vo2.map { it.first to 42.0 }) else data
    }
    if (route in setOf("vo2reference", "vo2referenceempty", "vo2referencemen")) {
        OxygenRangesSheet(dailyReadings(cardio.vo2, zone), estimated = false, startOnReference = true,
            initialAge = when (route) {
                "vo2reference" -> TreadmillAgeBand.THIRTIES
                "vo2referencemen" -> TreadmillAgeBand.EIGHTIES
                else -> null
            },
            initialSex = when (route) {
                "vo2reference" -> ReferenceSex.WOMEN
                "vo2referencemen" -> ReferenceSex.MEN
                else -> null
            }, close = close)
        return
    }
    if (route == "muscles" || route == "musclesempty") {
        // Without sets: only walks and an unlabelled workout, the way a watch reports them.
        val watch = remember(cardio) { cardio.sessions.mapIndexed { i, it -> it.copy(type = if (i % 3 == 0) dev.watchtracker.domain.workout.CardioType.OTHER else dev.watchtracker.domain.workout.CardioType.WALK) } }
        MuscleGroupsScreen(if (route == "muscles") strength else emptyList(), watch, close) {}
        return
    }
    if (route == "cardiodetail") {
        val session = remember(cardio) { cardio.sessions.first().let { it.copy(title = it.type.label, distanceM = 950.0, calories = 89.0,
            heartRate = List(140) { i -> HrPoint(it.start.plusSeconds(i * 10L), 100 + i * 5 / 8 - (i % 7)) }) } }
        CardioDetail(session, HeartZones.maximum(190), close, {}, {})
        return
    }
    if (route == "cardiopage" || route == "progresspage") {
        val filled = remember(cardio) { cardio.copy(sessions = cardio.sessions.mapIndexed { i, it -> it.copy(distanceM = 1800.0 + (i * 37 % 11) * 420.0) }) }
        val days by produceState(emptyList<DayMetrics>(), day, zone, filled) {
            value = withContext(Dispatchers.Default) { fitnessDays(day, zone, filled.sessions) }
        }
        val scale = HeartZones.maximum(190)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (route == "cardiopage") cardioTab(filled, days, false, true, null, scale, { close() }, close, close, close)
            else progressTab(strength, null, filled, scale, close, { close() }, { close() })
        }
        return
    }
    var exercise by remember(route) { mutableStateOf("ab_crunch_machine".takeIf { route.startsWith("exercise") }) }
    exercise?.let { id ->
        ExerciseProgress(id, strength, emptyList(), { if (route.startsWith("exercise")) close() else exercise = null },
            startGuide = route == "exerciseguide")
        return
    }
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Fitness", close, "Last 30 days")
        when {
            route.startsWith("vo2") -> CardioFitnessCard(cardio, 190, when (route) {
                "vo2analysis" -> OxygenPanel.ANALYSIS
                "vo2guide" -> OxygenPanel.GUIDE
                "vo2range", "vo2flat", "vo2singlerange" -> OxygenPanel.RANGE
                else -> OxygenPanel.HISTORY
            })
            route.startsWith("prior") -> PreviousSets(requireNotNull(ExerciseLibrary.find("arm_circles")),
                strength.firstOrNull().takeIf { route == "priorsets" }, close)
            route == "fitnesscardio" -> {
                val days by produceState(emptyList<DayMetrics>(), day, zone, cardio) {
                    value = withContext(Dispatchers.Default) { fitnessDays(day, zone, cardio.sessions) }
                }
                Text("Cardio", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (days.isNotEmpty()) CardioOverview(cardio.sessions, days, HeartZones.maximum(190))
            }
            route.startsWith("focus") || route == "cardiofocus" -> {
                Text("Cardio", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                CardioFocus(cardio.sessions, dev.watchtracker.domain.HeartZones.maximum(190), when (route) {
                    "cardiofocus" -> FocusPanel.HISTORY
                    "focusfilter" -> FocusPanel.FILTER
                    "focuswalk" -> FocusPanel.WALK
                    "focusfiltered" -> FocusPanel.FILTERED
                    else -> null
                })
                CardioFitnessCard(cardio, 190)
            }
            else -> {
                Text("Strength", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                StrengthOverview(strength, { exercise = it },
                    initial = if (route == "fitnessfrequency") StrengthMeasure.FREQUENCY else StrengthMeasure.VOLUME,
                    showMenu = route == "fitnessmenu", showHistory = route == "strengthprogress")
            }
        }
    }
}
