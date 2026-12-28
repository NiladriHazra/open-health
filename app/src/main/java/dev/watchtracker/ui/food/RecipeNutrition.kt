package dev.watchtracker.ui.food

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.theme.Palette


private val symbols = mapOf(
    "burger" to "🍔", "black bean" to "🫘", "fried egg" to "🍳", "salad" to "🥗", "tomato" to "🍅", "mozzarella" to "🧀", "cheese" to "🧀", "basil" to "🌿",
    "olive" to "🫒", "salt" to "🧂", "milk" to "🥛", "rice" to "🍚", "egg" to "🥚", "apple" to "🍎",
    "bread" to "🍞", "banana" to "🍌", "avocado" to "🥑", "lemon" to "🍋", "chicken" to "🍗",
    "carrot" to "🥕", "garlic" to "🧄", "soup" to "🍲", "pasta" to "🍝", "onion" to "🧅",
)

internal fun foodSymbol(name: String, fallback: String): String =
    symbols.entries.firstOrNull { name.contains(it.key, ignoreCase = true) }?.value ?: FoodSymbols.suggest(name)?.glyph ?: fallback

@Composable
internal fun RecipeNutrition(
    totals: FoodTotals, servings: Int, weight: Double?, heading: String = "Per serving", inline: Boolean = false,
) {
    val amounts = listOf(totals.fat, totals.carbs, totals.protein)
    val energy = listOf(totals.fat * 9, totals.carbs * 4, totals.protein * 4)
    val sum = energy.sum()
    val colors = listOf(FatColor, CarbColor, ProteinColor)
    val labels = listOf("Fat", "Carbs", "Protein")
    val track = if (Palette.isDark) Palette.textPrimary.copy(alpha = .2f) else Palette.track
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .74f) else Palette.textSecondary
    val fractions = energy.map { if (sum > 0) (it / sum).toFloat() else 0f }
    // Assign leftover percentage points to the largest remainders so the labels total 100.
    val percents = remember(fractions) {
        val result = fractions.map { (it * 100).toInt() }.toMutableList()
        if (result.sum() < 100 && fractions.any { it > 0f }) {
            fractions.indices.sortedByDescending { fractions[it] * 100 - result[it] }
                .take(100 - result.sum()).forEach { result[it]++ }
        }
        result
    }
    val arcs = fractions.map { animateFloatAsState(it, tween(340), label = "macro share") }
    val container = if (inline) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().softCard().padding(16.dp)
    Column(container, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(weight?.let { "$heading · ${dev.watchtracker.data.food.amountText(it / servings)} g" } ?: heading,
            style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        val calories = kcalText(totals.kcal / servings)
        val ring = @Composable {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(if (inline) 96.dp else 100.dp)) {
                    val width = 8.dp.toPx()
                    val style = Stroke(width, cap = StrokeCap.Round)
                    val radius = size.minDimension / 2 - width / 2
                    drawCircle(track, radius, style = style)
                    var angle = -90f
                    val gap = if (arcs.count { it.value > 0f } > 1) 13f else 0f
                    arcs.forEachIndexed { i, arc ->
                        val sweep = arc.value * 360f
                        if (sweep > 0f) drawArc(colors[i], angle + minOf(gap, sweep) / 2,
                            (sweep - gap).coerceAtLeast(0.1f), false, Offset(width / 2, width / 2),
                            Size(radius * 2, radius * 2), style = style)
                        angle += sweep
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(calories, style = HeadingNumber, fontSize = if (inline) 19.sp else 24.sp, color = Palette.textPrimary)
                    Text("kcal", style = MaterialTheme.typography.bodySmall, color = secondary)
                }
            }
        }
        val legend = @Composable {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                labels.forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(Modifier.size(8.dp).background(colors[i], CircleShape))
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                        if (sum > 0) Text("${percents[i]}%", style = MaterialTheme.typography.bodySmall, color = secondary)
                        Spacer(Modifier.weight(1f))
                        Text("%.1f".format(java.util.Locale.US, amounts[i] / servings).removeSuffix(".0") + " g", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale
            if (inline && scale <= 1.1f && calories.length <= 5 && amounts.all { it < 1000 } &&
                maxWidth >= 108.dp + 204.dp * scale) {
                val inks = listOf(FatInk, CarbInk, ProteinInk)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    labels.forEachIndexed { i, name ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(name, style = MaterialTheme.typography.labelLarge, color = inks[i])
                            Text("%.1f".format(java.util.Locale.US, amounts[i] / servings).removeSuffix(".0") + " g",
                                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            if (sum > 0) Text("${percents[i]}%", style = MaterialTheme.typography.bodySmall, color = secondary)
                        }
                    }
                    ring()
                }
            } else if (scale > 1.2f || calories.length > 4 || maxWidth < 116.dp + 168.dp * scale) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$calories kcal", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                    MacroSplit(amounts[2], amounts[1], amounts[0], legend = false)
                    legend()
                }
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ring()
                Box(Modifier.weight(1f)) { legend() }
            }
        }
    }
}
