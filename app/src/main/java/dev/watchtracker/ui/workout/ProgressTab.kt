package dev.watchtracker.ui.workout

import androidx.compose.material.icons.outlined.CalendarMonth
import dev.watchtracker.ui.components.SkeletonRows
import dev.watchtracker.domain.HeartZones
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.screens.ManualActivityTimelineRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.MuscleGroup
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.domain.workout.TrainingCalendar
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale


/**
 * Progress: how consistently you train (calendar and streak), your best lifts, volume over the
 * weeks, how balanced the muscles are, and cardio fitness from the watch or your runs.
 */
internal fun LazyListScope.progressTab(
    sessions: List<StrengthSession>,
    lifts: List<LiftSummary>?,
    cardio: CardioState,
    zoneScale: HeartZones,
    onAllLifts: () -> Unit,
    onOpenExercise: (String) -> Unit,
    onPlan: (String) -> Unit,
) {
    item(key = "consistency") { ConsistencyHero(sessions, cardio.sessions) }
    // Until there's a lift to show, these three share one line instead of three empty cards.
    if (lifts != null && lifts.isEmpty() && sessions.isEmpty()) item(key = "noLifts") {
        dev.watchtracker.ui.components.MissingReadings(listOf("Records", "Volume", "Muscle balance"),
            "Appear after your first strength workout", icon = Icons.Outlined.FitnessCenter)
    } else {
        item(key = "prHead") { SectionHeader("Personal records") }
        item(key = "prs") {
            if (lifts == null) SkeletonRows(3, "Loading lifts")
            else BestLifts(lifts, onOpenExercise)
        }
        item(key = "volume") { VolumeTrend(sessions) }
        item(key = "balance") { MuscleBalance(sessions, onPlan) }
    }
    item(key = "fitness") { CardioFitnessCard(cardio, zoneScale.maximum) }
    if (!lifts.isNullOrEmpty()) liftPreview(lifts, onOpenExercise, onAllLifts)
}

// These are activity types from the manual picker, never a user-entered title.
private val manualStrength = setOf("Strength Training", "Functional Training", "Core Training", "Calisthenics")

/** A rolling window. A missing day means no sessions were logged, not a confirmed rest day. */
@Composable
private fun ConsistencyHero(
    strength: List<StrengthSession>,
    cardio: List<CardioSession>,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val manual by manualActivityModel().log.entries.collectAsStateWithLifecycle()
    val logged = remember(manual, zone) { manual.groupBy { it.start.atZone(zone).toLocalDate() } }
    val days = remember(strength, cardio, zone, logged) {
        val result = TrainingCalendar.days(strength, cardio, zone).toMutableMap()
        // Two calendar colors. When the log includes other sports, label the second bucket accordingly.
        logged.forEach { (date, rows) ->
            val current = result[date] ?: TrainingCalendar.Day(0, 0)
            val lifts = rows.count { it.type in manualStrength }
            result[date] = TrainingCalendar.Day(current.strength + lifts, current.cardio + rows.size - lifts)
        }
        result
    }
    var period by rememberSaveable { mutableIntStateOf(0) }
    val weeks = (period + 1) * 4
    val start = today.minusDays(weeks * 7L - 1)
    val window = remember(days, start, today) { days.filterKeys { it in start..today } }
    val includesManualMovement = remember(logged, start, today) {
        logged.any { (date, rows) -> date in start..today && rows.any { it.type !in manualStrength } }
    }
    val count = window.size
    val target = remember(days, today) { TrainingCalendar.weeklyTarget(days.keys.toList(), today) } * weeks
    val streak = remember(days, today) { TrainingCalendar.weekStreak(days.keys, today) }
    SoftCard {
        dev.watchtracker.ui.components.PillTabs(listOf("4 weeks", "8 weeks", "12 weeks"), period, { period = it })
        Spacer(Modifier.height(16.dp))
        dev.watchtracker.ui.components.CardHeading(Icons.Outlined.CalendarMonth, "Training days")
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text("$count", Modifier.alignByBaseline(), style = headingStyle(30.sp), color = Palette.textPrimary)
            Text(" of $target usual", Modifier.alignByBaseline().weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary, maxLines = 1)
            if (streak >= 2) Text("$streak weeks in a row", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelLarge, color = FitInk.deep(FitInk.good))
        }
        dev.watchtracker.ui.components.TickBar(
            listOf(FitInk.good to count.coerceAtMost(target).toFloat(), Palette.track to (target - count).coerceAtLeast(0).toFloat()),
            Modifier.padding(top = 10.dp, bottom = 14.dp).fillMaxWidth().height(20.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatCell("Strength", "${window.values.sumOf { it.strength }}", accent = FitInk.deep(FitInk.strength))
            StatDivider()
            StatCell(if (includesManualMovement) "Other" else "Cardio", "${window.values.sumOf { it.cardio }}", accent = FitInk.deep(FitInk.cardio))
        }
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val bars = remember(days, monday, weeks) { (weeks - 1 downTo 0).map { monday.minusWeeks(it.toLong()) }.map { w -> w to days.keys.count { it >= w && it < w.plusWeeks(1) }.toDouble() } }
        if (bars.any { it.second > 0 }) WeekBars(bars, FitInk.good, { "${it.toInt()} days" }, Modifier.padding(top = 12.dp), target / weeks.toDouble())
    }
}

/** Best estimated max (or most reps) for the lifts you train most, as ringed tiles in two columns. */
@Composable
private fun BestLifts(lifts: List<LiftSummary>, onOpen: (String) -> Unit) {
    val top = lifts.take(4).mapNotNull { lift -> ExerciseLibrary.find(lift.id)?.let { it to lift } }
    if (top.isEmpty()) {
        SoftCard { EmptyCardRow(Icons.Outlined.EmojiEvents, FitInk.amber, "No records yet", "Your best lifts show here once you log them") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        top.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (ex, lift) ->
                    val weighted = ex.measure == Measure.WEIGHT_REPS
                    val best = if (weighted) lift.bestKg else lift.mostReps.toDouble()
                    val prs = lift.records
                    val history = lift.dailyMaxKg
                    SoftCard(Modifier.weight(1f), onClick = { onOpen(ex.id) }, padding = 14.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ExerciseThumb(ex, 44.dp)
                            Spacer(Modifier.weight(1f))
                            if (prs > 0) Text("$prs PR${if (prs == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = FitInk.deep(FitInk.amber))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(if (weighted) kg(StrengthMath.roundTo(best, 0.5)) else "${best.toInt()}", style = headingStyle(26.sp), color = Palette.textPrimary)
                            Text(
                                if (weighted) " kg" else if (ex.measure == Measure.SECONDS) " s" else " reps",
                                Modifier.padding(bottom = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = Palette.textSecondary,
                            )
                        }
                        Text(ex.name, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (weighted && history.size >= 2) {
                            Spacer(Modifier.height(6.dp))
                            Sparkline(history, ex.group.theme().fill, Modifier.fillMaxWidth().height(28.dp))
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Weekly tonnage for 12 weeks with the average, and how this week compares. */
@Composable
private fun VolumeTrend(sessions: List<StrengthSession>) {
    val zone = ZoneId.systemDefault()
    val monday = LocalDate.now(zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekly = remember(sessions) { StrengthMath.weeklyVolume(sessions, zone) }
    val weeks = (11 downTo 0).map { monday.minusWeeks(it.toLong()) }.map { it to (weekly[it] ?: 0.0) }
    SoftCard {
        if (weeks.none { it.second > 0 }) {
            EmptyCardRow(Icons.Outlined.Insights, FitInk.strength, "Volume trend", "Weight times reps per week, once you log sets")
            return@SoftCard
        }
        val active = weeks.dropLast(1).map { it.second }.filter { it > 0 }
        val avg = active.takeIf { it.isNotEmpty() }?.average()
        val now = weeks.last().second
        CardTitle(
            "Weekly volume",
            avg?.let { a -> "This week ${tonnage(now)}, usual ${tonnage(a)}" } ?: "This week ${tonnage(now)}",
        )
        Spacer(Modifier.height(12.dp))
        WeekBars(weeks, FitInk.strength, ::tonnage)
    }
}

/** Average hard sets a week per muscle over four weeks, as a hexagon and as bars. */
@Composable
private fun MuscleBalance(sessions: List<StrengthSession>, onPlan: (String) -> Unit) {
    val zone = ZoneId.systemDefault()
    val from = LocalDate.now(zone).minusDays(27)
    val recent = sessions.filter { !it.start.atZone(zone).toLocalDate().isBefore(from) }
    val weekly = remember(recent) { StrengthMath.setsByGroup(recent).mapValues { it.value / 4.0 }.filterKeys { it != MuscleGroup.CONDITIONING } }
    var mode by remember { mutableIntStateOf(0) }
    SoftCard {
        if (weekly.values.sum() <= 0) {
            EmptyCardRow(Icons.Outlined.FitnessCenter, FitInk.strength, "Muscle balance", "Sets per muscle appear after a few sessions")
            return@SoftCard
        }
        val low = weekly.filterValues { it < 10 }.keys
        CardTitle(
            "Muscle balance",
            when {
                low.isEmpty() -> "Every group in the 10 to 20 set range"
                low.size <= 2 -> "Light on ${low.joinToString(" and ") { it.label.lowercase() }}"
                else -> "Average hard sets a week, last 4 weeks"
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChoicePill("Map", mode == 0, { mode = 0 })
                ChoicePill("Bars", mode == 1, { mode = 1 })
            }
        }
        Spacer(Modifier.height(10.dp))
        if (mode == 0) BalanceRadar(weekly) else MuscleSetBars(weekly, FitInk.strength)
        if (low.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Plan a ${low.first().label.lowercase()} session with Atom",
                Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { onPlan(low.first().label.lowercase()) }.padding(vertical = 6.dp, horizontal = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = Palette.accent,
            )
        }
    }
}

@Composable
internal fun LiftRow(lift: LiftSummary, onClick: () -> Unit) {
    val ex = ExerciseLibrary.find(lift.id)
    val history = lift.dailyMaxKg
    val best = lift.bestKg
    val count = lift.sets
    val prCount = lift.records
    SoftCard(shape = RoundedCornerShape(26.dp), onClick = onClick, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (ex != null) {
                ExerciseThumb(ex, 52.dp)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(ex?.name ?: "Unavailable exercise", style = MaterialTheme.typography.titleSmall,
                    color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(if (count == 1) "1 set" else "$count sets",
                        if (prCount == 1) "1 record" else if (prCount > 1) "$prCount records" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                )
            }
            if (ex?.measure == Measure.WEIGHT_REPS && history.size >= 2) {
                Sparkline(history.takeLast(12), ex.group.theme().fill, Modifier.width(64.dp).height(30.dp))
                Spacer(Modifier.width(10.dp))
            }
            if (ex?.measure == Measure.WEIGHT_REPS && best > 0) {
                Column(Modifier.padding(end = 6.dp), horizontalAlignment = Alignment.End) {
                    Text(kg(StrengthMath.roundTo(best, 0.5)), style = headingStyle(20.sp), color = Palette.textPrimary)
                    Text("kg 1RM", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                }
            }
        }
    }
}
