package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.food.FoodTargets
import dev.watchtracker.ui.food.sampleLoggedMeal
import dev.watchtracker.ui.food.Macro
import dev.watchtracker.domain.ManualSleepKind
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.cycle.CycleData
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.PeriodSpan
import dev.watchtracker.ui.cycle.CycleUiState
import dev.watchtracker.ui.workout.LocalManualActivityPreview
import java.time.LocalDate
import java.time.ZoneId

private const val HOME_WALK_HOUR = 13

/** Seed the real editor, timeline and status sheets without reading or saving device preferences. */
@Composable
internal fun HomeLayoutReview(sample: UiState, route: String, close: () -> Unit) {
    val today = LocalDate.now()
    val zone = sample.raw?.zone ?: ZoneId.systemDefault()
    if (route.startsWith("homeweather")) {
        val weather = remember(route, today, zone) {
            weatherReviewData(route, today.atTime(HOME_WALK_HOUR, 0).atZone(zone).toInstant())
        }
        CompositionLocalProvider(LocalWeatherReview provides weather) {
            HomeLayoutReview(sample, "homewalk", close)
        }
        return
    }
    if (route.startsWith("keep")) {
        val changed = route == "keepchanged" || route == "keepselected"
        val period = when {
            changed -> StatusDuration.CUSTOM
            route == "keepstatus" -> StatusDuration.UNLIMITED
            else -> StatusDuration.WEEK
        }
        ActivityStatusSheet(ActivitySchedule(ActivityStatus.SICK,
            if (changed) today.plusDays(10) else period.end(today), period), today,
            showPeriod = true, showCalendar = route == "keepcustom" || route == "keepchanged",
            onSave = { close() }, onDismiss = close)
        return
    }
    val planHour = when (route) {
        "homemorning" -> 9
        "homewalk", "homefree", "homeweek" -> HOME_WALK_HOUR
        "homeevening" -> 19
        else -> null
    }
    val cyclePreview = route in setOf("homecycle", "homecyclelogged", "homeflowtimeline")
    val foodPreview = route in setOf("homefoodlogged", "homefoodsummary")
    val checkIn = route in setOf("homenightsync", "homenightcomplete", "homenightempty", "homenightfailed", "homenightanswered")
    val beta = remember(route) {
        if (route in setOf("homebeta", "homebetaplan", "homebetadismissed")) {
            HomeBetaPreview(mutableStateOf(route == "homebetadismissed"), showPlan = route == "homebetaplan")
        } else null
    }
    val noReadings = beta != null || route == "homeempty" || foodPreview || route == "homenightsync" || route == "homenightempty"
    val recordPreview = foodPreview || route in setOf("homerecord", "homepressure", "homerecordsdone", "homerecordready")
    val date = if ((beta != null || checkIn || planHour != null || recordPreview || cyclePreview || route == "homeshareprompt") &&
        sample.days.any { it.date == today }) today else sample.selectedDate
    val state = remember(sample, route) {
        val raw = sample.raw
        val nap = date.atTime(16, 20).atZone(zone).toInstant()
        val days = sample.days.map { day -> when {
            day.date != date && beta == null -> day
            planHour != null -> day.copy(
                steps = if (route == "homeweek") 8200 else 4100,
                workouts = emptyList(),
            )
            noReadings -> day.copy(strain = null, recovery = null, sleep = null, stress = null,
                spo2 = null, respiratoryRate = null, restingHr = null, hrv = null, steps = null,
                peakHr = null, avgHr = null, recoveryDetail = null, samsungEnergyScore = null, samsungSleepScore = null,
                workouts = emptyList(), hrSamples = emptyList(), activeKcal = null, skinTempDeltaC = null,
                distanceM = if (beta == null) day.distanceM else null, totalKcal = if (beta == null) day.totalKcal else null)
            route == "homerecordready" -> day.copy(workouts = emptyList())
            route == "homeshareprompt" -> {
                val end = java.time.Instant.now()
                day.copy(workouts = listOf(WorkoutSummary(end.minusSeconds(1800), end, "Walking",
                    "Indoor walk", null, null, null)))
            }
            route == "homeflowtimeline" -> {
                val end = date.atTime(12, 12).atZone(zone).toInstant()
                day.copy(workouts = listOf(WorkoutSummary(end.minusSeconds(1800), end, "Walking",
                    "Indoor walk", null, null, null)) + day.workouts)
            }
            else -> day.copy(skinTempDeltaC = .2)
        } }
        sample.copy(days = days, selectedDate = date, account = null,
            refreshing = route == "homenightsync", syncFailed = route == "homenightfailed",
            lastUpdated = if (checkIn && noReadings) null else sample.lastUpdated,
            energy = if (noReadings) null else sample.energy,
            ai = if (planHour == null) sample.ai else sample.ai.copy(consent = true, configured = true,
                buddies = dev.watchtracker.domain.buddy.Buddies.builtIns),
            goals = if (planHour == null) sample.goals else listOf(dev.watchtracker.domain.Goal(
                "steps", "Step goal", dev.watchtracker.domain.GoalMetric.STEPS, 8000.0, "", today.minusWeeks(2))),
            settings = if (planHour == null) sample.settings else sample.settings.copy(bedtime = java.time.LocalTime.of(22, 30)),
            profile = sample.profile.copy(sex = dev.watchtracker.domain.Sex.FEMALE, trackCycle = cyclePreview),
            raw = if (beta != null) null else raw?.copy(
            activity = if (noReadings) raw.activity - date else raw.activity,
            bloodGlucose = if (noReadings) emptyList() else raw.bloodGlucose,
            bloodPressure = if (recordPreview) emptyList() else raw.bloodPressure,
            sleep = if (noReadings) raw.sleep.filterNot { it.end.atZone(zone).toLocalDate() == date }
            else raw.sleep + SleepSession(nap, nap.plusSeconds(1200), emptyList(), ManualSleepKind.NAP)))
    }
    val food = remember(date, route) {
        if (beta != null || checkIn || route == "homeempty") emptyList()
        else if (foodPreview) sampleLoggedMeal(date.atTime(12, 0).atZone(zone).toInstant())
        else listOf(
            FoodEntry(time = date.atTime(19, 0).atZone(zone).toInstant(), meal = Meal.DINNER, name = "Pasta", kcal = 531.0, carbs = 73.0, fat = 18.0, protein = 19.0),
            FoodEntry(time = date.atTime(12, 0).atZone(zone).toInstant(), meal = Meal.LUNCH, name = "Avocado toast", kcal = 310.0, carbs = 38.0, fat = 12.0, protein = 10.0),
        )
    }
    var editing by remember(route) { mutableStateOf(route in setOf("homeorder", "homecards", "homegallery", "homecardio", "homeadded")) }
    val layout = remember(route) {
        val shown = when (route) {
            "homecards" -> listOf(TodayCard.HEALTH)
            "homegallery", "homecardio" -> listOf(TodayCard.OVERVIEW, TodayCard.STRESS, TodayCard.FOOD,
                TodayCard.ACTIVITY, TodayCard.SHORTCUTS, TodayCard.DASHBOARD, TodayCard.SCHEDULE)
            "homeadded" -> listOf(TodayCard.HEALTH, TodayCard.TRAINING)
            "homevitals", "homecycle", "homecyclelogged", "homeflowtimeline" -> listOf(TodayCard.HEALTH, TodayCard.ACTIVITY)
            "homefoodsummary" -> listOf(TodayCard.FOOD, TodayCard.HEALTH, TodayCard.ACTIVITY)
            "hometimeline" -> listOf(TodayCard.ACTIVITY)
            else -> listOf(TodayCard.OVERVIEW, TodayCard.STRESS, TodayCard.FOOD, TodayCard.HEALTH, TodayCard.ACTIVITY)
        }
        val rest = TodayCard.entries - shown.toSet()
        mutableStateOf(TodayLayout(shown + rest, rest.toSet()))
    }
    val recordStore = remember(route) {
        if (recordPreview) dev.watchtracker.data.records.HealthRecordStore.preview().apply {
            if (route == "homerecordready") repeat(2) { i ->
                add(dev.watchtracker.data.records.LabReport(date = today, lab = "Sample document ${i + 1}",
                    markers = emptyList(), kind = dev.watchtracker.data.records.RecordKind.OTHER,
                    summary = "Sample document reviewed on this phone.", pages = 1))
            }
            if (route == "homerecord") add(dev.watchtracker.data.records.LabReport(date = today, lab = "Sample panel",
                markers = listOf(dev.watchtracker.data.records.LabMarker("Albumin", 4.1, "g/dL", null, null, "Liver"))))
        } else null
    }
    val pressureStore = remember(route) {
        if (recordPreview) dev.watchtracker.data.ManualPressureStore(null).apply {
            if (route == "homerecordsdone") replace(null, dev.watchtracker.domain.BloodPressure(java.time.Instant.now(), 118.0, 76.0))
        } else null
    }
    val cycle = remember(route) {
        if (cyclePreview) {
            val log = when (route) {
                "homecyclelogged" -> CycleLog(periods = listOf(
                    PeriodSpan(today.minusDays(34), today.minusDays(30)),
                    PeriodSpan(today.minusDays(6), today.minusDays(2))))
                "homeflowtimeline" -> CycleLog(periods = listOf(
                    PeriodSpan(today.minusDays(29), today.minusDays(25)), PeriodSpan(today.minusDays(1), null)),
                    days = mapOf(today to DayLog(today, flow = Flow.MEDIUM)))
                else -> CycleLog()
            }
            val data = CycleData().with(log)
            CycleUiState(loading = false, data = data, log = log, outlook = CycleMath.outlook(data, today))
        } else null
    }
    val calendar = remember(route, today, zone) {
        planHour?.let { hour ->
            fun at(h: Int) = today.atTime(h, 0).atZone(zone).toInstant()
            CalendarSample(clock = java.time.Clock.fixed(at(hour), zone),
                selected = if (route == "homefree") setOf("sample") else emptySet(),
                busy = listOf(dev.watchtracker.data.calendar.BusyTime(at(13), at(15)),
                    dev.watchtracker.data.calendar.BusyTime(at(16), at(19))))
        }
    }
    CompositionLocalProvider(LocalCalendarSample provides calendar,
        LocalHomeBetaPreview provides beta,
        dev.watchtracker.ui.cycle.LocalCycleCardPreview provides cycle,
        LocalTodayPreview provides layout, LocalTimelineSample provides food,
        LocalHomeFoodTargets provides FoodTargets(mapOf(Macro.PROTEIN to 80, Macro.CARBS to 200, Macro.FAT to 65)),
        LocalLabPreview provides recordStore, LocalPressureLog provides pressureStore,
        LocalManualActivityPreview provides true) {
        AtomIntelligencePreview {
            if (editing) TodayEditor(state, layout.value, { layout.value = it }, { if (route == "homeorder") editing = false else close() },
                startInGallery = route == "homegallery" || route == "homecardio",
                startWith = TodayCard.TRAINING.takeIf { route == "homecardio" })
            else {
                var showCheckIn by remember(route) { mutableStateOf(checkIn) }
                HomeScreen(state, {}, {}, { close() }, {}, {}, {}, { _, _ -> }, {}, 8.dp,
                    checkInDate = date.takeIf { showCheckIn })
                if (showCheckIn) FirstNightSheet(date, state, {}, { showCheckIn = false },
                    sample = if (route == "homenightanswered") mapOf(
                        dev.watchtracker.domain.Behavior.DEVICE_IN_BED to true,
                        dev.watchtracker.domain.Behavior.LATE_MEAL to false,
                    ) else emptyMap())
                if (route == "homefoodlogged") {
                    var visible by remember { mutableStateOf(true) }
                    if (visible) FoodLoggedBanner { visible = false }
                }
                if (route == "homecategories") state.selectedDay?.let { day ->
                    CategorySheet(state, day, close, { close() }, close, close)
                }
            }
        }
    }
}
