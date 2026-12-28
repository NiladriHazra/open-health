package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HeartZones
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.ui.screens.CardioLoadCard
import dev.watchtracker.ui.screens.postWorkoutPulse
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class PulseRecovery(val finish: HrSample, val minute: HrSample) {
    val drop: Int get() = finish.bpm - minute.bpm
    val seconds: Long get() = Duration.between(finish.time, minute.time).seconds
}

/** Require two real samples near finish and one minute later. Never interpolate across a gap. */
internal fun minuteRecovery(
    end: Instant, samples: List<HrSample>, workouts: List<WorkoutSummary>,
): PulseRecovery? {
    val after = postWorkoutPulse(end, samples, workouts)
    val first = after.firstOrNull()?.takeIf { it.time <= end.plusSeconds(5) } ?: return null
    val target = end.plusSeconds(60)
    val last = after.filter { it.time in first.time.plusSeconds(55)..end.plusSeconds(65) }
        .minByOrNull { Duration.between(it.time, target).abs() } ?: return null
    return PulseRecovery(first, last)
}

internal data class RecoveryReading(val session: CardioSession, val pulse: PulseRecovery)

internal fun recoveryReadings(
    days: List<DayMetrics>, sessions: List<CardioSession>, today: LocalDate, zone: ZoneId,
): List<RecoveryReading> {
    val recent = today.minusDays(29)..today
    val byDate = days.filter { it.date in recent }.associateBy { it.date }
    val workouts = days.flatMap { it.workouts }
    val recorded = workouts.mapTo(hashSetOf()) { it.start to it.end }
    return sessions.asSequence()
        .filter { it.type != CardioType.OTHER && it.start < it.end && (it.start to it.end) in recorded }
        .distinctBy { it.end }
        .mapNotNull { session ->
            val end = session.end
            val date = end.atZone(zone).toLocalDate()
            val samples = byDate[date]?.hrSamples ?: return@mapNotNull null
            val acrossMidnight = end.plusSeconds(65).atZone(zone).toLocalDate()
            val window = if (date == acrossMidnight) samples else samples + byDate[acrossMidnight]?.hrSamples.orEmpty()
            val pulse = minuteRecovery(end, window, workouts) ?: return@mapNotNull null
            RecoveryReading(session, pulse)
        }
        .sortedByDescending { it.session.end }
        .toList()
}

@Composable
internal fun CardioOverview(sessions: List<CardioSession>, days: List<DayMetrics>, zones: HeartZones) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val readings by produceState(emptyList<RecoveryReading>(), days, sessions, today, zone) {
        value = withContext(Dispatchers.Default) { recoveryReadings(days, sessions, today, zone) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (days.any { it.hrSamples.isNotEmpty() }) CardioLoadCard(days, zones.maximum)
        if (readings.isEmpty()) CardioFocus(sessions, zones)
        else Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CardioFocus(sessions, zones, modifier = Modifier.weight(1f).fillMaxHeight())
            RecoveryCard(readings, zone, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

private val recoveryDate = DateTimeFormatter.ofPattern("d MMM · h:mm a")

private fun PulseRecovery.changeText(): String = when {
    drop > 0 -> "Down $drop bpm"
    drop < 0 -> "Up ${-drop} bpm"
    else -> "No change"
}

@Composable
private fun RecoveryCard(readings: List<RecoveryReading>, zone: ZoneId, modifier: Modifier = Modifier) {
    val latest = readings.first()
    var open by rememberSaveable { mutableStateOf(false) }
    SoftCard(modifier, onClick = { open = true }) {
        dev.watchtracker.ui.components.CardHeading(androidx.compose.material.icons.Icons.Outlined.FavoriteBorder, "Recovery")
        Text(latest.pulse.changeText(), Modifier.padding(top = 6.dp), style = headingStyle(22.sp), color = Palette.textPrimary, maxLines = 1)
        Text("First minute after", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        Spacer(Modifier.weight(1f).height(12.dp))
        if (readings.size >= 2) Sparkline(readings.asReversed().map { it.pulse.drop.toDouble() }, FitInk.cardio, Modifier.fillMaxWidth().height(34.dp))
    }
    if (open) FitnessSheet("Heart rate recovery", { open = false }) {
        Text("Only workouts with a reading at the finish and another about a minute later are shown.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        readings.forEach { (session, pulse) ->
            SoftCard {
                CardTitle(session.type.label, session.end.atZone(zone).format(recoveryDate)) {
                    Text(pulse.changeText(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Text("${pulse.finish.bpm} → ${pulse.minute.bpm} bpm in ${pulse.seconds}s",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
    }
}
