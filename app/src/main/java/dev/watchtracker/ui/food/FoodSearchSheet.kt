package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.LoadingRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private data class SearchRequest(val text: String, val page: Int)

// The draft can include many portions. Retain it across rotation without putting
// food history or product labels in the Activity saved-state bundle.
internal class CatalogDraft(val date: LocalDate) {
    val selected = mutableStateMapOf<String, Portion>()
    var review by mutableStateOf(false)
    var meal by mutableStateOf(Meal.now())
    var saving by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var saved by mutableStateOf<List<FoodEntry>?>(null)
        private set

    suspend fun save(write: (List<FoodEntry>) -> Unit) {
        if (saving || saved != null || selected.isEmpty()) return
        val entries = mealEntries(selected.values.map { it.entry(meal) }, meal, date, ZoneId.systemDefault())
        saving = true
        failed = false
        try {
            withContext(Dispatchers.IO) { write(entries) }
            saved = entries
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            saving = false
        }
    }
}

internal class CatalogSession : ViewModel() {
    private var active: CatalogDraft? = null
    fun draft(date: LocalDate): CatalogDraft =
        active?.takeIf { it.date == date } ?: CatalogDraft(date).also { active = it }
    fun clearDraft() { active = null }
    fun save(draft: CatalogDraft, write: (List<FoodEntry>) -> Unit) {
        viewModelScope.launch { draft.save(write) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodSearchSheet(
    history: List<FoodEntry>, date: LocalDate, onClose: () -> Unit,
    writeMeal: ((List<FoodEntry>) -> Unit)? = null, // Sample preview returns entries without storing them.
    initialText: String = "", initialSelection: List<FoodEntry> = emptyList(),
    searchProducts: suspend (String, Int) -> BrandResult = BrandSearch::search,
    sampleHint: String? = null,
    onLog: (List<FoodEntry>, Meal) -> Unit,
) {
    val barcodes = remember(writeMeal != null) { if (writeMeal == null) null else IngredientBarcodes() }
    val session: CatalogSession = viewModel()
    val draft = remember(session, date) { session.draft(date).also {
        if (writeMeal == null && it.selected.isEmpty()) initialSelection.forEach { food -> it.selected[food.id] = Portion.of(food) }
    } }
    val selected = draft.selected
    val review = draft.review
    val meal = draft.meal
    val busy = draft.saving || draft.saved != null
    fun close() {
        if (busy) return
        session.clearDraft()
        onClose()
    }
    LaunchedEffect(draft.saved) {
        val logged = draft.saved ?: return@LaunchedEffect
        session.clearDraft()
        onLog(logged, logged.first().meal)
    }
    var products by rememberSaveable { mutableStateOf(history.isEmpty()) }
    var localText by rememberSaveable { mutableStateOf(initialText) }
    var query by rememberSaveable { mutableStateOf("") }
    var request by remember { mutableStateOf<SearchRequest?>(null) }
    var matches by remember { mutableStateOf(emptyList<Product>()) }
    var nextPage by remember { mutableIntStateOf(1) }
    var message by remember { mutableStateOf<String?>(null) }
    val recent = remember(history) {
        history.sortedByDescending { it.time }.distinctBy { Triple(it.name.lowercase(), it.portion, it.kcal) }
    }
    val local = remember(recent, localText) {
        if (localText.isBlank()) recent else foodSections(recent, localText).flatMap { it.foods }
    }

    val list = rememberLazyListState()
    LaunchedEffect(products, localText, query) { list.scrollToItem(0) }
    val grouped = remember(local, localText) { catalogGroups(local, localText, ZoneId.systemDefault(), LocalDate.now()) }
    LaunchedEffect(request) {
        val active = request ?: return@LaunchedEffect
        val response = try { searchProducts(active.text, active.page) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { BrandResult.Unavailable }
        if (request != active) return@LaunchedEffect
        message = when (response) {
            BrandResult.Unavailable -> "Couldn’t reach Open Food Facts. Try again or search your history."
            BrandResult.Limited -> "Search limit reached. Try again in a minute."
            is BrandResult.Matches -> {
                matches = (matches + response.products).distinctBy { it.barcode }
                nextPage = if (response.more) active.page + 1 else 0
                if (matches.isEmpty()) "No matches with nutrition facts." else null
            }
        }
        request = null
    }
    OpenHealthBottomSheet(onDismissRequest = { close() }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || (!draft.saving && draft.saved == null) })) {
        val focus = LocalFocusManager.current
        fun submit() {
            if (query.trim().length < 2 || request != null) return
            focus.clearFocus()
            message = null
            nextPage = 1
            matches = emptyList()
            request = SearchRequest(query.trim(), 1)
        }
        BackHandler(review) { if (!busy) draft.review = false }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding()
            .padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (review) "Review meal" else "Search foods", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                TextButton({ if (review) draft.review = false else close() }, enabled = !busy) {
                    Text(if (review) "Add more" else "Cancel", color = Palette.accent)
                }
            }
            if (review) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE, MMM d")), color = Palette.textSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Meal.entries) { m -> FilterChip(meal == m, { draft.meal = m }, { Text(m.label) }, enabled = !busy) }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(selected.keys.toList(), key = { it }) { id ->
                        val p = selected[id] ?: return@items
                        ItemCard(ReviewRow(id, p), 0, true, p.base.source,
                            onChange = { if (!busy) selected[id] = it },
                            onRemove = {
                                if (!busy) {
                                    selected.remove(id)
                                    if (selected.isEmpty()) draft.review = false
                                }
                            }, onRestore = {}, barcodes = barcodes, ingredientHistory = recent)
                    }
                }
                val log = selected.values.map { it.entry(meal) }
                if (draft.failed) Text("Couldn’t save this meal. Check your storage and try again.",
                    color = Palette.critical, style = MaterialTheme.typography.bodyMedium)
                PrimaryButton(when {
                    busy -> "Saving meal…"
                    sampleHint != null -> "Finish preview"
                    else -> "Log meal · ${kcalText(log.sumOf { it.kcal })} kcal"
                },
                    enabled = !busy && log.isNotEmpty()) {
                    if (writeMeal != null) session.save(draft, writeMeal) else {
                        session.clearDraft()
                        onLog(log, meal)
                    }
                }
            } else {
                Segmented(listOf("History", "Products"), if (products) 1 else 0, { products = it == 1 })
                fun updateSearch(text: String) {
                    if (products) {
                        query = text.take(80)
                        request = null
                        matches = emptyList()
                        message = null
                        nextPage = 1
                    } else localText = text.take(80)
                }
                val current = if (products) query else localText
                TextField(current, ::updateSearch, Modifier.fillMaxWidth(), singleLine = true,
                    leadingIcon = if (products) null else ({ Icon(Icons.Outlined.Search, null, tint = Palette.textSecondary) }),
                    placeholder = { Text(if (products) "Product or brand" else "Name, portion or barcode") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (products) submit() else focus.clearFocus() }),
                    trailingIcon = {
                        Row {
                            if (current.isNotEmpty()) IconButton({ updateSearch("") }) { Icon(Icons.Outlined.Close, "Clear search") }
                            if (products) IconButton({ submit() }, enabled = request == null && query.trim().length >= 2) {
                                Icon(Icons.Outlined.Search, if (sampleHint == null) "Search Open Food Facts" else "Search sample products")
                            }
                        }
                    })
                if (products || sampleHint != null) Text(sampleHint ?: "Search sends the product name or brand to Open Food Facts.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                if (selected.isNotEmpty()) LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(selected.keys.toList(), key = { it }) { id ->
                        val food = selected[id]?.base ?: return@items
                        SelectedFoodChip(food) { selected.remove(id) }
                    }
                }
                LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (products) {
                        items(matches, key = { it.barcode }) { product ->
                            val key = "product-${product.barcode}"
                            val portion = remember(product) { Portion.of(product, meal) }
                            CatalogRow(portion.base, product.barcode, key in selected) {
                                if (it) selected[key] = portion else selected.remove(key)
                            }
                        }
                        message?.let { item { Text(it, color = Palette.textSecondary) } }
                        if (request != null) item { LoadingRow("Searching foods…") }
                        else if (message != null && nextPage > 0) item {
                            TextButton({ message = null; request = SearchRequest(query.trim(), nextPage) }, Modifier.fillMaxWidth()) {
                                Text("Retry search", color = Palette.accent)
                            }
                        } else if (nextPage > 1) item {
                            TextButton({ request = SearchRequest(query.trim(), nextPage) }, Modifier.fillMaxWidth()) {
                                Text("More products", color = Palette.accent)
                            }
                        }
                    } else {
                        if (local.isEmpty()) item {
                            Text(if (recent.isEmpty()) "Logged foods will appear here." else "No matches in your history.",
                                color = Palette.textSecondary)
                        }
                        grouped.forEach { (heading, entries) ->
                            item { Text(heading, Modifier.padding(top = 10.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary) }
                            items(entries, key = { it.id }) { food ->
                                CatalogRow(food, null, food.id in selected) {
                                    if (it) selected[food.id] = Portion.of(food) else selected.remove(food.id)
                                }
                            }
                        }
                        if (localText.trim().length in 2..80) item {
                            TextButton({
                                focus.clearFocus()
                                products = true
                                updateSearch(localText)
                            }, Modifier.fillMaxWidth()) { Text("Search products instead", color = Palette.accent) }
                        }
                    }
                }
                if (selected.isNotEmpty()) PrimaryButton("Review ${selected.size} ${if (selected.size == 1) "item" else "items"}") {
                    focus.clearFocus()
                    draft.review = true
                }
            }
        }
    }
}

@Composable
private fun CatalogRow(food: FoodEntry, code: String?, selected: Boolean, toggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Checkbox, onValueChange = toggle)
        .padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FoodThumb(food, null, compact = true)
        Column(Modifier.weight(1f)) {
            Text(food.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(food.portion.takeIf { it.isNotBlank() }, "${kcalText(food.kcal)} kcal", code).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Icon(if (selected) Icons.Outlined.Check else Icons.Outlined.Add, null,
            Modifier.size(32.dp).background(if (selected) Palette.textPrimary else Palette.surface, CircleShape).padding(6.dp),
            tint = if (selected) Palette.background else Palette.textPrimary)
    }
}
