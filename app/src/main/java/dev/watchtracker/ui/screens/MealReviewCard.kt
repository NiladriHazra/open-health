package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.agent.loggedMealReceipt
import dev.watchtracker.data.agent.mealReviewEntries
import dev.watchtracker.data.agent.reviewedMeal
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Portion
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.food.MacroChips
import dev.watchtracker.ui.food.PortionStepper
import dev.watchtracker.ui.food.ServingKeypad
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalMealDecision = compositionLocalOf<(suspend (String, List<Portion?>?) -> Boolean)?> { null }

@Composable
internal fun MealReviewCard(action: String) {
    val entries = remember(action) { mealReviewEntries(action) }
    if (entries == null) {
        Text("Meal estimate unavailable", color = Palette.textSecondary)
        return
    }
    val decision = LocalMealDecision.current
    val preview = isAtomPreview()
    var sampleResult by remember(action) { mutableStateOf<String?>(null) }
    sampleResult?.let {
        Text(it, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        return
    }
    var open by remember(action) { mutableStateOf(false) }
    val totals = remember(entries) { FoodTotals.of(entries) }
    val shape = RoundedCornerShape(20.dp)
    val available = preview || decision != null
    Column(Modifier.fillMaxWidth().cardSurface(shape)
        .clickable(enabled = available, role = Role.Button, onClickLabel = "Review meal") { open = true }
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (available) "Review ${entries.first().meal.label.lowercase()}" else "Meal estimate",
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("${totals.kcal.roundToInt()} kcal", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (available) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
        }
        Text(entries.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        MacroChips(totals.protein, totals.carbs, totals.fat)
    }
    if (open) MealEstimateSheet(entries, available, preview, close = { open = false }) { choices ->
        if (preview) {
            sampleResult = if (choices == null) "Sample estimate discarded"
                else "Preview · " + loggedMealReceipt(reviewedMeal(entries, choices))
            true
        } else decision?.invoke(action, choices) == true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MealEstimateSheet(
    entries: List<FoodEntry>, available: Boolean, preview: Boolean,
    close: () -> Unit, decide: suspend (List<Portion?>?) -> Boolean,
) {
    val portions = remember(entries) { entries.map { Portion.of(it) }.toMutableStateList() }
    val included = remember(entries) { entries.map { true }.toMutableStateList() }
    val choices = portions.mapIndexed { index, portion -> portion.takeIf { included[index] } }
    val selected = reviewedMeal(entries, choices)
    val total = FoodTotals.of(selected)
    val meal = entries.first().meal.label.lowercase()
    val timestamp = remember(entries) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .format(entries.first().time.atZone(ZoneId.systemDefault()))
    }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun resolve(result: List<Portion?>?) {
        if (busy || !available) return
        busy = true
        failed = false
        scope.launch {
            try {
                if (decide(result)) close() else failed = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    OpenHealthBottomSheet(onDismissRequest = { if (!busy) close() }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Review $meal", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    Text(if (preview) "Sample meal · Preview only" else timestamp,
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                GlassIconButton(close, enabled = !busy) { Icon(Icons.Outlined.Close, "Close review", tint = Palette.textPrimary) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                portions.forEachIndexed { index, portion ->
                    val item = portion.entry(entries[index].meal)
                    IntelligenceCard {
                        Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(included[index], { included[index] = it },
                                Modifier.semantics { contentDescription = "Include ${item.name}" }, enabled = !busy)
                            Text(item.name, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            Text("${item.kcal.roundToInt()} kcal", color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                        }
                        if (included[index]) {
                            var keypad by remember { mutableStateOf(false) }
                            PortionStepper(portion, { if (!busy) portions[index] = it }, { if (!busy) keypad = true },
                                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
                            if (keypad) ServingKeypad(portion, { keypad = false }) { portions[index] = it; keypad = false }
                        }
                    }
                }
            }
            Text("Estimated total · ${total.kcal.roundToInt()} kcal", color = Palette.textPrimary,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            MacroChips(total.protein, total.carbs, total.fat)
            if (failed) Text("Couldn’t update meal. Check your log.", color = Palette.critical)
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton({ resolve(null) }, enabled = available && !busy, modifier = Modifier.weight(1f), destructive = true) {
                    Text("Discard")
                }
                Button({ resolve(choices) }, enabled = available && !busy && selected.isNotEmpty(), busy = busy, modifier = Modifier.weight(2f)) {
                    StatusText(if (busy) "Saving…" else "Log $meal")
                }
            }
        }
    }
}
