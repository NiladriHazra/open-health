package dev.watchtracker.ui.food

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.screens.MetricDetailSheet
import dev.watchtracker.ui.theme.Palette
import kotlin.math.roundToInt

internal fun changeFavorite(saved: Set<String>, id: String, add: Boolean): Set<String> =
    if (add) saved + id else saved - id

@Composable
internal fun EditFoodHeader(entry: FoodEntry, preview: Boolean, initial: Boolean) {
    val context = LocalContext.current
    val prefs = remember(context, preview) { if (preview) null else context.getSharedPreferences("food_library", 0) }
    var favorite by rememberSaveable(entry.id) { mutableStateOf(prefs?.getStringSet("saved", null)?.contains(entry.id) ?: initial) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FoodThumb(entry, null, compact = true)
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text("Edit food details", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        GlassIconButton({
            val add = !favorite
            val saved = prefs?.getStringSet("saved", null).orEmpty()
            prefs?.edit()?.putStringSet("saved", changeFavorite(saved, entry.id, add))?.apply()
            favorite = add
        }, Modifier.semantics { toggleableState = ToggleableState(favorite) }) {
            Icon(if (favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                if (favorite) "Remove from favorites" else "Add to favorites",
                tint = if (favorite) Color(0xFFE4A007) else Palette.textSecondary)
        }
    }
}

internal data class FoodTargets(val macros: Map<Macro, Int>, val nutrients: List<NutrientGoal> = emptyList())

/** Preview and starter settings must not be presented as goals chosen by the user. */
@Composable
internal fun foodTargets(live: Boolean): FoodTargets {
    val context = LocalContext.current
    if (!live) return FoodTargets(emptyMap())
    val prefs = remember(context) { context.getSharedPreferences("nutrition_goals", 0) }
    fun read() = FoodTargets(Macro.entries.associateWith { prefs.getInt(it.name, 0) }.filterValues { it > 0 },
        NutritionCodec.readGoals(prefs.getString("nutrient_goals", null)).filter { it.personal })
    var targets by remember(prefs) { mutableStateOf(read()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "nutrient_goals" || Macro.entries.any { it.name == key }) targets = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return targets
}

internal fun nutrientReported(entry: FoodEntry, nutrient: Nutrient): Double? =
    nutrient.fromFood(entry).takeIf { it.isFinite() && (it > 0 || nutrient in entry.additionalNutrients) }

internal fun mealNutrients(entry: FoodEntry, targets: FoodTargets): List<Nutrient> {
    val priorities = listOf(Nutrient.FIBER, Nutrient.SODIUM, Nutrient.ADDED_SUGARS)
    return (targets.nutrients.map { it.nutrient } + priorities +
        Nutrient.entries.filter { nutrientReported(entry, it) != null }).distinct()
}

internal fun limitDetail(entry: FoodEntry, targets: FoodTargets, nutrient: Nutrient): String {
    val value = nutrientReported(entry, nutrient)?.takeIf { it >= 0.0 }
        ?: return "No amount reported for this serving."
    val amount = "${amountText(value)} ${nutrient.unit} in this serving"
    val limit = targets.nutrients.firstOrNull { it.nutrient == nutrient && it.kind == GoalKind.LIMIT }
    return if (limit == null) "$amount · No daily limit set" else "$amount · ${limit.amount(limit.daily)} daily limit"
}

@Composable
internal fun FoodContributions(
    entry: FoodEntry, targets: FoodTargets, score: NutritionScore?, showHelp: Boolean, onHelp: (Boolean) -> Unit,
) {
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    var factor by rememberSaveable(entry.id) { mutableStateOf<String?>(null) }
    val nutrients = remember(entry, targets) { mealNutrients(entry, targets) }
    val muted = Palette.textSecondary
    Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onHelp(true) }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Food quality contributors", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Icon(Icons.Outlined.Info, "How goal match works", Modifier.size(20.dp), tint = muted)
        }
        if (score != null) {
            Text("Match to your goals", style = MaterialTheme.typography.bodySmall, color = muted)
            Factor(Icons.Outlined.PieChart, "Macro balance", score.balance, FatInk, factor, { factor = it }) {
                Text("This serving", style = MaterialTheme.typography.labelMedium, color = muted)
                MacroSplit(entry.protein, entry.carbs, entry.fat)
                Text("Daily goals", style = MaterialTheme.typography.labelMedium, color = muted)
                MacroSplit(targets.macros.getValue(Macro.PROTEIN).toDouble(), targets.macros.getValue(Macro.CARBS).toDouble(),
                    targets.macros.getValue(Macro.FAT).toDouble())
            }
            Factor(Icons.Outlined.WaterDrop, "Sodium", score.sodium, CarbInk, factor, { factor = it }) {
                Text(limitDetail(entry, targets, Nutrient.SODIUM), style = MaterialTheme.typography.bodyMedium, color = muted)
            }
            Factor(Icons.Outlined.Cookie, "Added sugars", score.addedSugar, ProteinInk, factor, { factor = it }) {
                Text(limitDetail(entry, targets, Nutrient.ADDED_SUGARS), style = MaterialTheme.typography.bodyMedium, color = muted)
            }
            TextButton({ expanded = !expanded; factor = null }, Modifier.fillMaxWidth()) {
                Text(if (expanded) "Hide amounts" else "See amounts", color = Palette.accent)
            }
        }
        if (score == null || expanded) {
            if (targets.macros.isEmpty()) {
                Text("Macro balance", style = MaterialTheme.typography.labelLarge, color = muted)
                MacroSplit(entry.protein, entry.carbs, entry.fat, legend = false)
            } else {
                Text("Share of daily goals", style = MaterialTheme.typography.labelLarge, color = muted)
                targets.macros.forEach { (macro, target) ->
                    val value = macro.amount(entry)
                    if (target > 0 && value.isFinite() && value >= 0) {
                        ContributionRow(macro.label, "${amountText(value)} of $target g", value / target, macro.ink)
                    }
                }
            }
            HorizontalDivider(color = Palette.divider)
            nutrients.take(if (expanded) nutrients.size else 4).forEach { nutrient ->
                val amount = nutrientReported(entry, nutrient)
                val goal = targets.nutrients.firstOrNull { it.nutrient == nutrient }
                val value = when {
                    amount == null -> "Not reported"
                    goal == null -> "${amountText(amount)} ${nutrient.unit}"
                    else -> "${amountText(amount)} of ${goal.amount(goal.daily)}"
                }
                val title = if (goal == null) nutrient.title else "${nutrient.title} · ${goal.kind.label.lowercase()}"
                ContributionRow(title, value, if (amount != null && goal != null) amount / goal.daily else null, Palette.accent)
            }
            if (score == null && nutrients.size > 4) TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
                Text(if (expanded) "Show fewer nutrients" else "Show ${nutrients.size - 4} more", color = Palette.accent)
            } else Spacer(Modifier.height(2.dp))
        }
    }
    if (showHelp) MetricDetailSheet("Food quality contributors", { onHelp(false) }) {
        val sodium = nutrientReported(entry, Nutrient.SODIUM)
        val added = nutrientReported(entry, Nutrient.ADDED_SUGARS)
        val ink = if (Palette.isDark) Color(0xFFBCB0FF) else Color(0xFF705AC5)
        Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentAlignment = Alignment.Center) {
            Row(Modifier.fillMaxWidth().height(88.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom) {
                listOf(32, 52, 40, 0, 40, 52, 32).forEach { h ->
                    Spacer(Modifier.width(24.dp).height(h.dp).background(Brush.verticalGradient(
                        listOf(ink.copy(alpha = .12f), Color.Transparent)), CircleShape))
                }
            }
            Icon(Icons.Outlined.WorkspacePremium, null, Modifier.size(84.dp).background(
                Brush.radialGradient(listOf(ink.copy(alpha = .18f), Color.Transparent))).padding(10.dp), tint = ink)
        }
        Text(if (score != null) "Goal match · ${score.value}/100" else entry.name, Modifier.padding(bottom = 10.dp),
            color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
        Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.PieChart, null, Modifier.size(20.dp), tint = FatInk)
                Text("Macro balance", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            }
            MacroSplit(entry.protein, entry.carbs, entry.fat)
            Text("The score measures how closely this energy split matches your macro goals.",
                style = MaterialTheme.typography.bodyMedium, color = muted)
        }
        Spacer(Modifier.height(10.dp))
        listOf(
            Triple(Icons.Outlined.WaterDrop, "Sodium",
                sodium?.let { "This serving contains ${amountText(it)} mg of sodium." }
                    ?: "This food has no recorded sodium amount."),
            Triple(Icons.Outlined.Cookie, "Added sugars",
                added?.let { "This serving lists ${amountText(it)} g of added sugars." }
                    ?: "Added sugars aren’t listed separately."),
            Triple(Icons.Outlined.TrackChanges, "Goal match",
                "Scores average the available factors. Set all three macro goals to start."),
        ).forEach { (icon, title, copy) ->
            Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(icon, null, Modifier.size(20.dp), tint = Palette.accent)
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                }
                Text(copy, style = MaterialTheme.typography.bodyMedium, color = muted)
            }
            Spacer(Modifier.height(10.dp))
        }
        dev.watchtracker.ui.components.ChartNote("How limits count",
            "Sodium and added sugars count only with a saved limit and reported amount. Each limit scales with the serving’s share of planned macro calories. At or below that share earns 100. Twice the share earns 50.")
    }
}

@Composable
private fun Factor(
    icon: ImageVector, label: String, points: Int?, ink: Color, open: String?,
    toggle: (String?) -> Unit, detail: @Composable () -> Unit,
) {
    val expanded = open == label
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
        .clickable(role = Role.Button) { toggle(if (expanded) null else label) },
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = ink)
            Text(label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
            Text(points?.let { "$it/100" } ?: "—", style = MaterialTheme.typography.labelLarge,
                color = if (points == null) Palette.textSecondary else ink)
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null,
                Modifier.size(18.dp), tint = Palette.textSecondary)
        }
        if (points != null) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Palette.track)) {
            if (points > 0) Spacer(Modifier.fillMaxWidth(points / 100f).fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(ink.copy(alpha = .48f), ink)), CircleShape))
        }
        if (expanded) detail()
    }
}

@Composable
private fun ContributionRow(title: String, value: String, ratio: Double?, ink: Color) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(value, Modifier.weight(1f, fill = false), color = Palette.textSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, style = MaterialTheme.typography.bodyMedium)
        }
        if (ratio != null && ratio.isFinite()) Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LinearProgressIndicator(progress = { ratio.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.weight(1f).height(5.dp), color = ink, trackColor = Palette.track)
            Text(if (ratio in 0.0..0.005 && ratio > 0.0) "<1%" else "${(ratio * 100).roundToInt()}%",
                color = ink, style = MaterialTheme.typography.labelMedium)
        }
    }
}
