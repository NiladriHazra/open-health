package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.RubberSegment
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Favorites reference an existing log entry, so clearing a food also removes it from the library. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MyFoods(entries: List<FoodEntry>, date: LocalDate, foodAi: FoodAi?, updateIcon: (String, String?) -> Boolean,
    previewTab: String? = null, previewFoods: List<FoodEntry> = emptyList(), previewClose: () -> Unit = {},
    previewRecipes: List<Recipe> = emptyList(), previewFavorite: Boolean = false,
    previewRecipeMenu: Boolean = false, previewBarcodes: IngredientBarcodes? = null, preview: Boolean = previewTab != null,
    previewImport: RecipePreview? = null, onLog: (FoodEntry, Meal) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context, preview) { if (!preview) context.getSharedPreferences("food_library", 0) else null }
    var records by remember(prefs) {
        mutableStateOf(if (prefs == null) previewFoods.map { CustomFoodRecord(it) }
            else prefs.getStringSet("custom", null).orEmpty().mapNotNull(::customFoodRecord))
    }
    val custom = remember(records) { records.map { it.food } }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    fun updateCustom(next: List<CustomFoodRecord>) {
        prefs?.edit { putStringSet("custom", next.map { it.encode() }.toSet()) }
        records = next
        adding = false
        editId = null
    }
    fun readRecipes() = if (prefs == null) previewRecipes else prefs.getStringSet("recipes", null).orEmpty()
        .mapNotNull { runCatching { Recipe.parse(it) }.getOrNull() }.sortedBy { it.name }
    var recipes by remember(prefs) { mutableStateOf(readRecipes()) }
    fun updateRecipes(list: List<Recipe>) {
        prefs?.edit { putStringSet("recipes", list.map { it.serialize() }.toSet()) }
        recipes = list.sortedBy { it.name }
    }
    var favorites by remember { mutableStateOf(prefs?.getStringSet("saved", null) ?: if (previewFavorite) entries.take(1).map { it.id }.toSet() else emptySet()) }
    // Meal detail can add a favorite or save a recipe while this card is in the composition.
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { current, key ->
            if (key == "saved" || key == null) favorites = current.getStringSet("saved", null).orEmpty().toSet()
            if (key == "recipes" || key == null) recipes = readRecipes()
        }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val library = remember(entries, favorites) {
        entries.sortedWith(compareByDescending<FoodEntry> { it.id in favorites }.thenByDescending { it.time })
            .distinctBy { Triple(it.name.trim().lowercase(), it.portion.trim().lowercase(), it.kcal) }
    }
    val count = remember(library, favorites) { library.count { it.id in favorites } }
    val summary = "$count ${if (count == 1) "favorite" else "favorites"} · ${recipes.size} ${if (recipes.size == 1) "recipe" else "recipes"} · ${custom.size} custom"
    val scaledWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    val compact = scaledWidth < 410
    val counts = @Composable {
        if (!compact) Text(summary, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        else Row(Modifier.clearAndSetSemantics { contentDescription = summary },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(Icons.Outlined.FavoriteBorder to count, Icons.Outlined.MenuBook to recipes.size,
                Icons.Outlined.Restaurant to custom.size).forEach { (icon, number) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(icon, null, Modifier.size(15.dp), tint = Palette.textSecondary)
                    Text(number.toString(), style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                }
            }
        }
    }
    var expanded by rememberSaveable { mutableStateOf(previewTab != null) }
    Row(Modifier.fillMaxWidth().pressSquish().softCard()
        .clickable(role = Role.Button) { expanded = true }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        dev.watchtracker.ui.components.ObjectArt(dev.watchtracker.R.drawable.art_foods, 52.dp)
        Column(Modifier.weight(1f)) {
            Text("My foods", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            counts()
        }
        Chevron()
    }
    if (!expanded) return
    var query by rememberSaveable { mutableStateOf("") }
    var meal by rememberSaveable { mutableStateOf(Meal.now()) }
    var tab by rememberSaveable { mutableStateOf(previewTab ?: "Foods") }
    val canImport = if (preview) previewImport != null else foodAi != null
    var importing by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var recipeStart by rememberSaveable { mutableStateOf(RecipeStart.BLANK) }
    var recipeMenu by rememberSaveable { mutableStateOf(previewRecipeMenu) }
    var originalId by rememberSaveable { mutableStateOf<String?>(null) }
    val original = recipes.firstOrNull { it.id == originalId }
    val barcodes = remember(preview, previewBarcodes) { if (!preview) IngredientBarcodes() else previewBarcodes }
    var editingIcon by rememberSaveable { mutableStateOf<String?>(null) }
    val savedOnly = tab == "Favorites"
    val allFoods = remember(library, custom) { custom + library }
    val sections = remember(library, custom, query, tab, favorites) {
        foodSections(when {
            savedOnly -> library.filter { it.id in favorites }
            tab == "Custom" -> custom
            else -> library
        }, query)
    }
    val matchedRecipes = remember(recipes, query) { recipes.filter { matchesRecipe(it, query) } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(query, tab) { listState.scrollToItem(0) }
    OpenHealthBottomSheet(onDismissRequest = { expanded = false; previewClose() }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        if (adding) {
            CustomFoodEditor(records.firstOrNull { it.food.id == editId },
                close = { adding = false; editId = null }, allowCamera = !preview,
                remove = { updateCustom(records.filterNot { it.food.id == editId }) }) { record ->
                updateCustom(records.filterNot { it.food.id == record.food.id } + record)
                query = ""
            }
            return@OpenHealthBottomSheet
        }
        editingIcon?.let { id ->
            allFoods.firstOrNull { it.id == id }?.let { food ->
                FoodIconPicker(food, dismiss = { editingIcon = null }) { key ->
                    updateIcon(id, key)
                }
            }
        }
        if (importing && canImport) {
            RecipeImportScreen(foodAi, allFoods, preview = previewImport.takeIf { preview }, barcodes = barcodes,
                onBack = { importing = false },
                onManual = { importing = false; originalId = null; recipeStart = RecipeStart.BLANK; editing = true },
                onSave = { recipe ->
                    updateRecipes(recipes + recipe)
                    query = ""
                    importing = false
                })
            return@OpenHealthBottomSheet
        }
        if (editing) {
            RecipeEditor(original, allFoods,
                barcodes = barcodes, start = recipeStart,
                onSave = { recipe ->
                    updateRecipes(recipes.filterNot { it.id == recipe.id } + recipe)
                    query = ""
                    editing = false
                },
                onRemove = { updateRecipes(recipes.filterNot { it.id == original?.id }); editing = false },
                onBack = { editing = false },
            )
            return@OpenHealthBottomSheet
        }
        val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .74f) else Palette.textSecondary
        val hasItems = if (tab == "Recipes") matchedRecipes.isNotEmpty() else sections.isNotEmpty()
        var chooseMeal by remember { mutableStateOf(false) }
        var jump by remember { mutableStateOf(false) }
        fun createFood() { tab = "Custom"; editId = null; adding = true }
        fun createRecipe(mode: RecipeStart) {
            recipeMenu = false
            originalId = null
            recipeStart = mode
            editing = true
        }
        fun newRecipe() {
            if (hasItems || query.isNotBlank()) createRecipe(RecipeStart.BLANK) else recipeMenu = true
        }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("My foods", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    counts()
                }
                if (compact) GlassIconButton({ if (tab == "Recipes") newRecipe() else createFood() }) {
                    Icon(Icons.Filled.Add, if (tab == "Recipes") "New recipe" else "Add food", tint = Palette.accent)
                } else when (tab) {
                    "Recipes" -> GlassTextButton({ newRecipe() }) { Text("+ New recipe") }
                    else -> GlassTextButton({ createFood() }) { Text("+ Add food") }
                }
            }
            TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = secondary) },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) {
                    Icon(Icons.Outlined.Close, "Clear search", tint = Palette.textPrimary)
                } },
                placeholder = { Text(when {
                    compact -> "Search"
                    tab == "Recipes" -> "Recipe or ingredient"
                    else -> "Name, portion or barcode"
                }, color = secondary) }, container = Palette.surface)
            val tabs = listOf("Foods", "Favorites", "Recipes", "Custom")
            RubberSegment(tabs.map { if (compact && it == "Favorites") "Saved" else it }, tabs.indexOf(tab), {
                tab = tabs[it]
                query = ""
            }, height = 40.dp)
            if (hasItems) Row(Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton({ chooseMeal = true }) {
                        Text("${date.format(DateTimeFormatter.ofPattern("MMM d"))} · ${meal.label}", color = Palette.textPrimary)
                        Chevron(tint = secondary, size = 16.dp)
                    }
                    GlassMenu(chooseMeal, { chooseMeal = false }) {
                        Meal.entries.forEach { option ->
                            GlassMenuItem(option.label, { meal = option; chooseMeal = false })
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (tab == "Recipes" && canImport) GlassTextButton({ importing = true }) {
                    Text(if (compact) "Import" else "Import recipe")
                }
                if (tab != "Recipes" && sections.size > 1) Box {
                    TextButton({ jump = true }) { Text("A–Z", color = Palette.accent) }
                    GlassMenu(jump, { jump = false }) {
                        sections.forEach { section ->
                            GlassMenuItem(section.letter, {
                                jump = false
                                scope.launch { listState.animateScrollToItem(section.start) }
                            })
                        }
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = listState, contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!hasItems) {
                    item {
                        val emptyHeight = if (tab == "Recipes" && query.isBlank()) Modifier.fillParentMaxHeight(.9f) else Modifier
                        Column(Modifier.fillParentMaxWidth().then(emptyHeight).heightIn(min = 300.dp).padding(horizontal = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            val searching = query.isNotBlank()
                            Icon(when {
                                searching -> Icons.Outlined.Search
                                savedOnly -> Icons.Outlined.FavoriteBorder
                                tab == "Recipes" -> Icons.Outlined.MenuBook
                                else -> Icons.Outlined.Restaurant
                            }, null, Modifier.size(34.dp), tint = secondary)
                            Spacer(Modifier.height(12.dp))
                            Text(when {
                                searching -> "No matches"
                                savedOnly -> "No favorites yet"
                                tab == "Recipes" -> "No recipes yet"
                                tab == "Custom" -> "No custom foods yet"
                                else -> "No foods yet"
                            }, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(when {
                                searching -> "Try another search."
                                savedOnly -> "Tap a heart in Foods to save a favorite."
                                tab == "Recipes" -> "Combine ingredients into a meal you can log again."
                                tab == "Custom" -> "Save a serving and its nutrients for next time."
                                else -> "Foods you log will appear here."
                            }, color = secondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(20.dp))
                            Box {
                                PrimaryButton(when {
                                    searching -> "Clear search"
                                    savedOnly -> "Browse foods"
                                    tab == "Recipes" -> "+ Add recipe"
                                    else -> "+ Add custom food"
                                }, Modifier.widthIn(max = 240.dp)) {
                                    when {
                                        searching -> query = ""
                                        savedOnly -> tab = "Foods"
                                        tab == "Recipes" -> recipeMenu = true
                                        else -> createFood()
                                    }
                                }
                                if (tab == "Recipes" && !searching) GlassMenu(recipeMenu, { recipeMenu = false }) {
                                    if (canImport) GlassMenuItem("Import recipe", { recipeMenu = false; importing = true }, icon = Icons.Outlined.MenuBook)
                                    if (barcodes != null) GlassMenuItem("Scan barcode", { createRecipe(RecipeStart.SCAN) }, icon = Icons.Outlined.QrCodeScanner)
                                    GlassMenuItem("Search foods", { createRecipe(RecipeStart.SEARCH) }, icon = Icons.Outlined.Search)
                                    GlassMenuItem("Blank recipe", { createRecipe(RecipeStart.BLANK) }, icon = Icons.Filled.Add)
                                }
                            }
                        }
                    }
                    return@LazyColumn
                }
                if (tab == "Recipes") {
                    items(matchedRecipes, key = { it.id }) { recipe ->
                        val serving = remember(recipe) { recipe.serving() }
                        Column(Modifier.fillMaxWidth().softCard().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                FoodThumb(serving, null, compact)
                                Column(Modifier.weight(1f)) {
                                    Text(recipe.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                    val n = recipe.ingredients.size
                                    Text("$n ${if (n == 1) "ingredient" else "ingredients"} · ${kcalText(serving.kcal)} kcal per serving",
                                        color = secondary, style = MaterialTheme.typography.bodyMedium)
                                }
                                IconButton({ originalId = recipe.id; recipeStart = RecipeStart.BLANK; editing = true }) {
                                    Icon(Icons.Outlined.Edit, "Edit ${recipe.name}", tint = Palette.textPrimary)
                                }
                                IconButton({ expanded = false; onLog(serving, meal) }) {
                                    Icon(Icons.Filled.Add, "Add 1 serving to ${meal.label.lowercase()}", tint = Palette.accent)
                                }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                MacroChips(serving.protein, serving.carbs, serving.fat)
                            }
                        }
                    }
                    return@LazyColumn
                }
                sections.forEach { section ->
                    item(key = "heading-${section.letter}") {
                        Text(section.letter, Modifier.padding(vertical = 4.dp).semantics { heading() },
                            color = secondary, style = MaterialTheme.typography.titleSmall)
                    }
                    items(section.foods, key = { it.id }) { food ->
                        val saved = food.id in favorites
                        Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp)).padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (tab == "Custom") {
                                FoodThumb(food, null, compact)
                            } else {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Button) { editingIcon = food.id }
                                    .semantics { contentDescription = "Edit icon for ${food.name}" },
                                    contentAlignment = Alignment.Center) { FoodThumb(food, null, compact) }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(food.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text(listOf("${kcalText(food.kcal)} kcal", food.portion).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, color = secondary)
                            }
                            if (tab == "Custom") IconButton({ editId = food.id; adding = true }) {
                                Icon(Icons.Outlined.Edit, "Edit ${food.name}", tint = secondary)
                            } else IconButton({
                                favorites = if (saved) favorites - food.id else favorites + food.id
                                prefs?.edit { putStringSet("saved", favorites) }
                            }, Modifier.semantics { toggleableState = ToggleableState(saved) }) {
                                Icon(if (saved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    "Favorite ${food.name}", tint = if (saved) ProteinInk else secondary)
                            }
                            val logFood = { expanded = false; onLog(food, meal) }
                            if (compact) IconButton(logFood) {
                                Icon(Icons.Filled.Add, "Add ${food.name} to ${meal.label}", tint = Palette.accent)
                            } else dev.watchtracker.ui.components.CardPill("Add", logFood, quiet = true)
                        }
                    }
                }
            }
        }
    }
}
