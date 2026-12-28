package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

/** Only shown after real results arrive. Nothing is logged until the subsequent review. */
@Composable
internal fun PhotoEstimateReady(rows: List<ReviewRow>, review: () -> Unit, dismiss: () -> Unit) {
    val foods = remember(rows) { rows.filterNot { it.removed }.map { it.portion.base } }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FoodReviewIllustration(foods)
        Text("Ready to review", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
        val count = if (foods.size == 1) "1 item" else "${foods.size} items"
        Text("$count · ${kcalText(foods.sumOf { it.kcal })} kcal estimated", color = Palette.textPrimary,
            style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        Text("Check portions before logging.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(2.dp))
        PrimaryButton(if (foods.size == 1) "Review food" else "Review foods", onClick = review)
        TextButton(dismiss, Modifier.fillMaxWidth()) { Text("Discard estimate", color = Palette.textSecondary) }
    }
}

@Composable
private fun FoodReviewIllustration(foods: List<FoodEntry>) {
    Box(Modifier.fillMaxWidth().height(156.dp).clearAndSetSemantics { }
        .background(Brush.radialGradient(listOf(Palette.accent.copy(alpha = .14f), Color.Transparent))),
        contentAlignment = Alignment.Center) {
        Column(Modifier.width(178.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            foods.take(3).forEachIndexed { index, food ->
                Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(14.dp), 2.dp)
                    .padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    FoodThumb(food, null, compact = true)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.width(if (index == 1) 62.dp else 82.dp).height(5.dp)
                            .background(Palette.textSecondary.copy(alpha = .32f), CircleShape))
                        Box(Modifier.width(42.dp).height(4.dp)
                            .background(Palette.textSecondary.copy(alpha = .18f), CircleShape))
                    }
                }
            }
        }
        Icon(Icons.Outlined.Search, null, Modifier.offset(x = 70.dp, y = 9.dp).size(60.dp)
            .shadow(7.dp, CircleShape).background(Palette.surface, CircleShape).padding(9.dp),
            tint = Palette.textPrimary)
    }
}
