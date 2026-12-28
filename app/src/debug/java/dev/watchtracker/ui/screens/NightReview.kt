package dev.watchtracker.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.TimedValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.ZoneId
import kotlin.math.sin
import kotlin.random.Random

/** The extra samples exist only in a copy of the offline preview fixture. */
@Composable
internal fun NightReview(sample: UiState, section: String, close: () -> Unit) {
    val day = sample.days.lastOrNull { it.sleep != null }
    if (day == null || LocalSleepLog.current == null) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val raw = sample.raw
    val zone = raw?.zone ?: ZoneId.systemDefault()
    val dense = section in setOf("DENSE_HR", "DENSE_HRV", "DENSE_RR", "DENSE_SPO2", "DENSE_NEED", "DENSE_STAGES", "DENSE_STAGES_PRESS", "DENSE_RR_PRESS")
    val target = if (dense) section.removePrefix("DENSE_") else section
    if (!dense || raw == null) {
        PrimarySleepSheet(day, sample.days, zone, raw, sample.settings, target, close)
        return
    }
    val prepared by produceState<Pair<DayMetrics, RawHealthData>?>(null, sample) {
        value = withContext(Dispatchers.Default) {
            val fixture = raw.withNightReadings(requireNotNull(day.sleep))
            Scoring.buildDays(fixture, sample.settings, day.date, 1).single() to fixture
        }
    }
    val (selected, fixture) = prepared ?: return
    PrimarySleepSheet(selected, sample.days, zone, fixture, sample.settings, target, close)
}

private fun RawHealthData.withNightReadings(night: SleepSummary): RawHealthData {
    val onset = night.start.plusSeconds(8 * 60L)
    val window = Duration.between(onset, night.end).seconds
    if (window < 60) return this
    val seeded = Random(162)
    fun series(count: Int, center: Double, spread: Double): List<TimedValue> = List(count) { index ->
        val time = onset.plusSeconds(window * (2 * index + 1) / (count * 2))
        val wave = sin(index * .67) * .55 + seeded.nextDouble(-.45, .45)
        TimedValue(time, center + spread * wave)
    }
    fun List<TimedValue>.replaceNight(readings: List<TimedValue>): List<TimedValue> =
        (filter { it.time < night.start || it.time >= night.end } + readings).sortedBy { it.time }
    val stages = listOf(StageSpan(night.start, onset, SleepStage.AWAKE)) + night.stages
        .filter { it.end > onset }.map { it.copy(start = maxOf(it.start, onset)) }
    return copy(
        sleep = sleep.map { if (it.start == night.start && it.end == night.end) it.copy(stages = stages) else it },
        hrv = hrv.replaceNight(series(12, 60.8, 14.0)),
        respiratoryRate = respiratoryRate.replaceNight(series(54, 15.3, 2.4)),
        spo2 = spo2.replaceNight(series(16, 96.4, 2.7)),
    )
}
