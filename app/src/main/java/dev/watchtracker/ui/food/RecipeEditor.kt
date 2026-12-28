package dev.watchtracker.ui.food

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

internal enum class RecipeStart { BLANK, SEARCH, SCAN }

private val IngredientDraftSaver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<Ingredient>, String>(
    save = { parts -> if (parts.isEmpty()) listOf("") else listOf(Recipe("Draft", 1, parts).serialize()) },
    restore = { saved -> saved.firstOrNull()?.takeIf(String::isNotEmpty)?.let { Recipe.parse(it).ingredients }.orEmpty().toMutableStateList() },
)

@Composable
internal fun RecipeEditor(
    original: Recipe?,
    foods: List<FoodEntry>,
    onSave: (Recipe) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
    imported: Boolean = false,
    barcodes: IngredientBarcodes? = remember { IngredientBarcodes() },
    start: RecipeStart = RecipeStart.BLANK, initialMenu: Boolean = false,
    initialQuery: String = "", initialSelection: List<FoodEntry> = emptyList(),
    fromMeal: Boolean = false, startIngredients: Boolean = false,
) {
    var title by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    var servings by rememberSaveable { mutableIntStateOf(original?.servings ?: 1) }
    val ingredients = rememberSaveable(saver = IngredientDraftSaver) { original?.ingredients.orEmpty().toMutableStateList() }
    var edit by rememberSaveable { mutableStateOf<Int?>(null) }
    edit?.let { i ->
        IngredientAmountSheet(ingredients[i], dismiss = { edit = null }, remove = {
            ingredients.removeAt(i)
            edit = null
        }) {
            ingredients[i] = it
            edit = null
        }
    }
    var adding by rememberSaveable { mutableStateOf(start != RecipeStart.BLANK) }
    var showSources by remember { mutableStateOf(initialMenu) }
    var openScan by rememberSaveable { mutableStateOf(start == RecipeStart.SCAN) }
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .74f) else Palette.textSecondary
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var seed by remember { mutableStateOf(initialSelection) }
    var deleting by remember { mutableStateOf(false) }
    // Keep the scroll position while the picker replaces this list.
    val list = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = if (initialMenu || startIngredients) 3 else 0)
    val scope = rememberCoroutineScope()
    var showAdded by remember { mutableStateOf(false) }
    fun back() { if (adding) adding = false else onBack() }
    BackHandler { back() }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false }, title = { Text("Delete recipe?") },
        text = { Text("Meals you’ve already logged won’t change.") },
        confirmButton = { TextButton(onClick = onRemove, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
        if (!adding) Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
            if (!imported) GlassTextButton({ back() }, Modifier.align(Alignment.CenterStart)) {
                Text("Back")
            }
            Text(if (imported) "Review recipe" else if (original == null || fromMeal) "New recipe" else "Edit recipe",
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 66.dp))
            if (imported) {
                val atIngredients by remember { derivedStateOf {
                    list.firstVisibleItemIndex >= 3 || (list.canScrollBackward && !list.canScrollForward)
                } }
                GlassIconButton({ scope.launch { list.animateScrollToItem(if (atIngredients) 0 else 3) } },
                    Modifier.align(Alignment.CenterEnd), enabled = list.canScrollForward || list.canScrollBackward) {
                    Icon(if (atIngredients) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.List,
                        if (atIngredients) "Recipe summary" else "Jump to ingredients", tint = Palette.textPrimary)
                }
            }
            if (!imported && !fromMeal && original != null) GlassIconButton({ deleting = true }, Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Outlined.Delete, "Delete recipe", tint = Palette.critical)
            }
        }
        if (adding) {
            IngredientPicker(foods, query, { query = it }, barcodes, initialScan = openScan,
                initialSelection = seed, cancel = ::back) { parts ->
                seed = emptyList()
                ingredients.addAll(0, parts)
                showAdded = parts.isNotEmpty()
                query = ""
                adding = false
            }
            return@Column
        }
        val totals by remember { derivedStateOf { FoodTotals.of(ingredients.map { it.scaled() }) } }
        val weight = recipeBatchGrams(ingredients)
        var rename by remember { mutableStateOf(false) }
        if (rename) {
            var draft by remember { mutableStateOf(title) }
            AlertDialog(
                onDismissRequest = { rename = false },
                title = { Text("Recipe name") },
                text = { TextField(draft, { draft = it }, singleLine = true, label = { Text("Name") }) },
                confirmButton = { TextButton({ title = draft.trim(); rename = false }, enabled = draft.isNotBlank()) { Text("Done") } },
                dismissButton = { TextButton({ rename = false }) { Text("Cancel") } })
        }
        LaunchedEffect(showAdded) {
            if (showAdded) {
                list.scrollToItem(3)
                showAdded = false
            }
        }
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 18.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(foodSymbol(title, "🍽️"), Modifier.background(Palette.surface, CircleShape).padding(12.dp),
                        fontSize = 38.sp, lineHeight = 46.sp)
                    Row(Modifier.clip(RoundedCornerShape(14.dp)).clickable { rename = true }.heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        Text(title.ifBlank { "Name your recipe" }, Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, color = Palette.textPrimary)
                        Icon(Icons.Outlined.Edit, "Edit recipe name", Modifier.size(16.dp), tint = Palette.textSecondary)
                    }
                    if (imported) Text("Check the estimates before saving.", textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = Palette.textSecondary)
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Servings", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Row(Modifier.padding(top = 6.dp).fillMaxWidth().softCard(RoundedCornerShape(14.dp), 1.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            QuantityButtons("servings", servings.toString(), servings > 1, { servings-- }, { if (servings < Int.MAX_VALUE) servings++ })
                        }
                    }
                    if (weight != null) Column(Modifier.weight(1f)) {
                        Text("Total weight", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth().softCard(RoundedCornerShape(14.dp), 1.dp)
                            .heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                            Text("${dev.watchtracker.data.food.amountText(weight)} g", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        }
                    }
                }
            }
            item { RecipeNutrition(totals, servings, weight) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ingredients", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text(when {
                            ingredients.isEmpty() -> "Add foods to calculate nutrition."
                            servings == 1 -> "Amounts for one serving"
                            else -> "Amounts for all $servings servings"
                        },
                            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = secondary)
                    }
                    Box {
                        IconButton({ showSources = true }) {
                            Box(Modifier.background(Palette.surfaceHigh, CircleShape).padding(6.dp)) {
                                Icon(Icons.Filled.Add, "Add ingredient", Modifier.size(18.dp), tint = Palette.textPrimary)
                            }
                        }
                        GlassMenu(showSources, { showSources = false }) {
                            if (barcodes != null) GlassMenuItem("Scan barcode", {
                                    showSources = false
                                    openScan = true
                                    adding = true
                                }, icon = Icons.Outlined.QrCodeScanner)
                            GlassMenuItem("Search foods", {
                                    showSources = false
                                    openScan = false
                                    adding = true
                                }, icon = Icons.Outlined.Search)
                        }
                    }
                }
            }
            itemsIndexed(ingredients) { index, part ->
                Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp), 1.dp)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Edit ingredient") { edit = index }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoodThumb(remember(part) { part.scaled() }, null, compact = true)
                    Column(Modifier.weight(1f)) {
                        Text(part.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        val unit = part.portion.ifBlank { "1 portion" }
                        val portion = if (part.quarters == 4) unit else "${part.multiplier()} × $unit"
                        Text(listOfNotNull(part.brand, portion).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = secondary)
                    }
                    dev.watchtracker.ui.components.Chevron(tint = secondary)
                }
            }
            item {
                SecondaryButton("Add ingredient", Icons.Filled.Add, Modifier.fillMaxWidth()) {
                    openScan = false
                    adding = true
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (imported) GlassButton(
                onClick = { back() }, modifier = Modifier.weight(1f).height(46.dp)) { Text("Redo", style = MaterialTheme.typography.titleSmall) }
            PrimaryButton(if (imported) "Save" else "Save recipe", Modifier.weight(1f), enabled = title.isNotBlank() && ingredients.isNotEmpty()) {
                val parts = ingredients.toList()
                onSave(original?.copy(name = title.trim(), servings = servings, ingredients = parts)
                    ?: Recipe(title.trim(), servings, parts))
            }
        }
    }
}

/** An unknown ingredient weight keeps both the batch and per-serving weight unavailable. */
internal fun recipeBatchGrams(ingredients: List<Ingredient>): Double? {
    if (ingredients.isEmpty()) return null
    var total = 0.0
    for (part in ingredients) total += (part.grams ?: return null) * (part.quarters / 4.0)
    return total.takeIf { it.isFinite() }
}

private fun Ingredient.multiplier() = (quarters / 4.0).toString().removeSuffix(".0")

@Composable
private fun QuantityButtons(name: String, value: String, canDecrease: Boolean, decrease: () -> Unit, increase: () -> Unit) {
    GlassIconButton(decrease, enabled = canDecrease) { Icon(Icons.Filled.Remove, "Decrease $name") }
    Text(value, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
    GlassIconButton(increase) { Icon(Icons.Filled.Add, "Increase $name") }
}

internal fun recipeIngredient(food: FoodEntry) = Ingredient(
    food.name, food.portion, FoodTotals.of(listOf(food)),
    grams = dev.watchtracker.data.food.Portion.of(food).grams?.takeIf { it > 0 }, iconKey = food.iconKey,
)
