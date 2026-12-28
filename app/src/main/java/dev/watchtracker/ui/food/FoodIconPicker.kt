package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.R
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

/** Stable IDs keep the saved log independent of the device's emoji font. */
internal data class FoodSymbol(val key: String, val glyph: String, val category: String, val aliases: String) {
    val title = key.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal object FoodSymbols {
    private fun category(group: String, vararg entries: String) = entries.map {
        val parts = it.split(' ', limit = 3)
        FoodSymbol(parts[0], parts[1], group, parts.getOrElse(2) { "" })
    }
    private val all = category("Baked goods",
        "bread 🍞 toast loaf", "baguette 🥖 bread", "croissant 🥐 pastry", "bagel 🥯",
        "pancakes 🥞 breakfast", "pretzel 🥨", "flatbread 🫓 roti naan tortilla chapati paratha",
        "sandwich 🥪 sandwich toast", "waffle 🧇") +
        category("Condiments",
            "salt 🧂 salt seasoning sodium", "pepper 🫙 pepper seasoning ground black pepper",
            "sauce 🥫 chili tomato relish", "vinegar 🍶 balsamic dressing", "chili 🌶️ hot sauce spice", "honey 🍯 syrup",
            "butter 🧈 ghee margarine", "olive 🫒 oil", "garlic 🧄", "herbs 🌿 mint basil parsley cilantro",
            "lemon 🍋 lime citrus", "jar 🫙 jam sauce chutney pickle preserves", "dressing 🥣 dip ketchup sauce gravy") +
        category("Meals",
            "rice 🍚 steamed bowl", "curry 🍛 dal lentils biryani", "noodles 🍜 ramen pho",
            "pasta 🍝 spaghetti", "soup 🍲 stew broth", "salad 🥗 greens", "sushi 🍣",
            "dumpling 🥟 momo", "wrap 🌯 burrito roll", "pita 🥙 falafel", "taco 🌮",
            "pizza 🍕", "burger 🍔 hamburger", "fries 🍟 potatoes", "sandwich_roll 🌭 hot dog", "bento 🍱 lunch") +
        category("Dairy & protein",
            "milk 🥛 dairy yogurt", "cheese 🧀 paneer", "egg 🥚 eggs", "omelet 🍳 omelette breakfast",
            "chicken 🍗 poultry drumstick", "meat 🍖 lamb", "steak 🥩 beef", "bacon 🥓 pork",
            "fish 🐟 salmon tuna", "shrimp 🍤 prawn", "crab 🦀", "peanuts 🥜 nuts peanut butter",
            "beans 🫘 chickpeas lentils legumes", "chestnut 🌰 nuts") +
        category("Fruit",
            "apple 🍎", "banana 🍌", "orange 🍊 mandarin", "pear 🍐", "grapes 🍇", "mango 🥭",
            "pineapple 🍍", "strawberry 🍓 berries", "cherries 🍒", "watermelon 🍉", "melon 🍈",
            "peach 🍑", "kiwi 🥝", "coconut 🥥", "blueberries 🫐 berries") +
        category("Vegetables",
            "carrot 🥕", "potato 🥔", "sweet_potato 🍠", "corn 🌽", "tomato 🍅", "cucumber 🥒",
            "avocado 🥑 guacamole", "broccoli 🥦", "spinach 🥬 lettuce greens cabbage",
            "eggplant 🍆 aubergine", "mushroom 🍄", "onion 🧅", "bell_pepper 🫑 capsicum") +
        category("Drinks",
            "water 💧 hydration", "coffee ☕ latte espresso cappuccino", "tea 🍵 chai matcha",
            "juice 🧃", "smoothie 🥤 shake cola soda", "wine 🍷", "beer 🍺", "cocktail 🍹") +
        category("Desserts", "cake 🍰", "cupcake 🧁", "chocolate 🍫", "cookie 🍪 biscuit",
            "ice_cream 🍨 gelato", "donut 🍩 doughnut", "pie 🥧", "pudding 🍮", "candy 🍬", "popcorn 🍿")
    val categories = listOf("All") + all.map { it.category }.distinct()
    private val byKey = all.associateBy { it.key }
    private val words = Regex("[a-z]+")
    private val byName = buildMap {
        all.forEach { item -> item.aliases.split(' ').filter { it.isNotEmpty() }.forEach { put(it, item) } }
        all.forEach { put(it.key.replace('_', ' '), it) }
        mapOf("raita" to "dressing", "almonds" to "chestnut", "cashews" to "peanuts",
            "coke" to "smoothie", "barfi" to "candy", "yoghurt" to "milk").forEach { (term, key) ->
            put(term, byKey.getValue(key))
        }
    }
    // A visual hint only. Do not assign an icon key or infer nutrients from a name.
    fun suggest(name: String): FoodSymbol? {
        val normalized = name.lowercase().trim()
        return byName[normalized] ?: words.findAll(normalized).mapNotNull { byName[it.value] }.lastOrNull()
    }

    private val chickenStyles = setOf("roast", "roasted", "fried", "grilled", "leg", "drumstick", "drumsticks")
    private val fatLabels = setOf("manual fat", "custom fat", "fat")

    // The illustration is a display fallback only. A saved photo or icon always wins.
    fun illustration(food: FoodEntry): Int? {
        if (food.iconKey != null || food.photo != null) return null
        val name = food.name.lowercase().trim()
        // Match whole ingredient names so a seasoning never stands in for a meal.
        when (name) {
            "tomato", "tomatoes", "fresh tomato", "fresh tomatoes", "roma tomatoes", "cherry tomatoes" ->
                return R.drawable.food_art_tomato
            "mozzarella", "fresh mozzarella", "mozzarella cheese", "fresh mozzarella cheese", "buffalo mozzarella" ->
                return R.drawable.food_art_mozzarella
            "basil", "fresh basil", "basil leaves", "fresh basil leaves" -> return R.drawable.food_art_basil
            "balsamic glaze", "balsamic reduction", "balsamic vinegar glaze" -> return R.drawable.food_art_balsamic_glaze
            "salt", "sea salt", "table salt", "kosher salt", "iodized salt" -> return R.drawable.food_art_salt
            "black pepper", "ground black pepper", "freshly ground black pepper", "cracked black pepper",
            "black peppercorns" -> return R.drawable.food_art_black_pepper
        }
        val terms = words.findAll(name).map { it.value }.toSet()
        return when {
            name in fatLabels || name == "olive oil" || name.endsWith(" olive oil") -> R.drawable.food_art_olive_oil
            "cookie" in terms || "cookies" in terms -> R.drawable.food_art_cookies
            "chicken" in terms && ("curry" in terms || "butter chicken" in name) -> R.drawable.food_art_chicken_curry
            "avocado" in terms && ("toast" in terms || "bread" in terms) -> R.drawable.food_art_avocado_toast
            "avocado" in terms || "avocados" in terms -> R.drawable.food_art_avocado
            "chicken" in terms && (name == "chicken" || terms.any { it in chickenStyles }) -> R.drawable.food_art_roast_chicken
            else -> null
        }
    }

    fun find(key: String?) = key?.let(byKey::get)
    fun search(group: String, query: String): List<FoodSymbol> {
        val words = query.trim().lowercase().split(Regex("\\s+"))
        return all.filter { symbol ->
            (group == "All" || symbol.category == group) && words.all {
                it in symbol.title.lowercase() || it in symbol.aliases || it == symbol.glyph
            }
        }
    }
}

@Composable
internal fun FoodIconButton(food: FoodEntry, onOpen: () -> Unit) {
    val artwork = remember(food.name, food.iconKey, food.photo) { FoodSymbols.illustration(food) }
    val icon = FoodSymbols.find(food.iconKey) ?: if (artwork == null) FoodSymbols.suggest(food.name) else null
    Box(Modifier.size(50.dp).pressSquish().clip(RoundedCornerShape(15.dp)).background(Palette.surfaceHigh)
        .clickable(role = Role.Button, onClickLabel = "Edit food icon", onClick = onOpen)
        .semantics { contentDescription = "Edit icon for ${food.name}, ${icon?.title ?: "default"}" },
        contentAlignment = Alignment.Center) {
        if (artwork != null) Image(painterResource(artwork), null, Modifier.size(44.dp))
        else if (icon != null) Text(icon.glyph, Modifier.clearAndSetSemantics {}, fontSize = 26.sp)
        else Icon(Icons.Outlined.Restaurant, null, Modifier.size(23.dp), tint = Palette.textSecondary)
        Icon(Icons.Outlined.Edit, null, Modifier.align(Alignment.BottomEnd).size(18.dp).background(Palette.surface, CircleShape)
            .padding(3.dp), tint = Palette.textPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodIconPicker(food: FoodEntry, dismiss: () -> Unit,
    initialCategory: String = "All", save: (String?) -> Boolean) {
    var query by rememberSaveable(food.id) { mutableStateOf("") }
    var group by rememberSaveable(food.id) { mutableStateOf(initialCategory) }
    var choice by rememberSaveable(food.id) { mutableStateOf(FoodSymbols.find(food.iconKey)?.key) }
    var failed by remember(food.id) { mutableStateOf(false) }
    val matches = remember(group, query) { FoodSymbols.search(group, query) }
    val chosen = FoodSymbols.find(choice)
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Food icon", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    Text(food.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        color = Palette.textSecondary)
                }
                GlassIconButton(dismiss) { Icon(Icons.Outlined.Close, "Cancel icon change", tint = Palette.textPrimary) }
            }
            TextField(query, { query = it; group = "All" }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, placeholder = { Text("Search for an icon") },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FoodSymbols.categories) { label ->
                    FilterChip(group == label, { group = label }, { Text(label) })
                }
            }
            if (matches.isEmpty()) {
                Text("No matching icons. Try another name or category.", Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    color = Palette.textSecondary)
            } else {
                LazyVerticalGrid(columns = GridCells.Adaptive(48.dp), modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .heightIn(max = 324.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(matches, key = { it.key }) { symbol ->
                        val active = choice == symbol.key
                        val shape = RoundedCornerShape(14.dp)
                        Box(Modifier.height(51.dp).padding(horizontal = 2.dp).clip(shape)
                            .then(if (active) Modifier.background(Palette.accent.copy(.10f)).border(1.dp, Palette.accent, shape) else Modifier)
                            .clickable(role = Role.RadioButton) { choice = symbol.key; failed = false }
                            .semantics { selected = active; contentDescription = symbol.title }, contentAlignment = Alignment.Center) {
                            Text(symbol.glyph, Modifier.clearAndSetSemantics {}, fontSize = 28.sp)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(chosen?.let { "${it.glyph}  ${it.title}" } ?: "Default image", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                TextButton({ choice = null; failed = false }, enabled = choice != null) { Text("Use default") }
            }
            if (failed) Text("Couldn’t save this icon. Please try again.", color = Palette.critical)
            PrimaryButton("Save icon", Modifier.fillMaxWidth(), enabled = choice != food.iconKey) {
                if (save(choice)) dismiss() else failed = true
            }
        }
    }
}
