package dev.watchtracker.ui.food

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.Icons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class RecordedEnergy(val daily: Int, val days: Int)

internal fun recordedEnergy(today: LocalDate, total: (LocalDate) -> Double?): RecordedEnergy? {
    val records = (1L..7L).mapNotNull { age ->
        total(today.minusDays(age))?.takeIf { it in 1.0..99999.0 }
    }
    return if (records.isEmpty()) null else RecordedEnergy(records.average().roundToInt(), records.size)
}

@Composable
internal fun MacroPlanRing(goals: Map<Macro, Int>, calories: Int, percentage: String?) {
    val shares = percentage?.split(",")?.mapNotNull { it.toIntOrNull() }
        ?.takeIf { it.size == 3 && it.all { n -> n in 0..100 } && it.sum() == 100 }
        ?: macroPercentages(Macro.entries.map { goals[it] ?: 0 })
    val track = Palette.track
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val compact = maxWidth / LocalDensity.current.fontScale < 305.dp
        val chart = @Composable {
            Box(Modifier.size(if (compact) 136.dp else 152.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                    val stroke = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(track, style = stroke)
                    var angle = -90f
                    Macro.entries.reversed().forEach { macro ->
                        val sweep = (shares?.get(macro.ordinal) ?: 0) * 3.6f
                        if (sweep > 0f) drawArc(macro.color, angle, sweep, false, style = stroke)
                        angle += sweep
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (calories > 0) kcalText(calories.toDouble()) else "—", style = HeadingNumber.copy(fontSize = 21.sp),
                        color = Palette.textPrimary)
                    Text("kcal", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
        }
        val legend = @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Macro.entries.reversed().forEach { macro ->
                    Column {
                        Text(macro.label, style = MaterialTheme.typography.labelLarge, color = macro.ink)
                        val value = goals[macro] ?: 0
                        val ratio = shares?.get(macro.ordinal)
                        Text(if (value == 0) "No goal" else "$value g" + if (ratio == null) "" else " · $ratio%",
                            color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (compact) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            chart(); legend()
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            chart(); legend()
        }
    }
}

@Composable
internal fun MacroPlan(
    goals: Map<Macro, Int>, calories: Int, percentage: String?, observed: RecordedEnergy? = null,
    initialStep: String? = null, profile: () -> dev.watchtracker.domain.UserProfile? = { null },
    save: (Map<Macro, Int>, Int, String?) -> Unit,
) {
    val existing = calories > 0 || goals.values.any { it > 0 }
    var step by rememberSaveable { mutableStateOf(initialStep ?: if (existing) "summary" else "confirm") }
    var clear by rememberSaveable { mutableStateOf(false) }
    val blank = Macro.entries.associateWith { 0 }
    val previous = when {
        step in listOf("new", "from-records", "estimate") -> "confirm"
        existing && step != "summary" -> "summary"
        else -> null
    }
    if (previous != null) BackHandler { step = previous }
    if (step == "estimate") {
        val measurements = remember { profile() }
        NutritionEstimate(measurements, back = { step = "confirm" }, save = save)
    } else if (step == "summary" || step == "confirm") {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val summary = step == "summary"
            Text(if (summary) "Your nutrition goal" else if (observed != null) "Recorded energy use" else "Set a nutrition goal",
                style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            if (summary) MacroPlanRing(goals, calories, percentage)
            if (observed != null) {
                Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${kcalText(observed.daily.toDouble())} kcal per day", color = Palette.textPrimary,
                        style = MaterialTheme.typography.titleMedium)
                    Text("Average from ${observed.days} of the last 7 days", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    if (summary && calories > 0) {
                        val diff = calories - observed.daily
                        Text(when {
                            diff == 0 -> "Your goal matches this average."
                            diff > 0 -> "Your goal is $diff kcal above average."
                            else -> "Your goal is ${abs(diff)} kcal below average."
                        }, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (summary) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton("New goal", null, Modifier.weight(1f)) { step = "confirm" }
                    PrimaryButton("Edit goal", Modifier.weight(1f)) { step = "edit" }
                }
                TextButton({ clear = true }, destructive = true) { Text("Clear goals") }
            } else {
                if (observed != null) {
                    PrimaryButton("Use this average") { step = "from-records" }
                    SecondaryButton("Enter my own goal", null, Modifier.fillMaxWidth()) { step = "new" }
                } else {
                    PrimaryButton("Enter my own goal") { step = "new" }
                }
                TextButton({ step = "estimate" }) { Text("Estimate from measurements", color = Palette.accent) }
            }
        }
    } else key(step) {
        val editing = step == "edit"
        GoalEditor(if (editing) goals else blank,
            if (editing) calories else if (step == "from-records") observed?.daily ?: 0 else 0,
            if (editing) percentage else null, onBack = previous?.let { previousStep -> { step = previousStep } }, save = save)
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text("Clear goals?") }, text = { Text("Your food log and nutrient goals will stay.") },
        confirmButton = { TextButton({ clear = false; save(blank, 0, null) }, destructive = true) { Text("Clear goals") } },
        dismissButton = { TextButton({ clear = false }) { Text("Cancel") } })
}

@Composable
internal fun DailyGoalCard(
    goals: Map<Macro, Int>, calories: Int, totals: dev.watchtracker.data.food.FoodTotals,
    open: () -> Unit, edit: () -> Unit, hide: () -> Unit,
) {
    val hasGoals = calories > 0 || goals.values.any { it > 0 }
    Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = if (hasGoals) 16.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!hasGoals) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                dev.watchtracker.ui.components.ObjectArt(dev.watchtracker.R.drawable.art_goals, 40.dp)
                Column(Modifier.weight(1f)) {
                    Text("Daily goals", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Text("Calories and macros", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                dev.watchtracker.ui.components.CardPill("Set goals", edit, quiet = true)
                Icon(Icons.Outlined.Close, "Hide goals", Modifier.size(32.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = hide).padding(7.dp), tint = Palette.textMuted)
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button,
                onClickLabel = "Nutrition goals and history", onClick = open), verticalAlignment = Alignment.CenterVertically) {
                Text("Goals", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                dev.watchtracker.ui.components.Chevron()
            }
            if (calories > 0) {
                val delta = calories - totals.kcal.roundToInt()
                Text(when {
                    delta == 0 -> "Calorie goal reached"
                    delta > 0 -> "${kcalText(delta.toDouble())} kcal left"
                    else -> "${kcalText(-delta.toDouble())} kcal over"
                }, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator({ (totals.kcal / calories).toFloat().coerceIn(0f, 1f) },
                    Modifier.fillMaxWidth(), color = Palette.accent, trackColor = Palette.track)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth / LocalDensity.current.fontScale < 295.dp
                val macros = Macro.entries.reversed().filter { (goals[it] ?: 0) > 0 }
                val chip = @Composable { m: Macro, modifier: Modifier ->
                    val goal = goals.getValue(m)
                    val current = m.total(totals)
                    val left = goal - current
                    Row(modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularProgressIndicator({ (current / goal).toFloat().coerceIn(0f, 1f) }, Modifier.size(20.dp),
                            color = m.color, trackColor = Palette.track, strokeWidth = 3.dp)
                        Column {
                            Text(m.label, color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                            Text(when {
                                abs(left) < .05 -> "At goal"
                                left > 0 -> "${grams(left)} left"
                                else -> "${grams(-left)} over"
                            }, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (compact) Column { macros.forEach { chip(it, Modifier.fillMaxWidth()) } }
                else Row { macros.forEach { chip(it, Modifier.weight(1f)) } }
            }
        }
    }
}
