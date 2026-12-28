package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.watchtracker.ui.components.MetricSpec
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.width
import dev.watchtracker.ui.components.hairline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.StressContext
import dev.watchtracker.domain.StressLevel
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.sin

private val weekdayName = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val pastDay = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

/**
 * The stress monitor: the daily timeline, the level on a Calm to High scale with your usual range,
 * the balance of the waking day, 30 days as a line and a month calendar,
 * then guided breathing. Everything follows the newest reading and ticks over each minute.
 */
internal fun LazyListScope.stressDetail(
    state: UiState,
    day: DayMetrics,
    zone: ZoneId,
    onSelectDate: (LocalDate) -> Unit,
    onOpenCoach: () -> Unit,
    onBreathe: (BreathingMode) -> Unit,
    addTrends: LazyListScope.() -> Unit,
) {
    val stress = day.stress
    val isToday = day.date == LocalDate.now(zone)
    if (stress != null) {
        metricItem(key = "stress_day") {
            val now = rememberMinuteTicker()
            var part by rememberSaveable(day.date) { mutableStateOf<DayPart?>(null) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StressDayChart(day, stress, zone, now, part) { part = null }
                val parts = remember(stress, day.date) { StressMath.parts(stress, day.date, zone) }
                if (parts.isNotEmpty()) {
                    val current = if (isToday) DayPart.at(now.atZone(zone).hour) else null
                    DayPartTiles(parts, current, part, zone) { part = it }
                }
            }
        }
    }
    metricItem(key = "stress_hero") {
        val now = rememberMinuteTicker()
        var driversOpen by rememberSaveable(day.date) { mutableStateOf(false) }
        // Today is held against typical days up to this time; a past day against whole days.
        val cutoff = if (isToday) java.time.LocalTime.now(zone) else null
        val usual = remember(state.days, day.date, cutoff?.hour, cutoff?.minute) { StressMath.usualStress(state.days, day.date, cutoff, zone) }
        val avg = stress?.let { StressMath.awakeAverage(it) ?: it.average }
        val latest = stress?.points?.maxOfOrNull { it.time }
        val updated = when {
            latest == null -> ""
            isToday -> StressMath.updatedLabel(latest, now)
            else -> "Day average, ${day.date.format(pastDay)}"
        }
        StressHero(
            avg = avg,
            now = if (isToday) stress?.let { StressMath.nowLevel(it) } else null,
            usual = usual,
            line = avg?.let { StressMath.compareLine(it, usual, day.date, isToday) },
            updated = updated,
            onChange = if (avg != null && usual != null) ({ driversOpen = true }) else null,
        )
        if (driversOpen && avg != null && usual != null) {
            val drivers = remember(state.days, day) { stressDrivers(state.days, day, zone) }
            StressDriversSheet(avg, usual, isToday, drivers, onAsk = { driversOpen = false; onOpenCoach() }, onDismiss = { driversOpen = false })
        }
    }
    if (stress != null) {
        metricItem(key = "stress_levels") {
            val cutoff = if (isToday) java.time.LocalTime.now(zone) else null
            val typical = remember(state.days, day.date, cutoff?.hour) { StressMath.typicalBands(state.days, day.date, cutoff, zone) }
            val high = remember(stress) { StressMath.longestRun(stress.points, StressLevel.HIGH) }
            TimeInLevelsCard(StressMath.bandMinutes(stress), typical, isToday, high, zone)
        }
        metricItem(key = "stress_ask") { AskAtomPill(onOpenCoach, Modifier.fillMaxWidth().padding(top = 4.dp)) }
    }
    if (state.days.any { it.stress != null }) {
        addTrends()
        metricItem(key = "stress_history_title") { StressTitle("Last 30 days") }
        metricItem(key = "stress_history") { StressHistory(state.days, day.date) }
        metricItem(key = "stress_calendar") { StressCalendar(state.days, day.date, LocalDate.now(zone), onSelectDate) }
    }
    metricItem(key = "stress_breathe_title") {
        StressTitle("Breathe", androidx.compose.ui.text.AnnotatedString("Follow the shape at your own pace"))
    }
    val suggested = stress?.let { StressMath.nowLevel(it) ?: it.average }?.let { if (it >= 1.5) BreathingMode.RELAX else null }
    BreathingMode.entries.forEach { mode ->
        metricItem(key = "stress_breathe_${mode.name}") { SessionRow(mode, suggested == mode) { onBreathe(mode) } }
    }
}

// ---------------------------------------------------------------------------------------------
// Guided breathing.
// ---------------------------------------------------------------------------------------------

internal val stressTrends = run {
    val spectrum = listOf(Color(0xFF00BBA7), Color(0xFFD7BC00), Color(0xFFF57064))
    val teal = listOf(Color(0xFF28BAA7), Color(0xFF38B6B2))
    fun reading(name: String, pick: (DayMetrics) -> Double?) = MetricSpec(
        name, "", pick, spectrum, format = ::oneDp, fixed = 0.0..3.0, higherIsBetter = false,
    )
    listOf(
        DetailTrend(reading("Stress score") { it.stressReading() }, Icons.Outlined.Speed, spectrum),
        DetailTrend(reading("Non-activity stress") { day ->
            day.stress?.let { StressMath.awakeAverage(it) }
        }, Icons.Outlined.SelfImprovement, teal),
        DetailTrend(reading("Sleep stress") { day ->
            day.stress?.points?.filter { it.context == StressContext.SLEEP }?.takeIf { it.isNotEmpty() }?.map { it.level }?.average()
        }, Icons.Outlined.Bedtime, teal),
        DetailTrend(reading("Peak awake") { day ->
            day.stress?.points?.asSequence()?.filter { it.context == StressContext.OTHER }?.maxOfOrNull { it.level }
        }, Icons.Outlined.MonitorHeart, teal),
    )
}

enum class BreathingMode(
    val title: String,
    val inhaleSeconds: Int,
    val exhaleSeconds: Int,
    val colors: List<Color>,
) {
    RELAX("Increase relaxation", 4, 6, listOf(Color(0xFF2E5A6B), Color(0xFF15262D))),
    ALERT("Increase alertness", 2, 2, listOf(Color(0xFF6B7A3A), Color(0xFF22280F))),
    BOX("Box breathing", 4, 4, listOf(Color(0xFF5A3E6B), Color(0xFF1F1626))),
}

/** What each pace is for, in one line. */
private val BreathingMode.purpose: String get() = when (this) {
    BreathingMode.RELAX -> "Long exhales settle a racing mind"
    BreathingMode.ALERT -> "Quick, even breaths to wake up"
    BreathingMode.BOX -> "Equal counts to steady your focus"
}

internal enum class BreathPhase(val label: String) {
    IN("Breathe in"), FULL("Hold"), OUT("Breathe out"), EMPTY("Hold"),
}

internal val BreathingMode.holdSeconds get() = if (this == BreathingMode.BOX) 4 else 0
internal val BreathingMode.cycleSeconds get() = inhaleSeconds + exhaleSeconds + 2 * holdSeconds
internal val BreathingMode.durationSeconds get() = if (this == BreathingMode.BOX) 128 else 120

internal fun BreathingMode.phaseAt(seconds: Int): BreathPhase {
    val current = seconds % cycleSeconds
    return when {
        current < inhaleSeconds -> BreathPhase.IN
        current < inhaleSeconds + holdSeconds -> BreathPhase.FULL
        current < inhaleSeconds + holdSeconds + exhaleSeconds -> BreathPhase.OUT
        else -> BreathPhase.EMPTY
    }
}

private fun BreathingMode.openness(elapsedMs: Int): Float {
    val time = (elapsedMs % (cycleSeconds * 1000)) / 1000f
    val fraction = when (phaseAt(elapsedMs / 1000)) {
        BreathPhase.IN -> time / inhaleSeconds
        BreathPhase.FULL -> 1f
        BreathPhase.OUT -> 1f - (time - inhaleSeconds - holdSeconds) / exhaleSeconds
        BreathPhase.EMPTY -> 0f
    }
    return FastOutSlowInEasing.transform(fraction.coerceIn(0f, 1f))
}

/**
 * A breathing session as a row, like Apple's Mindfulness: a flower of soft petals that opens and
 * closes at the session's own pace, the name, what it's for and the rhythm, and a start button.
 */
@Composable
private fun SessionRow(mode: BreathingMode, suggested: Boolean, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    val tint = mode.colors.first()
    val cycle = mode.cycleSeconds * 1000
    val reduceMotion = rememberReduceMotion()
    val breath = remember(mode) { Animatable(.6f) }
    // One full breath shows the rhythm, then the flower rests half open.
    LaunchedEffect(mode, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        breath.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
        breath.animateTo(0f, keyframes {
            durationMillis = cycle
            0f at 0 using FastOutSlowInEasing
            1f at mode.inhaleSeconds * 1000 using LinearEasing
            if (mode.holdSeconds > 0) {
                1f at (mode.inhaleSeconds + mode.holdSeconds) * 1000
                0f at (cycle - mode.holdSeconds * 1000)
            }
            0f at cycle
        })
        breath.animateTo(.6f, tween(1200, easing = FastOutSlowInEasing))
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp)
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Start ${mode.title.lowercase(Locale.US)}", onClick = onClick)
            .pressSquish(0.98f)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(tint.copy(alpha = if (Palette.isDark) 0.35f else 0.14f)), contentAlignment = Alignment.Center) {
            val petal = if (Palette.isDark) lerp(tint, Color.White, 0.55f) else tint
            Canvas(Modifier.size(48.dp)) {
                val open = breath.value
                val c = Offset(size.width / 2, size.height / 2)
                val r = size.minDimension * (0.16f + 0.12f * open)
                val reach = size.minDimension * (0.06f + 0.16f * open)
                for (i in 0 until 6) {
                    val a = Math.toRadians(i * 60.0 + open * 30.0)
                    val p = Offset(c.x + (kotlin.math.cos(a) * reach).toFloat(), c.y + (kotlin.math.sin(a) * reach).toFloat())
                    drawCircle(petal.copy(alpha = 0.32f), r, p)
                }
                drawCircle(petal.copy(alpha = 0.55f), r * 0.7f, c)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(mode.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (suggested) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Suggested now",
                        Modifier.clip(RoundedCornerShape(50)).background(Palette.accent.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, color = Palette.accent, maxLines = 1,
                    )
                }
            }
            Text(mode.purpose, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (mode == BreathingMode.BOX) "4s in, hold, out, hold · 2m 8s"
                else "${mode.inhaleSeconds}s in, ${mode.exhaleSeconds}s out · 2 min",
                style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
        }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(38.dp).clip(CircleShape).background(Palette.textPrimary), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = Palette.background)
        }
    }
}

/** Use the same elapsed time for cues, the drawing and the countdown, including after pause. */
@Composable
fun BreathingScreen(mode: BreathingMode, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val haptics = LocalHapticFeedback.current
    var paused by rememberSaveable(mode) { mutableStateOf(false) }
    var elapsed by rememberSaveable(mode) { mutableIntStateOf(0) }
    val seconds by remember(mode) { derivedStateOf { elapsed / 1000 } }
    val remaining = mode.durationSeconds - seconds
    val finished = remaining == 0
    val phase = mode.phaseAt(seconds)
    val breaths = seconds / mode.cycleSeconds
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { paused = true }
    LaunchedEffect(mode, paused) {
        if (paused || finished) return@LaunchedEffect
        val base = elapsed
        val start = withFrameNanos { it }
        while (elapsed < mode.durationSeconds * 1000) {
            val passed = withFrameNanos { (it - start) / 1_000_000L }
            elapsed = minOf(mode.durationSeconds * 1000L, base + passed).toInt()
        }
    }
    LaunchedEffect(phase, paused, finished) {
        if (!paused) haptics.performHapticFeedback(
            if (phase == BreathPhase.IN || finished) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
        )
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(mode.colors)).safeDrawingPadding()
        .padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.align(Alignment.Start)) {
            DarkGlass(mode.colors.first()) { GlassIconButton(onClose) { Icon(Icons.Filled.Close, "End session") } }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(mode.title, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.86f))
            Spacer(Modifier.height(26.dp))
            Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val open = mode.openness(elapsed)
                    val r = size.minDimension * (0.19f + 0.09f * open)
                    val reach = size.minDimension * (0.08f + 0.13f * open)
                    for (i in 0 until 6) {
                        val angle = Math.toRadians(i * 60.0 + open * 30.0)
                        drawCircle(Color.White.copy(alpha = 0.12f), r, center + Offset(
                            (kotlin.math.cos(angle) * reach).toFloat(), (sin(angle) * reach).toFloat()))
                    }
                    drawCircle(mode.colors.last().copy(alpha = 0.65f), size.minDimension * 0.23f)
                }
                Text(when {
                    finished -> "Done"
                    paused -> "Paused"
                    else -> phase.label
                }, style = MaterialTheme.typography.titleLarge, color = Color.White)
            }
            Spacer(Modifier.height(24.dp))
            Text(if (finished) "Session complete" else "%d:%02d".format(Locale.US, remaining / 60, remaining % 60),
                style = if (finished) MaterialTheme.typography.headlineSmall
                    else TextStyle(fontFamily = Condensed, fontSize = 40.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White)
            Text(if (breaths == 1) "1 breath" else "$breaths breaths", style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f))
        }
        Button({ if (finished) onClose() else paused = !paused }, Modifier.ownRow(), tint = Color.White, ink = mode.colors.last()) {
            Text(if (finished) "Done" else if (paused) "Resume" else "Pause", style = MaterialTheme.typography.titleMedium)
        }
    }
}
