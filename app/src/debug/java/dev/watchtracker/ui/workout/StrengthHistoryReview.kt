package dev.watchtracker.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.PrKind
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** Dates and sets are synthetic. Negative session IDs disable sharing and no delete callback is installed. */
@Composable
internal fun StrengthHistoryReview(route: String, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val sessions = remember(zone) {
        val exercises = ExerciseLibrary.builtIns.filter { it.measure == Measure.WEIGHT_REPS }.take(36)
        val names = listOf("Upper body", "Lower body", "Full body")
        List(48) { index ->
            val start = LocalDate.of(2026, 12, 21).minusDays(index * 4L).atTime(9, 0).atZone(zone).toInstant()
            val rows = (0..4).flatMap { slot ->
                val ex = exercises[(index * 5 + slot) % exercises.size]
                List(3) { set ->
                    LoggedSet(ex.id, set, 20.0 + (47 - index) / 2 + slot, 8 + set, position = slot,
                        type = if (slot == 2 && set == 2) SetType.DROP else SetType.NORMAL)
                }
            }
            StrengthSession(-1L - index, names[index % 3], start, start.plusSeconds(2700), null, rows)
        }
    }
    val records = remember(sessions) {
        sessions.take(5).map { session ->
            val set = session.sets.first()
            PersonalRecord(set.exerciseId, PrKind.HEAVIEST, set.weightKg, null, session.id, session.start)
        }
    }
    val lifts = remember(sessions, records, zone) { summarizeLifts(sessions, records, zone) }
    val scroll = rememberLazyListState()
    var archive by rememberSaveable { mutableStateOf(when (route) {
        "historyworkouts" -> StrengthHistoryPage.WORKOUTS
        "historylifts" -> StrengthHistoryPage.LIFTS
        else -> null
    }) }
    var session by rememberSaveable { mutableStateOf<Long?>(null) }
    var exercise by rememberSaveable { mutableStateOf<String?>(null) }
    archive?.let { page ->
        StrengthHistoryScreen(page, sessions, records, lifts, close = {
            if (route == "historypreview") archive = null else close()
        })
        return
    }
    exercise?.let {
        ExerciseProgress(it, sessions, records, { exercise = null })
        return
    }
    sessions.firstOrNull { it.id == session }?.let {
        SessionDetail(it, records, { session = null }, { id -> exercise = id })
        return
    }
    BackHandler(onBack = close)
    LazyColumn(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding(), state = scroll,
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader("Fitness", close) }
        workoutPreview(sessions, { session = it.id }, { archive = StrengthHistoryPage.WORKOUTS })
        liftPreview(lifts, { exercise = it }, { archive = StrengthHistoryPage.LIFTS })
    }
}
