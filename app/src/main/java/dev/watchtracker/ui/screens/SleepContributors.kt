package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.watch.NocturnalDip
import dev.watchtracker.ui.components.formatHm
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

internal enum class SleepFactor(val label: String) {
    ASLEEP("Time asleep"), REM("REM sleep"), DEEP("Deep sleep"), DIP("Heart rate dip"), EFFICIENCY("Sleep efficiency");

    fun format(value: Double): String = when (this) {
        ASLEEP, REM, DEEP -> Duration.ofMinutes(value.toLong()).formatHm()
        DIP, EFFICIENCY -> "${value.roundToInt()}%"
    }
}

internal data class SleepComparison(val factor: SleepFactor, val value: Double, val history: List<Double>)

internal val SleepSummary.hasCompleteStages: Boolean
    get() = stages.any { it.stage != SleepStage.SLEEPING } &&
        stageTotals.values.fold(Duration.ZERO, Duration::plus) == inBed

internal fun sleepScoreNote(night: SleepSummary, primary: SleepSummary): String {
    val shortfall = night.need - night.asleep
    val result = if (shortfall.toMinutes() > 0) "${shortfall.formatHm()} short of your ${night.need.formatHm()} goal"
        else "enough to meet your ${night.need.formatHm()} goal"
    val scope = if (night.inBed > primary.inBed) "Across all sessions, you slept" else "You slept"
    return "$scope ${night.asleep.formatHm()}, $result."
}

/** The same primary-session dip powers the night card and its history. Index pulse data once. */
internal fun sleepDips(sessions: List<SleepSummary>, raw: RawHealthData?, zone: ZoneId): Map<Instant, Double> {
    if (raw == null || raw.heartRate.isEmpty() || sessions.isEmpty()) return emptyMap()
    val from = sessions.minOf { it.start }.minus(NocturnalDip.AWAKE_WINDOW)
    val until = sessions.maxOf { it.end }
    val pulse = raw.heartRate.asSequence().filter { it.time >= from && it.time < until && it.bpm > 0 }
        .groupBy { it.time.atZone(zone).toLocalDate() }
    return buildMap {
        for (session in sessions) {
            val window = session.start.minus(NocturnalDip.AWAKE_WINDOW)
            val end = session.end.atZone(zone).toLocalDate()
            val readings = buildList<HrSample> {
                var date = window.atZone(zone).toLocalDate()
                while (date <= end) {
                    addAll(pulse[date].orEmpty())
                    date = date.plusDays(1)
                }
            }
            if (readings.size < 2 * NocturnalDip.MIN_SAMPLES) continue
            val night = SleepSession(session.start, session.end, session.stages)
            val workouts = raw.workouts.filter { it.start < session.start && it.end.plus(NocturnalDip.POST_WORKOUT) > window }
            NocturnalDip.forNight(night, readings, workouts, zone)?.let { put(session.start, it.dipPct) }
        }
    }
}

/** Compare like sessions. Only the duration of all qualifying sleep counts toward the night score. */
internal fun sleepComparisons(primary: SleepSummary, history: List<SleepSummary>, raw: RawHealthData?, zone: ZoneId): List<SleepComparison> {
    val prior = history.filter { it.end <= primary.start }.sortedBy { it.end }.takeLast(30).map { it.primarySession() }
    val dips = sleepDips(prior + primary, raw, zone)
    fun read(session: SleepSummary): Map<SleepFactor, Double> = buildMap {
        put(SleepFactor.ASLEEP, session.asleep.toMinutes().toDouble())
        session.stageTotals[SleepStage.REM]?.let { put(SleepFactor.REM, it.toMinutes().toDouble()) }
        session.stageTotals[SleepStage.DEEP]?.let { put(SleepFactor.DEEP, it.toMinutes().toDouble()) }
        // An unstaged or partly covered session cannot establish how long the wearer was awake.
        if (session.hasCompleteStages) {
            put(SleepFactor.EFFICIENCY, session.efficiency * 100)
        }
        dips[session.start]?.let { put(SleepFactor.DIP, it) }
    }
    val current = read(primary)
    val baseline = prior.map(::read)
    return SleepFactor.entries.mapNotNull { factor ->
        val value = current[factor] ?: return@mapNotNull null
        SleepComparison(factor, value, baseline.mapNotNull { it[factor] })
    }
}

@Composable
internal fun SleepContributors(rows: List<SleepComparison>) {
    if (rows.isEmpty() || rows.size == 1 && rows.single().history.size < 5) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Sleep contributors", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        for ((factor, value, history) in rows) {
            val icon = when (factor) {
                SleepFactor.ASLEEP -> Icons.Outlined.Schedule
                SleepFactor.REM -> Icons.Outlined.Bedtime
                SleepFactor.DEEP -> Icons.Outlined.Nightlight
                SleepFactor.DIP -> Icons.Outlined.FavoriteBorder
                SleepFactor.EFFICIENCY -> Icons.Outlined.Bed
            }
            Column(Modifier.fillMaxWidth().background(SleepInk.surface, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, null, Modifier.size(17.dp), tint = SleepInk.accent)
                    Text(factor.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(factor.format(value), style = MaterialTheme.typography.titleMedium)
                }
                if (history.size >= 5) RangeDot(value, history, Color(0xFF83E1CC), "", startPadding = 0.dp)
            }
        }
        Text("Only time asleep counts toward the night score. A comparison appears after five earlier nights with that reading.",
            color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall)
    }
}
