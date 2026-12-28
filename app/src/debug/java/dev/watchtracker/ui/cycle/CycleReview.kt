package dev.watchtracker.ui.cycle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.cycle.CycleTrends
import dev.watchtracker.domain.cycle.Contraceptive
import dev.watchtracker.domain.cycle.DeviationMetric
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.watchtracker.data.cycle.CycleLogCodec
import dev.watchtracker.domain.cycle.CycleData
import dev.watchtracker.domain.cycle.CycleEntry
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Mood
import dev.watchtracker.domain.cycle.PeriodSpan
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.LocalTime

/** Debug-only fixtures. No ViewModel, files, Health Connect, or assistant requests. */
@Composable
fun CycleReview(route: String, onDismiss: () -> Unit) {
    val today = remember { LocalDate.now() }
    var log by remember(route) {
        val sample = listOf(
            DayLog(today).withEntries(buildList {
                if (route != "home-period") add(CycleEntry(LocalTime.of(12, 0),
                    flow = if (route == "home-flow") Flow.LIGHT else Flow.MEDIUM))
                if (route !in setOf("logs-before", "home-period"))
                    add(CycleEntry(LocalTime.of(14, 45), symptoms = setOf(Symptom.SPOTTING)))
                if (route == "home-flow") add(CycleEntry(LocalTime.of(14, 45), flow = Flow.MEDIUM))
            }),
            DayLog(today.minusDays(1), Flow.LIGHT, setOf(Symptom.CRAVINGS), Mood.CALM),
            DayLog(today.minusDays(3), symptoms = setOf(Symptom.HEADACHE), note = "After lunch"),
            DayLog(today.minusDays(28), Flow.HEAVY, setOf(Symptom.CRAVINGS, Symptom.BLOATING)),
        )
        mutableStateOf(CycleLog(
            periods = when (route) {
                "home-loading" -> listOf(PeriodSpan(today.minusDays(31), today.minusDays(26)))
                "home-follicular" -> listOf(PeriodSpan(today.minusDays(35), today.minusDays(31)),
                    PeriodSpan(today.minusDays(4), today.minusDays(1)))
                else -> listOf(PeriodSpan(today.minusDays(29), today.minusDays(25)), PeriodSpan(today.minusDays(1), null))
            },
            days = if (route == "home-loading" || route == "home-follicular") emptyMap()
                else sample.filterNot { it.isEmpty }.associateBy { it.date },
            methods = if (route == "home-pill") listOf(Contraceptive("Pill", today, null)) else emptyList(),
            setup = if (route == "home-loading") CycleSetup(cycleDays = 31) else CycleSetup(),
        ))
    }
    val data = remember(log) { CycleData().with(log) }
    val outlook = remember(data) { CycleMath.outlook(data, today) }
    var editing by remember(route) { mutableStateOf(if (route in listOf("logs", "logs-before", "logs-after", "flow", "symptoms")) today else null) }
    Box(Modifier.fillMaxSize().background(Palette.background))
    when (route) {
        "temperature", "temperature-detail" -> TemperatureReview(today, onDismiss, detail = route == "temperature-detail")
        "home-loading", "home-follicular", "home-period", "home-flow", "home-summary", "home-methods", "home-pill", "home-trends" -> {
            val state = remember(log) {
                val forecast = CycleMath.forecast(outlook)
                val bands = CycleTrends.timeline(data, outlook, forecast, today.minusDays(200), today.plusDays(60))
                val readings = if (route == "home-trends") sampleReadings(today) else emptyList()
                CycleUiState(loading = false, log = log, data = data, outlook = outlook, forecast = forecast,
                    bands = bands, methods = log.methods,
                    trends = DeviationMetric.entries.map { CycleTrends.series(it, readings, bands) })
            }
            val first = when (route) {
                "home-summary" -> 5
                "home-methods", "home-pill", "home-trends" -> 8
                else -> 0
            }
            val localInsights = remember(state) {
                state.bands.mapValues { (date, band) ->
                    if (route == "home-loading" && date == today) CycleInsightText(loading = true)
                    else CycleInsightText("${band.label} · Cycle overview",
                        if (outlook.periods.any { it.contains(date, today) }) "Period logged for this day."
                        else "Phase estimates use the dates in your log.")
                }
            }
            CycleDetail(state, localInsights, onDismiss, loadInsight = {},
                startPeriod = { log = CycleLogCodec.startPeriod(log, it, today) },
                endPeriod = { log = CycleLogCodec.endPeriod(log, it) },
                deletePeriod = { start -> log = log.copy(periods = log.periods.filterNot { it.start == start }) },
                saveDay = { day -> log = log.copy(days = if (day.isEmpty) log.days - day.date else log.days + (day.date to day)) },
                onConnect = {}, onConfigure = { setup, dates, _ -> log = CycleLogCodec.configure(log, setup, dates, today) },
                onMethods = { log = log.copy(methods = it) },
                listState = rememberLazyListState(initialFirstVisibleItemIndex = first))
        }
        "calendar" -> if (editing == null) CalendarSheet(outlook, CycleMath.forecast(outlook), today, log.days.keys,
            { if (it <= today) editing = it }, onDismiss)
        "history" -> CycleHistorySheet(log.days.values, editing != null, { editing = it }, onDismiss)
        "setup", "setup-privacy", "setup-connect", "setup-access", "setup-mode", "setup-length", "setup-period", "setup-past",
        "setup-past-previous", "setup-atom", "setup-atom-on", "setup-ready", "setup-complete" -> {
            val step = if (route == "setup-access") CycleSetupStep.CONNECT else CycleSetupStep.entries.firstOrNull { it.name.equals(route.substringAfter('-').substringBefore('-'), true) } ?: CycleSetupStep.START
            val draft = if (step > CycleSetupStep.MODE) CycleLog(setup = CycleSetup()) else CycleLog()
            CycleSetupSheet(
                CycleUiState(loading = false, log = draft, outlook = CycleMath.outlook(CycleData(), today), atomEnabled = true,
                    healthConnect = route == "setup-access", cycleConsent = route == "setup-atom-on"),
                onConnect = {},
                onSave = { setup, dates, _ ->
                    log = CycleLogCodec.configure(draft, setup, dates, today)
                },
                onComplete = { onDismiss() },
                initialStep = step,
                pastFocus = if (route == "setup-past-previous") today.minusMonths(1) else today,
                onDismiss = onDismiss,
            )
        }
        "contraception", "contraception-pill" -> ContraceptionSheet(emptyList(),
            onSave = { log = log.copy(methods = it) },
            initialMethod = if (route == "contraception-pill") "Pill" else "",
            onDismiss = onDismiss)
    }
    editing?.let { date ->
        LogSheet(date, outlook, log, log.days[date],
            onStart = { log = CycleLogCodec.startPeriod(log, it, today) },
            onEnd = { log = CycleLogCodec.endPeriod(log, it) },
            onRemove = { start -> log = log.copy(periods = log.periods.filterNot { it.start == start }) },
            onSave = { day -> log = log.copy(days = if (day.isEmpty) log.days - date else log.days + (date to day)) },
            initialEditor = route.takeIf { it == "flow" || it == "symptoms" },
        ) {
            if (route == "history" || route == "calendar") editing = null else onDismiss()
        }
    }
}

/** Synthetic inputs only. The production trend algorithm computes all baselines and deviations. */
internal fun sampleReadings(today: LocalDate): List<DayMetrics> = List(42) { i ->
    val variation = kotlin.math.sin(i * .44) + .32 * kotlin.math.cos(i * .86)
    DayMetrics(
        date = today.minusDays(41L - i), recovery = (76 + 8 * variation).toInt(), recoveryDetail = null,
        strain = null, zoneMinutes = List(5) { 0.0 }, sleep = null, restingHr = (60 - 3 * variation).toInt(),
        restingHrEstimated = false, hrv = 54 + variation * 6, respiratoryRate = null, spo2 = null,
        steps = null, activeKcal = null, avgHr = null, peakHr = null, hrSamples = emptyList(),
        workouts = emptyList(), skinTempDeltaC = kotlin.math.cos(i * .34) * .28,
    )
}
