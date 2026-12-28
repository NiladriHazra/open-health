package dev.watchtracker.ui.screens

import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import dev.watchtracker.ui.components.StatTiles
import dev.watchtracker.ui.components.Stat
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.UiState
import dev.watchtracker.domain.Coach
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HealthMonitor
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.Vital
import dev.watchtracker.domain.VitalStatus
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.IconChip
import dev.watchtracker.ui.components.MetricRow
import dev.watchtracker.ui.components.MetricSpecs
import dev.watchtracker.ui.components.MetricThemes
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.components.SquircleRing
import dev.watchtracker.ui.components.TrendLine
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.grouped
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
fun DetailScreen(
    detail: Detail,
    state: UiState,
    onBack: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onWeekly: (LocalDate, Boolean) -> Unit,
    onOpenCoach: () -> Unit,
    onBreathe: (BreathingMode) -> Unit,
    onOpenCalendar: () -> Unit,
    onEnsureDays: (Int) -> Unit = {},
    onSleepChanged: (() -> Unit)? = null,
) = androidx.compose.runtime.CompositionLocalProvider(dev.watchtracker.ui.components.LocalEnsureDays provides onEnsureDays) {
    DetailScreenBody(detail, state, onBack, onSelectDate, onWeekly, onOpenCoach, onBreathe, onOpenCalendar, onSleepChanged)
}

@Composable
private fun DetailScreenBody(
    opened: Detail,
    state: UiState,
    goBack: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onWeekly: (LocalDate, Boolean) -> Unit,
    onOpenCoach: () -> Unit,
    onBreathe: (BreathingMode) -> Unit,
    onOpenCalendar: () -> Unit,
    onSleepChanged: (() -> Unit)?,
) {
    val day = state.selectedDay ?: return
    // A detail opened from inside another (sleep from the activities list) returns to it.
    var inner by rememberSaveable(opened) { mutableStateOf<Detail?>(null) }
    // A day opened from the weekly report returns to the same week.
    var returnTo by rememberSaveable(opened) { mutableStateOf<LocalDate?>(null) }
    val detail = inner ?: opened
    val onBack: () -> Unit = if (inner != null) ({ returnTo?.let(onSelectDate); returnTo = null; inner = null }) else goBack
    val zone = ZoneId.systemDefault()
    val dates = remember(state.days) { state.days.map { it.date } }
    val index = remember(dates, day.date) { dates.indexOf(day.date) }
    val prev = dates.getOrNull(index - 1)?.let { { onSelectDate(it) } }
    val next = dates.getOrNull(index + 1)?.let { { onSelectDate(it) } }
    var showInfo by rememberSaveable(detail) { mutableStateOf(false) }
    val toggleInfo = { showInfo = true }
    var showNight by rememberSaveable(detail, day.date) { mutableStateOf(false) }
    if (showNight && day.sleep != null) {
        PrimarySleepSheet(day, state.days, zone, state.raw, state.settings) { showNight = false }
    }
    var reading by rememberSaveable(detail) { mutableStateOf<ScoreArticle?>(null) }
    if (reading != null) {
        HelpResources(HelpPage.SCORES, state.settings, reading, {}, { reading = null })
    }
    if (showInfo) {
        val description = when (detail) {
            Detail.RECOVERY -> "How recovery works" to RECOVERY_INFO
            Detail.STRAIN -> "How strain works" to STRAIN_INFO
            Detail.SLEEP -> "How sleep is scored" to SLEEP_INFO
            Detail.STRESS -> "How stress is measured" to STRESS_INFO
            Detail.HEALTH -> "About the health monitor" to HEALTH_INFO
            else -> null
        }
        description?.let { (title, body) ->
            MetricDetailSheet(title, onDismiss = { showInfo = false }) {
                Text(body, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                ScoreArticle.entries.firstOrNull { it.name == detail.name }?.let { article ->
                    TextButton(onClick = { showInfo = false; reading = article }) {
                        Text("Read more about ${article.label.lowercase()}", color = Palette.accent)
                    }
                }
            }
        }
    }
    var alarmOpen by rememberSaveable { mutableStateOf(false) }
    if (alarmOpen) dev.watchtracker.ui.alarm.SleepAlarmSheet(state.settings.bedtime, state.settings.sleepNeedHours) { alarmOpen = false }
    val week = remember(state.days, day.date) { state.days.filter { it.date in day.date.minusDays(6)..day.date } }
    val plan = state.ai.plans[day.date]?.plan
    val trends = rememberTrendRows(detail, state, day.date)
    var openTrend by rememberSaveable(detail, day.date) { mutableStateOf<String?>(null) }
    val addTrends: LazyListScope.() -> Unit = {
        trendCards(trends, state.days, day.date) { openTrend = it }
    }

    when (detail) {
        Detail.RECOVERY -> MetricOverview(detail, day, onBack, prev, next, toggleInfo, onOpenCalendar, plan?.recoveryInsight, plan?.strainTarget) {
            item(key = "recovery-insights", contentType = "recovery_insights") { RecoveryInsights(state, day.date) }
            day.sleep?.let { night ->
                typedMetricItem("recovery_timeline_header", "section_header") { SectionHeader("Timeline") }
                typedMetricItem("recovery_sleep_row", "sleep_activity_row") { SleepActivityRow(night, zone) { showNight = true } }
            }
            recoveryDetail(state, day, week, onSelectDate)
            addTrends()
        }
        Detail.STRAIN -> MetricOverview(detail, day, onBack, prev, next, toggleInfo, onOpenCalendar, plan?.strainInsight, plan?.strainTarget,
            energy = MetricSpecs.dailyEnergy(state.settings.calculations.caloriesDisplay)) {
            item(key = "strain_calibration", contentType = "strain_calibration") { StrainCalibration(day, plan?.strainTarget) }
            if (day.workouts.isNotEmpty()) {
                typedMetricItem("strain_timeline_header", "section_header") { SectionHeader("Timeline") }
                day.workouts.forEachIndexed { workoutIndex, workout ->
                    typedMetricItem("strain_workout_${workout.start.toEpochMilli()}_$workoutIndex", "workout_row") {
                        val name = workout.title?.takeIf { it.isNotBlank() } ?: workout.type
                        val style = dev.watchtracker.ui.components.activityStyle(name)
                        TodayActivityRow(Color(0xffff9400), style.icon, name,
                            "${workout.start.formatCompact(zone)} · ${workout.duration.formatHm()}",
                            workout.strain?.oneDecimal() ?: workout.avgHr?.let { "$it bpm" }.orEmpty(),
                            onClick = { ActivitySelection.pending = workout.start; inner = Detail.ACTIVITIES })
                    }
                }
            }
            strainDetail(state, day, week, zone, onSelectDate)
            addTrends()
        }
        Detail.SLEEP -> MetricOverview(detail, day, onBack, prev, next, toggleInfo, onOpenCalendar, plan?.sleepInsight, plan?.strainTarget) {
            item(key = "alarm", contentType = "alarm") { dev.watchtracker.ui.alarm.SleepAlarmRow { alarmOpen = true } }
            sleepDetail(state, day, week, zone, onSelectDate, onSleepChanged)
        }
        Detail.STRESS -> MetricOverview(detail, day, onBack, prev, next, toggleInfo, onOpenCalendar, plan?.stressInsight, plan?.strainTarget,
            hrvSamples = state.raw?.hrv.orEmpty(), zone = state.raw?.zone ?: zone) {
            stressDetail(state, day, zone, onSelectDate, onOpenCoach, onBreathe, addTrends)
        }
        Detail.HEALTH -> DetailScaffold("Health monitor", day.date, onBack, prev, next, toggleInfo, onOpenCalendar) {
            healthDetail(state, day, week, onSelectDate)
        }
        Detail.ENERGY -> EnergyScreen(state, day, onBack, prev, next, onOpenCalendar, onSelectDate)
        Detail.BODY -> state.raw?.let { BodyScreen(it, state.bioAge, energyOn(state, day), onBack) }
        Detail.ACTIVITIES -> ActivitiesScreen(state, day, zone, onBack, prev, next, onOpenCalendar, onOpenSleep = { inner = Detail.SLEEP })
        Detail.WEEKLY -> HealthReports(state, day, onBack, prev, next, onOpenCalendar, onWeekly, onOpenCoach) { target, date ->
            returnTo = day.date
            if (date != day.date) onSelectDate(date)
            inner = target
        }
    }
    // Keep one history sheet alive independently of which rows are currently composed.
    if (openTrend != null) TrendHistory(trends, openTrend, state.days, day.date) { openTrend = null }
}

/** Card holding one weekly trend chart under a title with a chevron. */
@Composable
internal fun TrendCard(title: String, content: @Composable () -> Unit) {
    val theme = when (title) {
        "Recovery" -> CardThemes.recovery
        "Heart Rate Variability" -> MetricThemes.hrv
        "Resting Heart Rate" -> MetricThemes.heartRate
        "Respiratory Rate" -> MetricThemes.respiration
        "Sleep Performance", "Hours of Sleep" -> CardThemes.sleep
        "Strain", "Steps" -> CardThemes.strain
        else -> null
    }
    Panel(title = title, theme = theme) { content() }
}

private fun LazyListScope.typedMetricItem(
    key: String,
    contentType: Any = key,
    content: @Composable () -> Unit,
) {
    item(key = key, contentType = contentType) {
        Spacer(Modifier.height(5.dp))
        content()
    }
}

private fun avgOf(days: List<DayMetrics>, date: LocalDate, pick: (DayMetrics) -> Double?): Double? =
    days.filter { it.date < date }.mapNotNull(pick).takeIf { it.isNotEmpty() }?.average()

private fun LazyListScope.recoveryDetail(state: UiState, day: DayMetrics, week: List<DayMetrics>, onSelectDate: (LocalDate) -> Unit) {
    val days = state.days
    if (day.recoveryDetail?.calibrating == true) {
        typedMetricItem("recovery_calibrating", "calibrating_panel") {
            Panel { Text("Learning you: ${day.recoveryDetail.baselineNights} of ${Scoring.MIN_BASELINE_NIGHTS} nights", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary) }
        }
    }
    typedMetricItem("recovery_stats", "stat_tiles") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // HRV and resting heart rate already sit under the ring, so only the others are added here.
            StatTiles(listOfNotNull(
                day.respiratoryRate?.let { v -> Stat(Icons.Outlined.Air, "Breathing", v.oneDecimal(), "rpm", avgOf(days, day.date) { it.respiratoryRate }?.oneDecimal()?.let { "$it average" }) },
                day.sleep?.let { v -> Stat(Icons.Outlined.Bedtime, "Sleep", "${v.performance}", "%", "${v.asleep.formatHm()} asleep") },
                day.spo2?.let { v -> Stat(Icons.Outlined.Bloodtype, "Blood oxygen", "${v.roundToInt()}", "%", avgOf(days, day.date) { it.spo2 }?.roundToInt()?.let { "$it% average" }) },
            ))
            dev.watchtracker.ui.components.MissingReadings(
                listOfNotNull(
                    "Respiratory rate".takeIf { day.respiratoryRate == null }, "Sleep performance".takeIf { day.sleep == null },
                    "Blood oxygen".takeIf { day.spo2 == null },
                ),
                if (day.date == LocalDate.now()) "Measured while you sleep" else "No reading for this night",
            )
        }
    }
}

private fun LazyListScope.strainDetail(state: UiState, day: DayMetrics, week: List<DayMetrics>, zone: ZoneId, onSelectDate: (LocalDate) -> Unit) {
    val days = state.days
    typedMetricItem("strain_stats", "stat_tiles") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Energy already sits under the ring.
            StatTiles(listOfNotNull(
                Stat(Icons.AutoMirrored.Filled.DirectionsWalk, "Steps", day.steps?.grouped(),
                    note = if (day.steps == null) "No steps synced" else avgOf(days, day.date) { it.steps?.toDouble() }?.toLong()?.grouped()?.let { "$it average" }),
                Stat(Icons.Outlined.FavoriteBorder, "Average HR", day.avgHr?.toString(), "bpm",
                    if (day.avgHr == null) "Wear your watch today" else day.peakHr?.let { "Peak $it bpm" }),
                Stat(Icons.Outlined.Bolt, "Workouts", "${day.workouts.size}",
                    note = if (day.workouts.isEmpty()) "None logged" else day.workouts.fold(Duration.ZERO) { a, x -> a + x.duration }.formatHm() + " total"),
                // Awake and completely still, from the watch's accelerometer; only with real coverage.
                watchStillDay(day.date, state.raw?.sleep.orEmpty(), zone)?.let { still ->
                    Stat(Icons.Outlined.Chair, "Still time", Duration.ofMinutes(still.stillMinutes.toLong()).formatHm(),
                        note = if (still.longestStillMinutes >= 30) "Longest stretch ${Duration.ofMinutes(still.longestStillMinutes.toLong()).formatHm()}"
                        else "${(100.0 * still.stillMinutes / still.coveredMinutes).roundToInt()}% of waking hours")
                },
            ))
        }
    }
    if (day.hrSamples.size < 2 && day.zoneMinutes.sum() < 1) typedMetricItem("strain_hr_missing", "missing_readings") {
        dev.watchtracker.ui.components.MissingReadings(listOf("Heart rate", "Heart rate zones"),
            if (day.date == LocalDate.now()) "Waiting for heart rate from your watch" else "No heart rate this day",
            icon = Icons.Outlined.FavoriteBorder)
    } else typedMetricItem("strain_hr", "hr_card") { HeartRateCard(day, zone) }
    if (day.hrSamples.size >= 2 || day.zoneMinutes.sum() >= 1) typedMetricItem("strain_zones", "zones_card") {
        ZonesCard(day, state.settings.maxHr, remember(state.days, day.date) { state.days.filter { it.date < day.date }.takeLast(14) })
    }
}

/** One line on the Sleep page, whose background is always night blue. */
@Composable
private fun NightNote(icon: ImageVector, title: String, note: String, art: Int? = null) {
    Row(
        Modifier.fillMaxWidth().clip(dev.watchtracker.ui.components.CardShape).background(Color(0xFF394977)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (art != null) dev.watchtracker.ui.components.ObjectArt(art, 56.dp)
        else Icon(icon, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = .7f))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(note, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .7f))
        }
    }
}

private fun LazyListScope.sleepDetail(state: UiState, day: DayMetrics, week: List<DayMetrics>, zone: ZoneId, onSelectDate: (LocalDate) -> Unit, onSleepChanged: (() -> Unit)?) {
    val sleep = day.sleep
    val days = state.days
    val coaching = Coach.forDay(day, days.filter { it.date <= day.date }, LocalDate.now(zone), zone, state.ai.plans[day.date]?.plan, state.settings)
    if (coaching.bedtime != null) item(key = "sleep_clock", contentType = "sleep_clock") { SleepClock(coaching, state.settings) }
    item(key = "sleep_entries", contentType = "sleep_entries") {
        SleepEntries(day, zone, state.raw?.sleep.orEmpty(), onSleepChanged, raw = state.raw)
    }
    val manualNight = sleep != null && state.raw?.sleep.orEmpty().any { it.manual != null && it.start == sleep.start }
    if (sleep != null && !manualNight) {
        item(key = "sleep_timeline", contentType = "sleep_timeline") { NightTimeline(day, zone, days, state.raw, state.settings) }
    } else if (sleep == null) {
        item(key = "sleep_empty", contentType = "sleep_empty") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                day.samsungSleepScore?.let { score ->
                    NightNote(Icons.Outlined.Nightlight, "Samsung sleep score $score", "Scored by Samsung Health")
                }
                NightNote(Icons.Outlined.Bedtime, "No sleep for this night", "Wear your watch to bed tonight", dev.watchtracker.R.drawable.art_sleep)
            }
        }
    }
    item(key = "sleep_trends", contentType = "sleep_trends") { NightTrends(day, days, week, zone, onSelectDate, raw = state.raw) }
}

private fun LazyListScope.healthDetail(state: UiState, day: DayMetrics, week: List<DayMetrics>, onSelectDate: (LocalDate) -> Unit) {
    // Only vitals the watch has actually shared at some point; nothing is shown as a blank.
    val vitals = HealthMonitor.vitals(state.days, day.date).filter { v -> v.value != null || v.history.any { it.second != null } }
    val measured = vitals.filter { it.status == VitalStatus.IN_RANGE || it.status == VitalStatus.OUT_OF_RANGE }
    val inRange = measured.count { it.status == VitalStatus.IN_RANGE }
    if (vitals.isNotEmpty()) item(key = "health_ring", contentType = "health_ring") {
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SquircleRing(if (measured.isEmpty()) 0f else inRange / measured.size.toFloat(), Palette.recovery, size = 176.dp, stroke = 14.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$inRange/${measured.size}", style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 50.sp), color = Palette.textPrimary)
                    Text("In range", style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    measured.isEmpty() -> "Building your baseline: 5 nights needed"
                    inRange == measured.size -> "All vitals in your range"
                    else -> "${measured.size - inRange} outside your normal range"
                },
                style = MaterialTheme.typography.labelLarge,
                color = Palette.textSecondary,
            )
            watchPausedLine()?.let { line ->
                Text(line, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
            }
        }
    }
    item(key = "hr_day", contentType = "hr_day") { HeartRateDayCard(day) }
    item(key = "ecg", contentType = "ecg") { EcgSection() }
    item(key = "spo2", contentType = "spo2") { BloodOxygenCard(day.date, day.sleep) }
    item(key = "spo2_spot", contentType = "spo2_spot") { Spo2SpotSection() }
    item(key = "bp", contentType = "bp") { PressureLogCard(state.raw?.bloodPressure.orEmpty(), state.raw?.zone ?: ZoneId.systemDefault(), day.date) }
    vitals.forEach { vital -> item(key = "vital_${vital.name}", contentType = "vital_card") { VitalCard(vital, week, day.date, onSelectDate) } }
}

private fun vitalIcon(name: String): ImageVector = when {
    name.startsWith("Resting") -> Icons.Outlined.FavoriteBorder
    name.startsWith("Heart rate var") -> Icons.Outlined.MonitorHeart
    name.startsWith("Respiratory") -> Icons.Outlined.Air
    else -> Icons.Outlined.Bloodtype
}

@Composable
private fun VitalCard(vital: Vital, week: List<DayMetrics>, date: LocalDate, onSelectDate: (LocalDate) -> Unit) {
    val fmt = { v: Double -> if (vital.decimals == 0) v.roundToInt().toString() else v.oneDecimal() }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconChip(vitalIcon(vital.name))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(vital.name, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                Text(
                    when (vital.status) {
                        VitalStatus.IN_RANGE -> "Within range"
                        VitalStatus.OUT_OF_RANGE -> "Outside range"
                        VitalStatus.NO_BASELINE -> "Calibrating"
                        VitalStatus.NO_DATA -> "Measured while you sleep"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when (vital.status) {
                        VitalStatus.IN_RANGE -> Palette.recovery
                        VitalStatus.OUT_OF_RANGE -> Palette.warning
                        else -> Palette.textSecondary
                    },
                )
            }
            vital.value?.let { v ->
                Text(fmt(v), style = MaterialTheme.typography.displaySmall.copy(fontSize = 28.sp), color = Palette.textPrimary)
                Text(" ${vital.unit}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
        vital.range?.let { range ->
            Spacer(Modifier.height(14.dp))
            RangeBar(vital.value, range, vital.history.mapNotNull { it.second })
            Text("Your range ${fmt(range.start)} to ${fmt(range.endInclusive)} ${vital.unit}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        val weekHistory = remember(vital.history, week) { vital.history.filter { (d, _) -> week.any { it.date == d } } }
        if (weekHistory.count { it.second != null } >= 2) {
            Spacer(Modifier.height(8.dp))
            TrendLine(weekHistory, date, onSelectDate, Palette.recovery, format = fmt)
        }
    }
}

/** Personal range band with a marker for the value. */
@Composable
private fun RangeBar(value: Double?, range: ClosedFloatingPointRange<Double>, history: List<Double>) {
    val lo = minOf(range.start, history.minOrNull() ?: range.start, value ?: range.start)
    val hi = maxOf(range.endInclusive, history.maxOrNull() ?: range.endInclusive, value ?: range.endInclusive)
    val pad = (hi - lo) * 0.15 + 0.5
    val min = lo - pad
    val max = hi + pad
    val inRange = value != null && value in range
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        fun x(v: Double) = ((v - min) / (max - min)).toFloat() * size.width
        val h = 6.dp.toPx()
        val y = (size.height - h) / 2
        drawRoundRect(Palette.track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(Palette.recovery.copy(alpha = 0.5f), Offset(x(range.start), y), Size(x(range.endInclusive) - x(range.start), h), CornerRadius(h / 2))
        value?.let {
            val c = Offset(x(it), size.height / 2)
            drawCircle(Palette.surface, 8.dp.toPx(), c)
            drawCircle(if (inRange) Palette.textPrimary else Palette.warning, 5.dp.toPx(), c)
        }
    }
}

/**
 * The week in review: the dates, Atom's report card, this week against last as tiles that open
 * day by day, recovery, strain and sleep as cards to scrub, then the week's highlights. Every
 * number opens the day or the screen behind it; [onOpenDay] comes back to this week.
 */
internal fun LazyListScope.weeklyDetail(
    state: UiState,
    day: DayMetrics,
    zone: ZoneId,
    aiReady: Boolean,
    onWeekly: (LocalDate, Boolean) -> Unit,
    onOpenCoach: () -> Unit,
    onOpenDay: (Detail, LocalDate) -> Unit,
) {
    val end = day.date
    val days = state.days
    val from = end.minusDays(6)
    item(key = "week_header", contentType = "week_header") { WeekHeader(from, end) }
    item(key = "week_brief", contentType = "week_brief") {
        WeeklyBriefCard(state.ai.weekly[end], aiReady, { force -> onWeekly(end, force) }, onOpenCoach, days = days, end = end, onOpenDay = onOpenDay)
    }
    val compare = compareMetrics(days, end)
    if (compare.isNotEmpty()) {
        item(key = "week_compare_title", contentType = "week_title") { WeekTitle("This week vs last week") }
        item(key = "week_compare", contentType = "week_compare") {
            var open by rememberSaveable(end) { mutableStateOf<String?>(null) }
            WeekCompareGrid(days, end, compare) { open = it.name }
            open?.let { name ->
                WeekCompareSheet(WeekMetric.valueOf(name), days, end, onOpenDay, onAsk = onOpenCoach) { open = null }
            }
        }
    }
    val charted = listOf(WeekMetric.RECOVERY, WeekMetric.STRAIN, WeekMetric.SLEEP).filter { m -> WeekMath.series(days, WeekMath.dates(end), m::pick).any { it != null } }
    if (charted.isNotEmpty()) {
        item(key = "week_days_title", contentType = "week_title") { WeekTitle("Day by day") }
        charted.forEach { m ->
            item(key = "week_card_${m.name}", contentType = "week_metric_card") {
                var compareOpen by rememberSaveable(end, m) { mutableStateOf(false) }
                WeekMetricCard(m, days, end, onOpenDay, onCompare = { compareOpen = true })
                if (compareOpen) WeekCompareSheet(m, days, end, onOpenDay, onAsk = onOpenCoach) { compareOpen = false }
            }
        }
    }
    val highlights = weekHighlights(days, end)
    if (highlights.isNotEmpty()) {
        item(key = "week_highlights_title", contentType = "week_title") { WeekTitle("Highlights") }
        highlights.forEach { h ->
            item(key = "week_highlight_${h.key}", contentType = "week_highlight") {
                var trainingOpen by rememberSaveable(end) { mutableStateOf(false) }
                WeekHighlightRow(h.title, h.detail, h.value, h.icon(), h.ink(days), h.fraction) {
                    val date = h.date
                    if (date != null && h.metric != null) onOpenDay(h.metric.detail(), date) else trainingOpen = true
                }
                if (trainingOpen) {
                    WeekTrainingSheet(days, end, zone, onOpenWorkout = { date, w ->
                        ActivitySelection.pending = w.start
                        onOpenDay(Detail.ACTIVITIES, date)
                    }) { trainingOpen = false }
                }
            }
        }
    }
}

private const val RECOVERY_INFO = "Resting HR, HRV and sleep vs your 30-day norm."

private const val STRAIN_INFO = "Heart load from 0 to 21. Harder zones count more."

private const val SLEEP_INFO = "Time asleep vs the sleep you need."

private const val STRESS_INFO = "Heart rate vs your resting rate, 0 to 3."

private const val HEALTH_INFO = "Not a medical device. Unwell? See a doctor."
