package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.LoggedIngredient
import dev.watchtracker.data.food.Portion
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

/** Invokes the same editor, picker and keypad with a synthetic library. Never opens a camera or a real catalog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecipeDraftReview(
    route: String, foods: List<FoodEntry>, barcodes: IngredientBarcodes, close: () -> Unit,
) {
    val pepper = remember(foods) { recipeIngredient(foods.first { it.name == "Ground black pepper" }) }
    var saved by remember(route) { mutableStateOf<String?>(null) }
    if (saved != null) {
        Text(saved.orEmpty(), color = Palette.textPrimary)
        return
    }
    when (route) {
        "recipe-menu" -> MyFoods(foods, LocalDate.now(), null, { _, _ -> true },
            previewTab = "Recipes", previewClose = close, previewRecipeMenu = true, previewBarcodes = barcodes,
            previewImport = remember { sampleImport() }) { _, _ -> close() }
        "base", "menu", "cheese", "cheese-more", "cheese-added" -> {
            val searching = route == "cheese" || route == "cheese-more"
            val catalog = remember(foods, route) {
                if (!searching) foods else foods + listOf(
                    FoodEntry(name = "Cheese pizza", portion = "1 slice", kcal = 275.0),
                    FoodEntry(name = "Mexican cheese", portion = "25 g", kcal = 108.0),
                    FoodEntry(name = "Swiss cheese", portion = "1 slice", kcal = 99.0),
                    FoodEntry(name = "Cheese crackers", portion = "30 g", kcal = 130.0,
                        source = dev.watchtracker.data.food.FoodSource.BARCODE, barcode = "2000000000008"),
                )
            }
            val toast = remember {
                Portion.of(FoodEntry(name = "Avocado toast with fried egg", portion = "1 serving",
                    kcal = 80.0, fat = .8, carbs = 14.0, protein = 3.0,
                    ingredients = listOf(LoggedIngredient("Toast", "1 slice", 1.0))))
            }
            val extras = remember(route) {
                buildList {
                    if (route == "cheese-added") add(recipeIngredient(foods.first { it.name == "String cheese" }))
                    add(pepper)
                    add(recipeIngredient(foods.first { it.name == "Avocado" }))
                    add(recipeIngredient(FoodEntry(name = "Fried egg", portion = "1 egg", kcal = 90.0, protein = 6.0, fat = 7.0)))
                }
            }
            FoodItemEditor(toast, catalog, barcodes, close, close,
                initialMenu = route == "menu", initialExtras = extras,
                initialSearch = if (searching) "Cheese" else null,
                initialSelection = if (!searching) emptyList() else List(if (route == "cheese-more") 2 else 1) {
                    catalog.first { it.name == "String cheese" }
                }) {
                saved = it.base.name
            }
        }
        "amount", "gram", "110" -> IngredientAmountSheet(pepper, dismiss = close, remove = close,
            initialKeypad = when (route) {
                "amount" -> KeypadAmount("1", IngredientUnit.PORTION)
                "gram" -> KeypadAmount("1", IngredientUnit.GRAM)
                else -> KeypadAmount("110", IngredientUnit.GRAM)
            }) { saved = "${it.portion} · ${kcalText(it.scaled().kcal)} kcal" }
        else -> {
            val recipe = remember(route) {
                if (route == "tomato") null
                else if (route == "tomato-added") Recipe("Tomatoes", 1,
                    listOf(recipeIngredient(foods.first { it.name == "Tomatoes" })))
                else Recipe("Avocado toast", 1, buildList {
                    add(pepper)
                    add(recipeIngredient(foods.first { it.name == "Avocado" }))
                    add(recipeIngredient(foods.first { it.name == "Bread" }))
                    add(recipeIngredient(FoodEntry(name = "Fried egg", portion = "1 egg", kcal = 90.0, protein = 6.0, fat = 7.0)))
                })
            }
            val query = if (route == "tomato") "Tomato" else ""
            val selected = foods.filter { route == "tomato" && it.name == "Tomatoes" }
            OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                RecipeEditor(recipe, foods, { saved = it.name }, close, close, barcodes = barcodes,
                    start = if (route.endsWith("-added")) RecipeStart.BLANK else RecipeStart.SEARCH,
                    initialQuery = query, initialSelection = selected,
                    fromMeal = route == "tomato-added")
            }
        }
    }
}
