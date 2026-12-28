package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.SleepLog
import dev.watchtracker.data.alarm.AlarmSettings
import dev.watchtracker.ui.alarm.LocalAlarmPreview
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.LocalEnsureDays
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin

private class ReviewLog(initial: List<SleepSession>) : SleepLog {
    var records by mutableStateOf(initial)
    override fun entries() = records
    override fun replace(previous: SleepSession?, current: SleepSession?) {
        records = records.filterNot { it == previous } + listOfNotNull(current)
    }
}

private fun sleepFixture(date: LocalDate, zone: ZoneId, nap: SleepSession, includePulse: Boolean): RawHealthData {
    val sleep = (99L downTo 0L).map { ago ->
        val end = date.minusDays(ago).atTime(7, 34).atZone(zone).toInstant()
        val minutes = if (ago == 0L) 392L else 418 + (sin(ago * .61) * 38).toLong()
        val start = end.minusSeconds(minutes * 60)
        val onset = start.plusSeconds(360)
        val light = onset.plusSeconds(3000)
        val rem = end.minusSeconds(5280)
        SleepSession(start, end, listOf(
            StageSpan(start, onset, SleepStage.AWAKE), StageSpan(onset, light, SleepStage.DEEP),
            StageSpan(light, rem, SleepStage.LIGHT), StageSpan(rem, end, SleepStage.REM),
        ))
    }
    val pulse = buildList {
        if (includePulse) sleep.takeLast(30).forEachIndexed { index, night ->
            repeat(24) { i -> add(HrSample(night.start.minusSeconds((24 - i) * 240L), 75 + i % 4)) }
            // Sparse nights exercise the same missing-data path as a removed watch.
            repeat(if (index % 8 == 2) 10 else 24) { i ->
                add(HrSample(night.start.plusSeconds((i + 1) * 780L), 60 + (sin(index * .6) * 5).toInt() + i % 3))
            }
        }
        repeat(48) { i -> add(HrSample(nap.start.plusSeconds(i * 75L), 83 + (sin(i * .3) * 5).toInt() + i % 5 - 2)) }
    }
    return RawHealthData(zone, pulse, emptyList(), emptyList(), sleep, emptyList(), emptyList(), emptyList(), emptyMap())
}

@Composable
internal fun SleepFlowReview(route: String, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val date = remember { LocalDate.now(zone).minusDays(1) }
    val nap = remember {
        val start = date.atTime(16, 40).atZone(zone).toInstant()
        SleepSession(start, start.plusSeconds(3600), emptyList(), ManualSleepKind.NAP)
    }
    val log = remember(route) { ReviewLog(if (route in listOf("sleeptimeline", "sleepnap", "sleepnapedit")) listOf(nap) else emptyList()) }
    val trends = route in listOf("sleeptrends", "sleeptrendsend", "timeasleep", "timeanalysis", "sleepperformance",
        "scoreanalysis", "sleepdip", "sleepstart", "sleepbalance")
    val sample = remember(trends) { sleepFixture(date, zone, nap, trends) }
    val settings = remember { UserSettings(sleepNeedHours = 7.5) }
    val raw = remember(sample, log.records) { sample.copy(sleep = sample.sleep + log.records) }
    val days = remember(raw) { Scoring.buildDays(raw, settings, date, 100) }
    val day = days.last()
    val coach = remember(days) { Coach.forDay(day, days, date, zone, settings = settings) }
    val panel = when (route) {
        "sleepmanual" -> SleepEntryPanel.ADD
        "sleepnap" -> SleepEntryPanel.NAP
        "sleepnapedit" -> SleepEntryPanel.EDIT
        else -> null
    }
    val scroll = rememberScrollState()
    if (route == "sleeptrendsend") LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val alarm = remember { mutableStateOf(AlarmSettings()) }
    CompositionLocalProvider(LocalSleepLog provides log, LocalAlarmPreview provides alarm, LocalEnsureDays provides {}) {
        Column(Modifier.fillMaxSize().background(Color(0xFF303B5B)).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
                Spacer(Modifier.weight(1f))
                Text("Sleep", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
            Column(Modifier.verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)) {
                if (!trends) {
                    if (route == "sleepclock" || route == "sleepcalculation") SleepClock(coach, settings, route == "sleepcalculation")
                    SleepEntries(day, zone, raw.sleep, {}, raw, panel)
                    NightTimeline(day, zone, days, raw, settings)
                }
                NightTrends(day, days, days.takeLast(7), zone, { close() },
                    initialMetric = when (route) {
                        "timeasleep", "timeanalysis" -> "Time asleep"
                        "sleepperformance", "scoreanalysis" -> "Sleep score"
                        "sleepdip" -> SleepFactor.DIP.label
                        "sleepstart" -> "Sleep start"
                        "sleepbalance" -> "Sleep balance"
                        else -> null
                    },
                    showAnalysis = route.endsWith("analysis"), raw = raw)
            }
        }
    }
}
