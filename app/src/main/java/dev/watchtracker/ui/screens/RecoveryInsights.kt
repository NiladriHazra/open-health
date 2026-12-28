package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.graphics.BitmapFactory
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.MainActivity
import dev.watchtracker.R
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.JournalDetailStore
import dev.watchtracker.data.journal.JournalDetails
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.BehaviorImpact
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.JournalInsights
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.LocalEnsureDays
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class RecoveryHabit(
    val habit: Behavior, val yes: Int, val no: Int, val impact: BehaviorImpact?,
)

private const val INSIGHT_DAYS = 90L

private fun DayMetrics.insightScore(sleepTab: Boolean) = (if (sleepTab) sleep?.performance else recovery)?.toDouble()

private val BehaviorImpact.relativeChange: Double?
    get() = if (withoutAvg > 0) difference / withoutAvg * 100 else null

/** Count each date once. Missing answers or scores must never count as a "no". */
internal fun recoveryHabits(
    entries: List<JournalEntry>, days: List<DayMetrics>, end: LocalDate, sleep: Boolean,
): List<RecoveryHabit> {
    val window = end.minusDays(INSIGHT_DAYS - 1)..end
    fun score(day: DayMetrics) = day.insightScore(sleep)
    val readings = days.filter { it.date in window }.associateBy { it.date }
    val recent = entries.filter { it.date in window }.associateBy { it.date }.values.toList()
    val impacts = JournalInsights.impacts(recent, readings.values.toList(), ::score).associateBy { it.behavior }
    val scored = recent.filter { entry -> readings[entry.date]?.let(::score) != null }
    return recent.flatMap { it.answers.keys }.distinct().map { habit ->
        RecoveryHabit(habit, scored.count { it.answers[habit] == true }, scored.count { it.answers[habit] == false }, impacts[habit])
    }.sortedByDescending { it.impact?.let { result -> abs(result.difference) } ?: -1.0 }
}

@Composable
internal fun RecoveryInsights(state: UiState, date: LocalDate) {
    var open by rememberSaveable(date) { mutableStateOf(false) }
    Panel(onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = Palette.textPrimary)
            Text("View insights", Modifier.weight(1f).padding(horizontal = 10.dp),
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            dev.watchtracker.ui.components.CardArrow()
        }
    }
    if (open) {
        // Only the real host may read the private journal. Preview activities use their fixture.
        val host = LocalActivity.current
        val details by produceState(JournalDetails(), host) {
            if (host is MainActivity) value = withContext(Dispatchers.IO) { JournalDetailStore(host).load() }
        }
        RecoveryInsightsSheet(state, date, details = details, onDismiss = { open = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecoveryInsightsSheet(
    state: UiState, end: LocalDate, initialSleep: Boolean = false,
    details: JournalDetails = JournalDetails(), onDismiss: () -> Unit,
) {
    val ensureDays = LocalEnsureDays.current
    LaunchedEffect(end) {
        ensureDays((INSIGHT_DAYS + ChronoUnit.DAYS.between(end, LocalDate.now()).coerceAtLeast(0)).toInt())
    }
    val haptics = LocalHapticFeedback.current
    var sleep by rememberSaveable(end, initialSleep) { mutableStateOf(initialSleep) }
    val habits = remember(state.journal, state.days, end, sleep) {
        recoveryHabits(state.journal, state.days, end, sleep)
    }
    val window = end.minusDays(INSIGHT_DAYS - 1)..end
    val extra = remember(details, state.days, end, sleep) {
        details.comparisons(state.days.filter { it.date in window }.associateBy { it.date }.values
            .mapNotNull { day -> day.insightScore(sleep)?.let { day.date to it } }.toMap())
    }
    val logged = remember(state.journal, end) {
        state.journal.filter { it.date in window }.associateBy { it.date }.values.count { it.answers.isNotEmpty() }
    }
    val available = habits.mapNotNull { it.impact }
    val locked = habits.filter { it.impact == null }
    val min = JournalInsights.MIN_DAYS_EACH
    OpenHealthBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), underGrabber = true) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item("header") {
                InsightHeader(sleep, end, {
                    if (sleep != it) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sleep = it
                }, onDismiss)
            }
            if (habits.isEmpty() && extra.isEmpty()) {
                item {
                    Panel(Modifier.padding(horizontal = 16.dp)) {
                        Text("Start with your journal", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("Answer the same habit on $min yes days and $min no days with a score.",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                }
            }
            val metric = if (sleep) "sleep" else "recovery"
            if (available.isNotEmpty() || extra.isNotEmpty()) {
                item {
                    ChartNote(if (logged > 0) "$logged logged days · Associations only" else "Associations only",
                        "Compare average $metric scores on yes and no days. Percentages are relative to the no-day average. Mood compares pleasant and unpleasant days, excluding neutral days. Other factors may affect the scores.",
                        Modifier.padding(horizontal = 20.dp))
                }
            }
            if (extra.isNotEmpty()) {
                item {
                    Panel(Modifier.padding(horizontal = 16.dp)) {
                        Text("Mood and custom tags", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        extra.forEach { (label, delta) ->
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                                Text("%+.1f pts".format(delta), style = MaterialTheme.typography.titleSmall, color = differenceTint(delta))
                            }
                        }
                    }
                }
            }
            if (available.isNotEmpty()) {
                val changes = available.mapNotNull { entry -> entry.relativeChange?.let { entry.behavior to it } }
                val high = changes.filter { it.second > 0 }.maxByOrNull { it.second }
                val low = changes.filter { it.second < 0 }.minByOrNull { it.second }
                if (high != null || low != null) {
                    item {
                        Panel(Modifier.padding(horizontal = 16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                listOfNotNull(high, low).forEach { (habit, change) ->
                                    val direction = if (change > 0) "higher" else "lower"
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(habit.icon(), null, Modifier.size(20.dp), tint = differenceTint(change))
                                        Text("${habit.short} · ${"%.1f".format(abs(change))}% $direction $metric",
                                            style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
                val scale = (available.maxOfOrNull { abs(it.difference) } ?: 0.0).coerceAtLeast(1.0)
                for ((title, group) in available.groupBy {
                    when {
                        it.difference > 0 -> "Higher $metric"
                        it.difference < 0 -> "Lower $metric"
                        else -> "No difference"
                    }
                }) {
                    item { Text(title, Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary) }
                    items(group, key = { it.behavior.name }) { ImpactRow(it, scale) }
                }
            }
            if (locked.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text("Locked tags", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("Each habit needs $min yes days and $min no days with a score.",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                }
                items(locked, key = { it.habit.name }) { LockedHabitRow(it) }
            }
        }
    }
}

@Composable
private fun InsightHeader(sleep: Boolean, end: LocalDate, select: (Boolean) -> Unit, close: () -> Unit) {
    val resources = LocalContext.current.resources
    val art = if (sleep) R.drawable.sleep_horizon else R.drawable.recovery_valley
    val picture = key(art, resources) {
        produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.Default) {
                BitmapFactory.decodeResource(resources, art, BitmapFactory.Options().apply { inSampleSize = 2 })
                    ?.apply { prepareToDraw() }?.asImageBitmap()
            }
        }
    }
    val navy = Color(0xFF15213B)
    Box(Modifier.fillMaxWidth()) {
        // The picture dissolves into the sheet itself, so no edge shows where it ends.
        Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(.62f to Color.Black, .82f to Color.Black.copy(alpha = .45f), 1f to Color.Transparent),
                blendMode = BlendMode.DstIn)
        }) {
            picture.value?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to navy.copy(if (Palette.isDark) .68f else .46f), .5f to navy.copy(.72f), 1f to navy.copy(.72f))))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Box(Modifier.align(Alignment.End).padding(top = 16.dp)) {
                DarkGlass(navy) { GlassIconButton(close) { Icon(Icons.Filled.Close, "Close insights", Modifier.size(20.dp)) } }
            }
            Spacer(Modifier.height(22.dp))
            Text("Insights", style = MaterialTheme.typography.labelLarge, color = Color.White)
            Text(if (sleep) "Sleep score" else "Recovery score",
                style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text("$INSIGHT_DAYS days through ${end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}",
                style = MaterialTheme.typography.bodyMedium, color = Color.White)
            Spacer(Modifier.height(18.dp))
            RubberSegment(listOf("Recovery", "Sleep"), if (sleep) 1 else 0, { select(it == 1) })
        }
    }
}

@Composable
private fun LockedHabitRow(row: RecoveryHabit) {
    var expanded by rememberSaveable(row.habit) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp))
        .background(Palette.surface).semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
        .clickable(role = Role.Button) { expanded = !expanded }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(row.habit.icon(), null, Modifier.size(18.dp), tint = Palette.textSecondary)
            Text(row.habit.short, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            CountChip("No", row.no)
            CountChip("Yes", row.yes)
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Text(row.habit.question, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            val detail = if (row.yes + row.no == 0) "No scored days for this habit yet."
            else "Only days with both a journal answer and a score count."
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}

@Composable
private fun CountChip(label: String, count: Int) {
    val tint = if (count >= JournalInsights.MIN_DAYS_EACH) Palette.accent else Palette.textSecondary
    Text("$label $count", Modifier.background(tint.copy(.09f), RoundedCornerShape(8.dp))
        .padding(horizontal = 7.dp, vertical = 5.dp), color = tint, style = MaterialTheme.typography.labelMedium)
}

private fun differenceTint(delta: Double): Color = when {
    delta > 0 -> if (Palette.isDark) JGood else Color(0xFF126749)
    delta < 0 -> if (Palette.isDark) JBad else Color(0xFFA13B0D)
    else -> Palette.textSecondary
}

@Composable
private fun ImpactRow(impact: BehaviorImpact, scale: Double) {
    val tint = differenceTint(impact.difference)
    val grow = remember { Animatable(0f) }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(impact, scale, reduceMotion) {
        val target = (impact.difference / scale).toFloat()
        if (reduceMotion) grow.snapTo(target) else grow.animateTo(target, tween(360))
    }
    Panel(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(impact.behavior.icon(), null, Modifier.size(18.dp), tint = tint)
            Text(impact.behavior.short, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("%+.1f pts".format(impact.difference), style = MaterialTheme.typography.titleMedium, color = tint)
        }
        val track = Palette.track
        val mark = Palette.textPrimary
        Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(12.dp)) {
            val width = 5.dp.toPx()
            drawLine(track, Offset(0f, center.y), Offset(size.width, center.y), width, StrokeCap.Round)
            if (grow.value != 0f) drawLine(tint, center, center + Offset((center.x - width / 2) * grow.value, 0f), width, StrokeCap.Round)
            drawLine(mark, Offset(center.x, 0f), Offset(center.x, size.height), 2.dp.toPx())
        }
        Text("Yes %.1f%% (%d days) · No %.1f%% (%d days)".format(
            impact.withAvg, impact.withDays, impact.withoutAvg, impact.withoutDays),
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        impact.relativeChange?.let { change ->
            Text("%+.1f%% relative to no days".format(change), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}
