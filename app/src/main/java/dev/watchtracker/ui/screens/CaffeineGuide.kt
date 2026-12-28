package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

private const val source = "https://www.canada.ca/en/health-canada/services/food-nutrition/food-safety/food-additives/caffeine-foods.html"

internal data class CaffeinePortion(val name: String, val ml: Int, val low: Int, val high: Int = low) {
    val estimate get() = (low + high + 1) / 2
    val display get() = if (low == high) "$low mg" else "$low–$high mg"
}

// Average contents by serving, from Health Canada's Caffeine in foods table.
internal val caffeinePortions = listOf(
    "Coffee" to listOf(CaffeinePortion("Brewed coffee", 237, 135), CaffeinePortion("Filter coffee", 237, 179),
        CaffeinePortion("Percolated coffee", 237, 118), CaffeinePortion("Instant coffee", 237, 76, 106),
        CaffeinePortion("Decaf coffee", 237, 3), CaffeinePortion("Instant decaf", 237, 5)),
    "Tea" to listOf(CaffeinePortion("Black or green tea", 237, 30, 50), CaffeinePortion("Instant tea", 237, 15)),
    "Other drinks" to listOf(CaffeinePortion("Cola", 355, 36, 46), CaffeinePortion("Diet cola", 355, 39, 50),
        CaffeinePortion("Chocolate milk", 237, 8), CaffeinePortion("Hot cocoa mix", 237, 5))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaffeineGuide(onPick: (CaffeinePortion) -> Unit, close: () -> Unit) {
    val uri = LocalUriHandler.current
    var showSource by remember { mutableStateOf(false) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.89f).navigationBarsPadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Caffeine by drink", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close guide", tint = Palette.textPrimary) }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                item {
                    Text("Choose a drink to fill in an estimate. For ranges, we use the midpoint. You can edit it before saving.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                caffeinePortions.forEach { (category, drinks) ->
                    item(key = category) {
                        Text(category, Modifier.padding(top = 22.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Palette.surface)) {
                            drinks.forEachIndexed { index, drink ->
                                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.hairline)
                                Row(Modifier.fillMaxWidth().clickable { onPick(drink) }.heightIn(min = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(drink.name, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                                        Text("${drink.ml} ml", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                    }
                                    Text(drink.display, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                }
                            }
                        }
                    }
                }
                item {
                    TextButton({ showSource = runCatching { uri.openUri(source) }.isFailure }) { Text("Source · Health Canada") }
                    if (showSource) Text("Health Canada · Caffeine in foods", color = Palette.textSecondary)
                }
            }
        }
    }
}
