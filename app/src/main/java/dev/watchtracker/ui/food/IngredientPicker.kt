package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.LoadingRow
import dev.watchtracker.ui.components.Segmented
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.ui.liquid.GlassCapsule
import org.json.JSONObject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.BrandResult
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException

/** A repeated tap adds one serving of the same label, without creating duplicate list keys. */
internal data class IngredientPick(val food: FoodEntry, val count: Int = 1) {
    init { require(count in 1..1_000_000) }
    fun ingredient(): Ingredient = recipeIngredient(food).resized(count.toDouble())
}

internal fun MutableList<IngredientPick>.changePortion(food: FoodEntry, add: Boolean) {
    val index = indexOfFirst { it.food.id == food.id }
    if (index < 0) {
        if (add) this.add(IngredientPick(food))
        return
    }
    val current = get(index)
    if (!add && current.count == 1) removeAt(index)
    else set(index, current.copy(count = (current.count + if (add) 1 else -1).coerceAtMost(1_000_000)))
}

/** Only barcode-backed entries have evidence of a product label. Preserve search order in each group. */
internal fun ingredientGroups(matches: List<FoodEntry>): List<Pair<String, List<FoodEntry>>> {
    val (saved, packaged) = matches.partition { it.barcode.isNullOrBlank() }
    return listOf("Matching foods" to saved, "Saved products" to packaged).filter { it.second.isNotEmpty() }
}

private val IngredientSelectionSaver = listSaver<SnapshotStateList<IngredientPick>, String>(
    save = { picks -> picks.map { FoodStore.encode(it.food).put("pickCount", it.count).toString() } },
    restore = { saved -> saved.map { encoded ->
        val json = JSONObject(encoded)
        IngredientPick(FoodStore.decode(json), json.optInt("pickCount", 1).coerceIn(1, 1_000_000))
    }.toMutableStateList() },
)

@Composable
internal fun IngredientPicker(
    foods: List<FoodEntry>, query: String, onQuery: (String) -> Unit, barcodes: IngredientBarcodes?,
    initialScan: Boolean = false, initialSelection: List<FoodEntry> = emptyList(),
    cancel: (() -> Unit)? = null, add: (List<Ingredient>) -> Unit,
) {
    val focus = LocalFocusManager.current
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .75f) else Palette.textSecondary
    val scanned = remember { mutableStateMapOf<String, FoodEntry>() }
    val selected = rememberSaveable(saver = IngredientSelectionSaver) {
        initialSelection.groupBy { it.id }.values.map { IngredientPick(it.first(), it.size) }.toMutableStateList()
    }
    var showBarcode by rememberSaveable { mutableStateOf(initialScan) }
    var library by rememberSaveable { mutableStateOf(false) }
    var manual by remember(query) { mutableStateOf(false) }
    val selectedIds = selected.map { it.food.id }.toSet()
    val portions = selected.sumOf { it.count }
    var expanded by rememberSaveable(query, library) { mutableStateOf(false) }
    if (showBarcode && barcodes != null) BarcodeBatchSheet(
        source = barcodes, existing = selected.mapNotNull { it.food.barcode }, close = { showBarcode = false },
    ) { products ->
        products.forEach { entry ->
            scanned[entry.id] = entry
            if (selected.none { it.food.id == entry.id }) selected.add(IngredientPick(entry))
        }
        showBarcode = false
    }
    val search = query.trim()
    val scans = scanned.toMap()
    val local = remember(foods, scans, search, library) {
        val history = if (library) foods else scans.values + foods
        if (search.isBlank()) history.distinctBy { it.id }
        else foodSections(history, search).flatMap { it.foods }.distinctBy { it.id }
    }
    val results = remember(local, library, search) {
        when {
            library && local.isNotEmpty() -> listOf("My foods" to local)
            search.isNotEmpty() -> ingredientGroups(local)
            else -> catalogGroups(local, search, java.time.ZoneId.systemDefault(), java.time.LocalDate.now())
        }
    }
    val localIds = remember(local) { local.mapTo(HashSet()) { it.id } }
    var page by remember(search) { mutableIntStateOf(1) }
    var pending by remember(search) { mutableStateOf(false) }
    var products by remember(search) { mutableStateOf(emptyList<FoodEntry>()) }
    var error by remember(search) { mutableStateOf<String?>(null) }
    LaunchedEffect(pending, search) {
        if (!pending || barcodes == null) return@LaunchedEffect
        val result = try {
            barcodes.searchProducts(search, page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            BrandResult.Unavailable
        }
        when (result) {
            BrandResult.Limited -> error = "Search limit reached. Try again in a minute."
            BrandResult.Unavailable -> error = "Couldn’t reach Open Food Facts."
            is BrandResult.Matches -> {
                products = (products + result.products.mapNotNull { it.ingredientEntry() }).distinctBy { it.id }
                page = if (result.more) page + 1 else 0
                if (products.isEmpty()) error = "No products with usable nutrition facts."
            }
        }
        pending = false
    }
    val list = rememberLazyListState()
    LaunchedEffect(library, search) { list.scrollToItem(0) }
    fun confirm() {
        focus.clearFocus()
        add(selected.map { it.ingredient() })
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (cancel != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GlassTextButton({ focus.clearFocus(); cancel() }) { Text("Cancel") }
            GlassTextButton(::confirm, enabled = selected.isNotEmpty(), prominent = true) {
                Text(if (selected.isEmpty()) "Add" else "Add ($portions)")
            }
        }
        Segmented(listOf("Search", "My foods"), if (library) 1 else 0, { library = it == 1 }, Modifier.fillMaxWidth())
        TextField(query, { onQuery(it.take(80)) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = secondary) },
            placeholder = { Text("Search ingredients", color = secondary) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                    if (barcodes != null) IconButton({ focus.clearFocus(); showBarcode = true }) {
                        Icon(Icons.Outlined.QrCodeScanner, "Scan ingredient barcode", tint = Palette.textPrimary)
                    }
                }
            }, container = Palette.surface)
        if (selected.isEmpty()) {
            Text("No ingredients selected", Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = secondary)
        } else {
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selected, key = { it.food.id }) { pick ->
                    SelectedFoodChip(pick.food, pick.count) { selected.changePortion(pick.food, false) }
                }
            }
        }
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(bottom = 16.dp)) {
            if (results.isEmpty() && (library || products.isEmpty())) item {
                Text(if (search.isEmpty()) "No saved foods yet" else "No matching foods",
                    Modifier.padding(vertical = 6.dp), color = secondary, style = MaterialTheme.typography.titleSmall)
            }
            results.forEach { (heading, matches) ->
                item { Text(heading, Modifier.padding(vertical = 6.dp), color = secondary, style = MaterialTheme.typography.titleSmall) }
                val canExpand = !library && search.isNotEmpty() && matches.size > 5 && heading == "Matching foods"
                items(if (canExpand && !expanded) matches.take(5) else matches, key = { "saved-${it.id}" }) { food ->
                    IngredientOption(food, food.id in selectedIds, secondary, selected)
                }
                if (canExpand) item {
                    TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
                        Text(if (expanded) "Show less" else "Show all ${matches.size}", color = Palette.accent)
                    }
                }
            }
            if (!library && barcodes != null && search.length in 2..80) {
                if (products.any { it.id !in localIds }) item {
                    Text("Branded foods", Modifier.padding(vertical = 6.dp), color = secondary, style = MaterialTheme.typography.titleSmall)
                }
                items(products.filterNot { it.id in localIds }, key = { "product-${it.id}" }) { food ->
                    IngredientOption(food, food.id in selectedIds, secondary, selected)
                }
                item {
                    if (pending) LoadingRow("Searching branded foods…")
                    error?.let { Text(it, color = secondary, style = MaterialTheme.typography.bodyMedium) }
                    if (!pending && page > 0) TextButton({
                        focus.clearFocus()
                        error = null
                        pending = true
                    }, Modifier.fillMaxWidth()) {
                        Text(when {
                            error != null -> "Retry product search"
                            page > 1 -> "More products"
                            else -> "Search Open Food Facts"
                        }, color = Palette.accent)
                    }
                }
            }
            if (search.isNotBlank()) item {
                if (!manual) TextButton({ manual = true }, Modifier.fillMaxWidth()) {
                    Text("Enter nutrition manually", color = Palette.accent)
                } else ManualIngredient(search) { part -> add(selected.map { it.ingredient() } + part) }
            }
        }
        if (cancel == null && selected.isNotEmpty()) PrimaryButton(
            "Add ${selected.size} ${if (selected.size == 1) "ingredient" else "ingredients"}", onClick = ::confirm,
        )
    }
}

@Composable
internal fun SelectedFoodChip(food: FoodEntry, portions: Int = 1, remove: () -> Unit) {
    GlassCapsule(remove, minHeight = 40.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), gap = 6.dp) {
        val title = if (food.barcode == null || food.portion.isBlank()) food.name else "${food.name} · ${food.portion}"
        Text(FoodSymbols.find(food.iconKey)?.glyph ?: foodSymbol(food.name, "🥣"))
        Text(if (portions > 1) "$portions × $title" else title, Modifier.widthIn(max = 160.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Outlined.Close, if (portions > 1) "Remove one ${food.name}" else "Remove ${food.name}", Modifier.size(16.dp), tint = Palette.textSecondary)
    }
}

@Composable
private fun IngredientOption(food: FoodEntry, chosen: Boolean, secondary: Color, picks: MutableList<IngredientPick>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 52.dp).toggleable(chosen, role = Role.Checkbox) { checked ->
            if (checked) picks.changePortion(food, true) else picks.removeAll { it.food.id == food.id }
        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FoodThumb(food, null, compact = true)
            Column(Modifier.weight(1f)) {
                Text(food.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                Text(listOf("${kcalText(food.kcal)} kcal", food.portion).filter { it.isNotBlank() }.joinToString(" · "),
                    color = secondary, style = MaterialTheme.typography.bodyMedium)
            }
            if (chosen) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = Palette.textPrimary)
        }
        IconButton({ picks.changePortion(food, true) }) {
            Icon(Icons.Filled.Add, if (chosen) "Add another ${food.name}" else "Add ${food.name}",
                Modifier.size(32.dp).background(Palette.surface, CircleShape).padding(6.dp), tint = Palette.textPrimary)
        }
    }
}

@Composable
private fun ManualIngredient(name: String, add: (Ingredient) -> Unit) {
    val fields = remember(name) { mutableStateListOf("", "", "", "") }
    val amounts = fields.map(::customAmount)
    Column(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("One serving", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        val labels = listOf("kcal", "Protein (g)", "Carbs (g)", "Fat (g)")
        repeat(2) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) { column ->
                    val index = row * 2 + column
                    TextField(fields[index], { fields[index] = it }, Modifier.weight(1f), singleLine = true,
                        label = { Text(labels[index]) }, isError = fields[index].isNotEmpty() && amounts[index] == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
        }
        PrimaryButton("Add custom ingredient", enabled = amounts.all { it != null }) {
            val values = amounts.filterNotNull()
            if (values.size == 4) add(Ingredient(name, "1 serving",
                FoodTotals(values[0], values[1], values[2], values[3], 0.0, 0.0, 0.0)))
        }
    }
}
