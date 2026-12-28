package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.BarcodeResult
import dev.watchtracker.data.food.BrandResult
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Product
import dev.watchtracker.ui.components.QuickFoodAction
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

private val sampleOats = Product("860004246480", "Rolled oats", null, "40 g", 40.0, 380.0,
    13.0, 67.0, 7.0, 10.0, 1.0, 4.0)

private fun sampleBarcode(code: String): BarcodeResult = when (code) {
    sampleOats.barcode -> BarcodeResult.Found(sampleOats)
    "12345670" -> BarcodeResult.Offline(code)
    "036000291452" -> BarcodeResult.NoNutrition(code, null, null, null)
    else -> BarcodeResult.NotFound(code)
}

/** Only reached by tapping a Quick Add tile. No meal writes, external lookups or uploads. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickFoodReview(action: QuickFoodAction, date: LocalDate, close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun finish() {
        android.widget.Toast.makeText(context, "Offline preview · Nothing saved", android.widget.Toast.LENGTH_SHORT).show()
        close()
    }
    when (action) {
        QuickFoodAction.SEARCH, QuickFoodAction.SCAN -> {
            val history = remember(date) {
                sampleLoggedMeal(date.minusDays(1).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant())
            }
            val catalog = remember {
                IngredientBarcodes(searchProducts = { query, _ ->
                    BrandResult.Matches(listOf(sampleOats).filter {
                        it.name.contains(query, ignoreCase = true) || it.barcode == query
                    }, false)
                }, lookup = { code ->
                    if (code == sampleOats.barcode) BarcodeResult.Found(sampleOats) else BarcodeResult.NotFound(code)
                })
            }
            var scanned by remember { mutableStateOf(emptyList<FoodEntry>()) }
            if (action == QuickFoodAction.SCAN && scanned.isEmpty()) {
                BarcodeBatchSheet(catalog, emptyList(), close,
                    lookupNote = "Offline sample · Try ${sampleOats.barcode}") { scanned = it }
            } else {
                FoodSearchSheet(history, date, close, initialSelection = scanned,
                    searchProducts = catalog.searchProducts, sampleHint = "Offline preview · Try rolled oats in Products") { _, _ -> finish() }
            }
        }
        QuickFoodAction.DESCRIBE, QuickFoodAction.IMPORT, QuickFoodAction.CAPTURE -> {
            val picker = when (action) {
                QuickFoodAction.IMPORT -> MealPicker.GALLERY
                QuickFoodAction.CAPTURE -> MealPicker.CAMERA
                else -> null
            }
            OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                Text("Offline preview · Nothing sent", Modifier.padding(horizontal = 20.dp), color = Palette.textSecondary)
                DescribeInput(Capture.Words("", submit = false, picker = picker), emptyList(), Meal.now(), {},
                    submitLabel = "Finish preview") { _, _ -> finish() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodFlowReview(route: String, close: () -> Unit) {
    val samples = remember {
        listOf(
            FoodEntry(name = "Avocado toast", portion = "1 slice", kcal = 196.0, iconKey = "avocado"),
            FoodEntry(name = "String cheese", portion = "1 piece", kcal = 45.0, fat = 3.0),
            FoodEntry(name = "Cottage cheese", portion = "100 g", kcal = 98.0, fat = 4.0),
            FoodEntry(name = "Bread", portion = "100 g", kcal = 245.0, fat = 2.5),
            FoodEntry(name = "Tomatoes", portion = "148 g", kcal = 27.0, carbs = 5.8, fat = .3, protein = 1.3, iconKey = "tomato"),
            FoodEntry(name = "Ground black pepper", portion = "100 g", kcal = 251.0, fat = 3.3, carbs = 64.0, protein = 10.4),
            FoodEntry(name = "Avocado", portion = "0.5 fruit (70 g)", kcal = 112.0, fat = 10.3),
            FoodEntry(name = "White rice", portion = "150 g", kcal = 195.0, carbs = 43.0),
            FoodEntry(name = "American cheese", portion = "1 slice", kcal = 77.0, fat = 6.0),
            FoodEntry(name = "Tomato sauce", portion = "1 cup", kcal = 52.0, carbs = 11.0, iconKey = "tomato"),
        )
    }
    val barcodes = remember {
        IngredientBarcodes(camera = { null }, searchProducts = { _, _ -> BrandResult.Matches(emptyList(), false) },
            lookup = { sampleBarcode(it) })
    }
    if (route.startsWith("food-draft-")) {
        RecipeDraftReview(route.removePrefix("food-draft-"), samples, barcodes, close)
        return
    }
    if (route.startsWith("food-log-")) {
        FoodLogReview(route.removePrefix("food-log-"), barcodes, close)
        return
    }
    val illustrations = route == "food-macro-illustrations"
    val over = route.startsWith("food-macro-006") || illustrations
    var logged by remember(route) {
        val now = java.time.Instant.now()
        val previous = if (over) listOf(
            FoodEntry(name = "Avocado with scrambled egg", kcal = 445.0, fat = 36.4, time = now.minusSeconds(7200)),
            FoodEntry(name = "Butter cookies", kcal = 215.0, fat = 12.4, time = now.minusSeconds(10800)),
            FoodEntry(name = "Fried chicken with corn", kcal = 510.0, fat = 30.6, time = now.minusSeconds(14400)),
        ) else emptyList()
        val extra = if (illustrations) listOf(
            samples.first().copy(iconKey = null, fat = 9.0, time = now.minusSeconds(3600)),
            FoodEntry(name = "Chicken curry", kcal = 210.0, fat = 8.5, time = now.minusSeconds(5400)),
            samples.first().copy(id = "toast-custom", name = "Avocado toast · custom icon", fat = 9.0, time = now.minusSeconds(18000)),
        ) else emptyList()
        val added = if (illustrations || route.endsWith("-logged")) listOf(FoodEntry(name = "Manual fat", portion = "5 g", kcal = 45.0, fat = 5.0)) else emptyList()
        mutableStateOf(previous + extra + added)
    }
    var message by remember { mutableStateOf("Sample data") }
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(message, color = Palette.textPrimary)
        when (route) {
            "food-ingredients", "food-ingredients-cheese", "food-ingredients-tomato",
            "food-create", "food-create-filled", "food-macro",
            "food-macro-006", "food-macro-006-logged", "food-macro-207", "food-macro-207-logged", "food-macro-illustrations" -> {
                var open by remember { mutableStateOf(true) }
                if (open) OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                    sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                    when (route) {
                        "food-macro", "food-macro-006", "food-macro-006-logged", "food-macro-207", "food-macro-207-logged", "food-macro-illustrations" ->
                            Sources(Macro.FAT, logged, logged.sumOf { it.fat }, if (over) 72 else 63, today) { logged = logged + it }
                        "food-create", "food-create-filled" -> CustomFoodEditor(null, close, close, allowCamera = false,
                            prefill = if (route == "food-create-filled") customLabel(
                                samples[3].copy(protein = 8.0, carbs = 48.0), "Bread", "", "1 serving", "100", "",
                            ) else null) {
                            message = "Saved sample · ${it.food.name}"
                            open = false
                        }
                        else -> {
                            var query by remember { mutableStateOf(when (route) {
                                "food-ingredients-cheese" -> "Cheese"
                                "food-ingredients-tomato" -> "Tomato"
                                else -> ""
                            }) }
                            Column(Modifier.fillMaxHeight(.94f).imePadding().padding(horizontal = 16.dp)) {
                                IngredientPicker(samples, query, { query = it }, barcodes, cancel = close) { foods ->
                                    message = foods.joinToString { it.name }
                                    open = false
                                }
                            }
                        }
                    }
                }
            }
            "food-ingredient-amount", "food-ingredient-adjusted" -> {
                val pepper = remember { recipeIngredient(samples[5]) }
                var open by remember { mutableStateOf(true) }
                if (open) IngredientAmountSheet(if (route == "food-ingredient-adjusted") pepper.resized(1.1) else pepper,
                    dismiss = close, remove = { message = "Removed"; open = false }) {
                    message = "Saved ${it.portion}"
                    open = false
                }
            }
            "food-recipe-empty", "food-recipe-avocado", "food-recipe-salad", "food-recipe-burgers" -> {
                val recipe = remember {
                    when (route) {
                        "food-recipe-avocado" -> Recipe("Avocado toast with fried egg", 1,
                            listOf(samples[5], samples[6], samples[3],
                                FoodEntry(name = "Fried egg", portion = "1 egg (55 g)", kcal = 95.0, fat = 7.0, protein = 6.0)
                            ).map(::recipeIngredient))
                        "food-recipe-salad" -> Recipe("Caprese salad", 4, listOf(samples[4],
                            FoodEntry(name = "Fresh mozzarella", portion = "226 g", kcal = 640.0, fat = 47.0, protein = 50.0),
                            FoodEntry(name = "Basil", portion = "8 g", kcal = 2.0),
                            FoodEntry(name = "Olive oil", portion = "27 g", kcal = 243.0, fat = 27.0),
                        ).map(::recipeIngredient))
                        "food-recipe-burgers" -> Recipe("Spicy black bean burgers", 4, listOf(
                            FoodEntry(name = "Breadcrumbs", portion = "100 g", kcal = 398.0, carbs = 72.0, protein = 13.0, fat = 5.0, iconKey = "bread"),
                            FoodEntry(name = "Black beans", portion = "390 g", kcal = 515.0, carbs = 92.0, protein = 35.0, fat = 2.0, iconKey = "beans"),
                        ).map(::recipeIngredient))
                        else -> null
                    }
                }
                var open by remember { mutableStateOf(true) }
                if (open) OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                    sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                    RecipeEditor(recipe, samples, {
                        message = "Saved sample · ${it.name}"
                        open = false
                    }, close, close, imported = route == "food-recipe-salad", barcodes = barcodes)
                }
            }
            else -> MyFoods(samples, today, null, { _, _ -> true },
                previewFavorite = route == "food-favorites",
                previewTab = when (route) {
                    "food-favorites", "food-favorites-empty" -> "Favorites"
                    "food-recipes", "food-recipes-empty" -> "Recipes"
                    "food-empty", "food-custom" -> "Custom"
                    else -> "Foods"
                },
                previewFoods = if (route == "food-custom") listOf(samples[3].copy(id = "sample-bread")) else emptyList(),
                previewRecipes = if (route == "food-recipes") listOf(
                    Recipe("Caprese salad", 1, listOf(recipeIngredient(FoodEntry(name = "Caprese salad",
                        portion = "1 bowl", kcal = 320.0, protein = 16.0, carbs = 10.0, fat = 24.0)))),
                ) else emptyList(),
                previewClose = close) { item, _ -> message = "Logged sample · ${item.name}" }
        }
    }
}
