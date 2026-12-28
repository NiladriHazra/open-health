package dev.watchtracker.ui.buddies

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiState
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.BuddyThread
import dev.watchtracker.domain.buddy.Cadence
import dev.watchtracker.domain.buddy.GroupGoal
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A metric a group can aim at: how to show it and the range a target can sit in. */
private data class GoalMetric(
    val key: String,
    val label: String,
    val unit: String,
    val icon: ImageVector,
    val color: Color,
    val range: ClosedFloatingPointRange<Double>,
    val step: Double,
    val lowerIsBetter: Boolean = false,
) {
    fun format(v: Double): String = when {
        step >= 1 && v >= 1000 -> "%,d".format(Locale.US, v.roundToInt())
        step >= 1 -> v.roundToInt().toString()
        else -> String.format(Locale.US, "%.1f", v)
    }
    fun snap(v: Double) = ((v / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
}

private val METRICS = listOf(
    GoalMetric("sleep_hours", "Sleep", "h", Icons.Outlined.Bedtime, Color(0xFF8E7CF0), 5.0..10.0, 0.5),
    GoalMetric("steps", "Steps", "steps", Icons.AutoMirrored.Outlined.DirectionsWalk, Color(0xFF2BB673), 3000.0..20000.0, 500.0),
    GoalMetric("recovery", "Recovery", "%", Icons.Outlined.Bolt, Color(0xFF2F9E6E), 30.0..95.0, 5.0),
    GoalMetric("strain", "Strain", "", Icons.Outlined.Speed, Color(0xFF3B82F6), 4.0..18.0, 1.0),
    GoalMetric("resting_hr", "Resting HR", "bpm", Icons.Outlined.FavoriteBorder, Color(0xFFE5484D), 45.0..80.0, 1.0, lowerIsBetter = true),
    GoalMetric("hrv", "HRV", "ms", Icons.Outlined.MonitorHeart, Color(0xFF8B7CF6), 20.0..120.0, 5.0),
    GoalMetric("active_kcal", "Active kcal", "kcal", Icons.Outlined.LocalFireDepartment, Color(0xFFF2803A), 200.0..1200.0, 50.0),
    GoalMetric("stress", "Stress", "", Icons.Outlined.SelfImprovement, Color(0xFFD9871E), 0.5..2.5, 0.1, lowerIsBetter = true),
)

/** A ready-made goal: fills in the measure, the team and name ideas. */
private data class Starter(
    val title: String,
    val objective: String,
    val icon: ImageVector,
    val color: AtomColor,
    val metric: String,
    val target: Double?,
    val team: List<String>,
    val names: List<String>,
    val weeks: Int,
)

private val STARTERS = listOf(
    Starter("Sleep 7 hours", "Sleep 7 hours every night", Icons.Outlined.Bedtime, AtomColor.LAVENDER, "sleep_hours", 7.0, listOf("atom", "sleep", "mind"), listOf("Sleep Squad", "Lights Out Club", "Night Owls Anonymous"), 4),
    Starter("Lose weight", "Lose 4 kg and keep my energy up", Icons.Outlined.MonitorWeight, AtomColor.MINT, "active_kcal", 500.0, listOf("atom", "diet", "fitness"), listOf("Cut Season", "Lean Team", "Fresh Start"), 12),
    Starter("More energy", "Wake up with energy most days", Icons.Outlined.WbSunny, AtomColor.LEMON, "recovery", 65.0, listOf("atom", "sleep", "diet"), listOf("Energy Reset", "Battery Club", "Morning People"), 4),
    Starter("Get fitter", "Train 3 times a week without burning out", Icons.Outlined.FitnessCenter, AtomColor.PEACH, "strain", 11.0, listOf("atom", "fitness", "heart"), listOf("Training Camp", "Gym Crew", "Engine Room"), 12),
    Starter("Calmer days", "Feel less stressed during the day", Icons.Outlined.SelfImprovement, AtomColor.BLUSH, "stress", 1.0, listOf("atom", "mind", "sleep"), listOf("Calm Corner", "Unwind Club", "Slow Lane"), 4),
    Starter("Eat better", "Eat enough protein and fewer late snacks", Icons.Outlined.Restaurant, AtomColor.MINT, "", null, listOf("atom", "diet"), listOf("Kitchen Table", "Good Fuel", "Plate Club"), 4),
    Starter("Walk more", "Walk 10,000 steps a day", Icons.AutoMirrored.Outlined.DirectionsWalk, AtomColor.SKY, "steps", 10000.0, listOf("atom", "fitness"), listOf("Step Squad", "10K Club", "Long Way Round"), 4),
    Starter("Healthier heart", "Bring my resting heart rate down", Icons.Outlined.FavoriteBorder, AtomColor.SLATE, "resting_hr", 58.0, listOf("atom", "heart", "fitness"), listOf("Heart Club", "Steady Beat", "Low and Slow"), 12),
)

private val SPANS = listOf(14 to "2 weeks", 30 to "1 month", 90 to "3 months", 0 to "Open")

private enum class Step(val title: String, val hint: String) {
    GOAL("What are we working toward?", "Say it the way you'd say it to a friend"),
    MEASURE("How will we know?", "Pick a number your watch tracks, or skip it"),
    WHEN("When, and how often?", "Your buddies check in on their own"),
    TEAM("Who's on the team?", "They'll talk to each other to get you there"),
    NAME("Name your group", "Here's how it'll look"),
}

/**
 * Starting a group, one question at a time, in the Biology tab's style: soft shadowed cards,
 * ringed icons, big numbers. Goal (type it, or pick a starter that fills the rest), how it's
 * measured (metric cards showing where you are now, then a big target with a draggable ruler),
 * when and how often (a draggable timeline with real dates, check-in cards), the team (big
 * buddy faces, suggested ones marked) and a name with a live preview of the goal card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateGroupFlow(ai: AiState, actions: BuddyActions, editing: BuddyThread? = null, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val g = editing?.goal
    // Editing an existing group starts from what it has; its deadline is kept unless the span changes.
    val initialSpan = g?.deadline?.let { d ->
        val days = java.time.temporal.ChronoUnit.DAYS.between(g.start, d).toInt()
        SPANS.map { it.first }.filter { it > 0 }.minByOrNull { abs(it - days) } ?: 30
    } ?: if (g != null) 0 else 30
    var step by rememberSaveable { mutableStateOf(Step.GOAL) }
    var forward by remember { mutableStateOf(true) }
    var objective by rememberSaveable { mutableStateOf(g?.objective.orEmpty()) }
    var why by rememberSaveable { mutableStateOf(g?.why.orEmpty()) }
    var starter by rememberSaveable { mutableStateOf<String?>(null) }
    var metric by rememberSaveable { mutableStateOf(g?.metric.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(g?.target) }
    var span by rememberSaveable { mutableStateOf(initialSpan) }
    var cadence by rememberSaveable { mutableStateOf(g?.cadence ?: Cadence.DAILY) }
    var team by rememberSaveable { mutableStateOf(editing?.buddyIds ?: listOf(Buddies.ATOM)) }
    var name by rememberSaveable { mutableStateOf(editing?.title.orEmpty()) }
    val chosen = STARTERS.firstOrNull { it.title == starter }

    fun go(to: Step) {
        forward = to.ordinal > step.ordinal
        step = to
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    fun back() = if (step == Step.GOAL) onDismiss() else go(Step.entries[step.ordinal - 1])
    BackHandler { back() }

    val canNext = when (step) {
        Step.GOAL -> objective.isNotBlank()
        Step.TEAM -> team.size >= 2
        else -> true
    }
    Box(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            // Top: back, step progress, close.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back") { back() }
                Row(Modifier.weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Step.entries.forEach { s ->
                        val on by animateColorAsState(if (s.ordinal <= step.ordinal) Palette.textPrimary else Palette.track, tween(300), label = "seg")
                        Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(50)).background(on))
                    }
                }
                CircleIcon(Icons.Filled.Close, "Close") { onDismiss() }
            }
            AnimatedContent(
                step,
                Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 4 * dir } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 4 * dir } + fadeOut(tween(180)))
                },
                label = "step",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp)) {
                    Text("Step ${s.ordinal + 1} of ${Step.entries.size}", style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                    Spacer(Modifier.height(6.dp))
                    Text(s.title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp), color = Palette.textPrimary)
                    Text(s.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Spacer(Modifier.height(22.dp))
                    when (s) {
                        Step.GOAL -> GoalStep(objective, { objective = it; if (chosen != null && it != chosen.objective) starter = null }, why, { why = it }, starter) { st ->
                            starter = st.title; objective = st.objective; metric = st.metric; target = st.target
                            span = if (st.weeks >= 12) 90 else 30; team = st.team.filter { id -> ai.buddy(id) != null }.ifEmpty { listOf(Buddies.ATOM) }
                            name = st.names.first()
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        Step.MEASURE -> MeasureStep(metric, target, actions, { metric = it; target = METRICS.firstOrNull { m -> m.key == it }?.let { m -> target?.let(m::snap) ?: defaultTarget(m, actions) } }) { target = it }
                        Step.WHEN -> WhenStep(span, { span = it }, cadence) { cadence = it }
                        Step.TEAM -> TeamStep(ai, team, chosen?.team.orEmpty()) { id -> team = if (id in team) team - id else team + id }
                        Step.NAME -> NameStep(name, { name = it }, (chosen?.names ?: listOf(defaultName(objective), "The Team", "Project Me")).distinct()) {
                            GoalCardPreview(goalOf(objective, why, metric, target, span, cadence), team.mapNotNull { ai.buddy(it) }, name.ifBlank { defaultName(objective) }, actions)
                        }
                    }
                }
            }
            // Bottom: one clear action.
            val last = step == Step.NAME
            val label = when {
                step == Step.TEAM && team.size < 2 -> "Pick at least 2 buddies"
                step == Step.GOAL && objective.isBlank() -> "Type or pick a goal"
                step == Step.MEASURE && metric.isBlank() -> "Skip, no number"
                last -> if (editing != null) "Save changes" else "Start group"
                else -> "Continue"
            }
            Button(
                onClick = {
                        if (last) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            val fresh = goalOf(objective, why, metric, target, span, cadence)
                            if (editing != null && g != null) {
                                val goal = fresh.copy(start = g.start, deadline = if (span == initialSpan) g.deadline else fresh.deadline)
                                actions.updateGroup(editing.copy(title = name.trim().ifBlank { defaultName(objective) }, buddyIds = team, goal = goal))
                            } else {
                                actions.createGroup(name.trim().ifBlank { defaultName(objective) }, team, fresh)
                            }
                            onDismiss()
                        } else go(Step.entries[step.ordinal + 1])
                },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().heightIn(min = 56.dp),
                enabled = canNext,
            ) { Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)) }
        }
    }
}

private fun goalOf(objective: String, why: String, metric: String, target: Double?, span: Int, cadence: Cadence) =
    GroupGoal(objective.trim(), why.trim(), metric, target.takeIf { metric.isNotBlank() }, LocalDate.now(), if (span > 0) LocalDate.now().plusDays(span.toLong()) else null, cadence)

private fun defaultName(objective: String) = objective.trim().split(" ").take(3).joinToString(" ").replaceFirstChar { it.uppercase() }.ifBlank { "New group" }

private fun defaultTarget(m: GoalMetric, actions: BuddyActions): Double {
    val now = actions.goalProgress(m.key) ?: return m.snap((m.range.start + m.range.endInclusive) / 2)
    // A nudge from where they are, in the right direction.
    return m.snap(if (m.lowerIsBetter) now * 0.92 else now * 1.15)
}

// ---- Steps ---------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalStep(objective: String, onObjective: (String) -> Unit, why: String, onWhy: (String) -> Unit, picked: String?, onStarter: (Starter) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (objective.isBlank()) runCatching { focus.requestFocus() } }
    // The goal, written big, like a title you're about to commit to.
    BasicTextField(
        objective, { onObjective(it.take(90)) },
        Modifier.fillMaxWidth().focusRequester(focus),
        textStyle = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 32.sp, color = Palette.textPrimary),
        cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        decorationBox = { inner ->
            Column {
                Box {
                    if (objective.isEmpty()) Text("I want to...", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp), color = Palette.textMuted)
                    inner()
                }
                Spacer(Modifier.height(10.dp))
                val line by animateColorAsState(if (objective.isNotEmpty()) Palette.accent else Palette.track, label = "line")
                Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)).background(line))
            }
        },
    )
    AnimatedVisibility(objective.isNotBlank(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column(Modifier.padding(top = 18.dp)) {
            Text("Why it matters to you", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            ChipCarousel(listOf("More energy for work", "Feel good in my body", "Doctor's advice", "Be there for family", "Perform better"), why) { r ->
                onWhy(if (why == r) "" else r)
            }
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                why, { onWhy(it.take(160)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                cursorBrush = SolidColor(Palette.accent),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface).padding(horizontal = 16.dp, vertical = 14.dp)) {
                        if (why.isEmpty()) Text("Or say it in your own words", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                        inner()
                    }
                },
            )
        }
    }
    Spacer(Modifier.height(26.dp))
    Text("Or start from one", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
    Spacer(Modifier.height(10.dp))
    STARTERS.chunked(2).forEach { row ->
        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { st -> StarterCard(st, st.title == picked, Modifier.weight(1f)) { onStarter(st) } }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun StarterCard(st: Starter, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = Color(st.color.hex)
    val shape = RoundedCornerShape(26.dp)
    val lift by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 400f), label = "lift")
    Column(
        modifier.scale(1f + 0.02f * lift).shadow((3 + 5 * lift).dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape)
            .background(Palette.surface).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val w = 4.dp.toPx()
                drawArc(tint.copy(alpha = 0.22f), 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
                if (lift > 0f) drawArc(tint, -90f, 360f * lift, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
            }
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
                Icon(st.icon, null, Modifier.size(17.dp), tint = tint.copy(red = tint.red * 0.5f, green = tint.green * 0.5f, blue = tint.blue * 0.5f))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(st.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        Text(st.objective, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MeasureStep(metric: String, target: Double?, actions: BuddyActions, onMetric: (String) -> Unit, onTarget: (Double) -> Unit) {
    val m = METRICS.firstOrNull { it.key == metric }
    AnimatedVisibility(m != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        if (m != null) TargetPicker(m, target ?: defaultTarget(m, actions), actions.goalProgress(m.key), onTarget)
    }
    Spacer(Modifier.height(if (m != null) 18.dp else 0.dp))
    METRICS.chunked(2).forEach { row ->
        Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { x ->
                val now = actions.goalProgress(x.key)
                MetricCard(x, now, x.key == metric, Modifier.weight(1f)) { onMetric(if (x.key == metric) "" else x.key) }
            }
        }
    }
}

@Composable
private fun MetricCard(m: GoalMetric, now: Double?, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(40.dp)
    val border by animateColorAsState(if (on) m.color else Color.Transparent, label = "b")
    Row(
        modifier.shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface)
            .then(if (on) Modifier.background(m.color.copy(alpha = 0.08f)) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(m.color.copy(alpha = if (on) 1f else 0.14f)), contentAlignment = Alignment.Center) {
            Icon(if (on) Icons.Filled.Check else m.icon, null, Modifier.size(19.dp), tint = if (on) Color.White else m.color)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(m.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(now?.let { "Now ${m.format(it)} ${m.unit}".trim() } ?: "No data yet", style = MaterialTheme.typography.labelSmall, color = if (on) border else Palette.textMuted, maxLines = 1)
        }
    }
}

/**
 * The target, big, with minus and plus, over a ruler: small ticks across the range, a tick for
 * where you are now, and the target as a tall accent tick you can drag. Haptic tick per step.
 */
@Composable
private fun TargetPicker(m: GoalMetric, target: Double, now: Double?, onTarget: (Double) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(30.dp)
    val measurer = rememberTextMeasurer()
    val muted = Palette.textMuted
    val track = Palette.track
    val ink = Palette.textPrimary
    fun set(v: Double) { val s = m.snap(v); if (s != target) { onTarget(s); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
    Column(Modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Target ${m.label.replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircleIcon(Icons.Filled.Remove, "Less") { set(target - m.step) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                Text(m.format(target), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 56.sp), color = Palette.textPrimary)
                if (m.unit.isNotBlank()) Text(" ${m.unit}", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
            }
            CircleIcon(Icons.Filled.Add, "More") { set(target + m.step) }
        }
        now?.let {
            val diff = target - it
            val better = if (m.lowerIsBetter) diff < 0 else diff > 0
            Text(
                when {
                    abs(diff) < m.step / 2 -> "That's where you are now, so we'll hold it"
                    better -> "${if (diff > 0) "Up" else "Down"} from ${m.format(it)} now"
                    else -> "Easier than your ${m.format(it)} now, a good start"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = m.color,
            )
        }
        Spacer(Modifier.height(14.dp))
        val span = m.range.endInclusive - m.range.start
        Canvas(
            Modifier.fillMaxWidth().height(54.dp)
                .pointerInput(m.key) { detectTapGestures { o -> set(m.range.start + (o.x / size.width) * span) } }
                .pointerInput(m.key) { detectHorizontalDragGestures { change, _ -> change.consume(); set(m.range.start + (change.position.x / size.width).coerceIn(0f, 1f) * span) } },
        ) {
            val n = 40
            val y0 = 14.dp.toPx()
            for (i in 0..n) {
                val x = size.width * i / n
                val h = if (i % 5 == 0) 14.dp.toPx() else 8.dp.toPx()
                drawLine(track, Offset(x, y0 + 14.dp.toPx() - h), Offset(x, y0 + 14.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            }
            fun x(v: Double) = ((v - m.range.start) / span * size.width).toFloat().coerceIn(0f, size.width)
            now?.let {
                drawLine(muted, Offset(x(it), y0 - 2.dp.toPx()), Offset(x(it), y0 + 14.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
                val t = measurer.measure("Now", TextStyle(fontSize = 10.sp, color = muted))
                drawText(t, topLeft = Offset((x(it) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), y0 + 18.dp.toPx()))
            }
            val tx = x(target)
            drawRoundRect(m.color, Offset(tx - 2.5.dp.toPx(), 0f), Size(5.dp.toPx(), y0 + 16.dp.toPx()), CornerRadius(3.dp.toPx()))
            drawCircle(m.color, 6.dp.toPx(), Offset(tx, 0f + 4.dp.toPx()))
            val l = measurer.measure(m.format(m.range.start), TextStyle(fontSize = 10.sp, color = muted))
            val r = measurer.measure(m.format(m.range.endInclusive), TextStyle(fontSize = 10.sp, color = muted))
            drawText(l, topLeft = Offset(0f, size.height - l.size.height))
            drawText(r, topLeft = Offset(size.width - r.size.width, size.height - r.size.height))
            val tl = measurer.measure("Target", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ink))
            drawText(tl, topLeft = Offset((tx - tl.size.width / 2).coerceIn(l.size.width + 6f, size.width - r.size.width - tl.size.width - 6f), size.height - tl.size.height))
        }
    }
}

@Composable
private fun WhenStep(span: Int, onSpan: (Int) -> Unit, cadence: Cadence, onCadence: (Cadence) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    val shape = RoundedCornerShape(30.dp)
    val idx = SPANS.indexOfFirst { it.first == span }.coerceAtLeast(0)
    val knob = remember { Animatable(idx.toFloat()) }
    LaunchedEffect(idx) { knob.animateTo(idx.toFloat(), spring(dampingRatio = 0.65f, stiffness = 300f)) }
    val track = Palette.track
    val accent = Palette.accent
    val knobFill = if (Palette.isDark) Color(0xFFF4F5F7) else Color.White
    Column(Modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(shape).background(Palette.surface).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp), tint = accent)
            Spacer(Modifier.width(8.dp))
            Text(if (span > 0) "Done by ${fmt.format(LocalDate.now().plusDays(span.toLong()))}" else "No end date, keep going", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        }
        Text(if (span > 0) "${SPANS[idx].second} from today" else "We'll keep checking in until you stop", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Spacer(Modifier.height(18.dp))
        fun pick(i: Int) { if (SPANS[i].first != span) { onSpan(SPANS[i].first); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
        Canvas(
            Modifier.fillMaxWidth().height(28.dp)
                .pointerInput(Unit) { detectTapGestures { o -> pick(((o.x / size.width) * (SPANS.size - 1)).roundToInt().coerceIn(0, SPANS.lastIndex)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); pick(((c.position.x / size.width) * (SPANS.size - 1)).roundToInt().coerceIn(0, SPANS.lastIndex)) } },
        ) {
            val y = size.height / 2
            val pad = 14.dp.toPx()
            val w = size.width - pad * 2
            drawLine(track, Offset(pad, y), Offset(pad + w, y), 6.dp.toPx(), StrokeCap.Round)
            drawLine(accent, Offset(pad, y), Offset(pad + w * knob.value / (SPANS.size - 1), y), 6.dp.toPx(), StrokeCap.Round)
            SPANS.indices.forEach { i -> drawCircle(if (i <= knob.value + 0.01f) accent else track, 5.dp.toPx(), Offset(pad + w * i / (SPANS.size - 1), y)) }
            val c = Offset(pad + w * knob.value / (SPANS.size - 1), y)
            drawCircle(Color.Black.copy(alpha = 0.12f), 12.dp.toPx(), c + Offset(0f, 1.5.dp.toPx()))
            drawCircle(knobFill, 12.dp.toPx(), c)
            drawCircle(accent, 9.5.dp.toPx(), c, style = Stroke(2.6.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            SPANS.forEachIndexed { i, (_, l) ->
                Text(l, Modifier.weight(1f).clickable { pick(i) }, style = MaterialTheme.typography.labelMedium, color = if (i == idx) Palette.textPrimary else Palette.textMuted,
                    textAlign = when (i) { 0 -> TextAlign.Start; SPANS.lastIndex -> TextAlign.End; else -> TextAlign.Center })
            }
        }
    }
    Spacer(Modifier.height(22.dp))
    Text("Check-ins", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textSecondary)
    Spacer(Modifier.height(10.dp))
    listOf(
        Triple(Cadence.DAILY, "Every morning", "The team reviews last night and sets today's one step"),
        Triple(Cadence.WEEKLY, "Once a week", "A progress review against the target every 7 days"),
        Triple(Cadence.NONE, "Only when I ask", "They speak when you message the group"),
    ).forEach { (c, title, body) ->
        val on = c == cadence
        val cs = RoundedCornerShape(26.dp)
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp).shadow(if (on) 6.dp else 3.dp, cs, ambientColor = Color.Black.copy(alpha = 0.06f)).clip(cs).background(Palette.surface)
                .clickable(role = Role.Button) { onCadence(c); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) accent else accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(when (c) { Cadence.DAILY -> Icons.Outlined.WbSunny; Cadence.WEEKLY -> Icons.Outlined.CalendarMonth; Cadence.NONE -> Icons.Outlined.NotificationsNone }, null, Modifier.size(19.dp), tint = if (on) Color.White else accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) Palette.textPrimary else Palette.track), contentAlignment = Alignment.Center) {
                if (on) Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = Palette.background)
            }
        }
    }
}

@Composable
private fun TeamStep(ai: AiState, team: List<String>, suggested: List<String>, onToggle: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    ai.buddies.chunked(3).forEach { row ->
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { b ->
                val on = b.id in team
                val tint = Color(b.color.hex)
                val pop by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "pop")
                val shape = RoundedCornerShape(28.dp)
                val ring by animateColorAsState(if (on) tint else Color.Transparent, tween(220), label = "ring")
                Column(
                    Modifier.weight(1f).scale(1f + 0.03f * pop).shadow((2 + 6 * pop).dp, shape, ambientColor = tint.copy(alpha = 0.35f), spotColor = tint.copy(alpha = 0.35f), clip = false)
                        .background(Palette.surface, shape)
                        .border(2.dp, ring, shape)
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, role = Role.Button) { onToggle(b.id); haptics.performHapticFeedback(if (on) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress) }
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        // A soft halo in the buddy's colour behind the face when it's on the team.
                        Box(Modifier.size(64.dp).scale(0.6f + 0.4f * pop).clip(CircleShape).background(tint.copy(alpha = 0.22f * pop)))
                        LivelyBuddy(b, 50.dp, if (on) BuddyActivity.CHEERING else BuddyActivity.REST)
                        Box(
                            Modifier.align(Alignment.TopEnd).size(22.dp).scale(pop).clip(CircleShape).background(tint).border(2.dp, Palette.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = Color.White) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(b.name.removeSuffix(" Buddy"), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1)
                    Text(
                        when { on -> "On the team"; b.id in suggested -> "Suggested"; else -> b.role },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (on || b.id in suggested) FontWeight.SemiBold else FontWeight.Normal),
                        color = when { on -> tint.copy(red = tint.red * 0.6f, green = tint.green * 0.6f, blue = tint.blue * 0.6f); b.id in suggested -> Palette.accent; else -> Palette.textSecondary },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameStep(name: String, onName: (String) -> Unit, ideas: List<String>, preview: @Composable () -> Unit) {
    BasicTextField(
        name, { onName(it.take(30)) },
        Modifier.fillMaxWidth(),
        textStyle = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, color = Palette.textPrimary),
        singleLine = true, cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(),
        decorationBox = { inner ->
            Column {
                Box {
                    if (name.isEmpty()) Text("Group name", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp), color = Palette.textMuted)
                    inner()
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)).background(if (name.isNotEmpty()) Palette.accent else Palette.track))
            }
        },
    )
    Spacer(Modifier.height(12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ideas.forEach { PickChip(it, it == name) { onName(it) } }
    }
    Spacer(Modifier.height(24.dp))
    preview()
}

/** What the group's top will look like: the team's faces, the name, and the real goal card. */
@Composable
private fun GoalCardPreview(goal: GroupGoal, members: List<dev.watchtracker.domain.buddy.Buddy>, name: String, actions: BuddyActions) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GroupAvatar(members, 64.dp)
        Spacer(Modifier.height(8.dp))
        Text(name, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        Text(members.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        GoalCard(goal, actions)
    }
}

// ---- Pieces ------------------------------------------------------------------------------

/**
 * Chips in one line that scroll sideways, running edge to edge past the page's [bleed] padding
 * so the next one peeks in from the side. The picked chip scrolls into view.
 */
@Composable
internal fun ChipCarousel(items: List<String>, picked: String, bleed: androidx.compose.ui.unit.Dp = 20.dp, onPick: (String) -> Unit) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(picked) {
        val i = items.indexOf(picked)
        if (i >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == i && it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }) list.animateScrollToItem(i)
    }
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.layout { m, c ->
            // Measure wider than the column so the row reaches both screen edges.
            val extra = bleed.roundToPx() * 2
            val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
        },
        state = list,
        contentPadding = PaddingValues(horizontal = bleed, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items.size) { i -> PickChip(items[i], items[i] == picked) { onPick(items[i]) } }
    }
}

@Composable
internal fun PickChip(label: String, on: Boolean, onClick: () -> Unit) =
    FilterChip(on, onClick, { Text(label, maxLines = 1) })

@Composable
internal fun CircleIcon(icon: ImageVector, label: String, onClick: () -> Unit) =
    GlassIconButton(onClick, size = 44.dp) { Icon(icon, label, Modifier.size(20.dp)) }
