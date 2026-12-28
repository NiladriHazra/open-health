package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.screens.CoachDraft
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** No saved food history, account or gateway. Only the explicit lens route uses a device camera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogReview(route: String, close: () -> Unit) {
    val page = route.removePrefix("food-catalog-")
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val samples = remember(today) {
        val at = today.atTime(12, 48).atZone(zone).toInstant()
        listOf(
            FoodEntry(name = "Avocado toast with fried egg", portion = "1 serving", kcal = 577.0, meal = Meal.LUNCH,
                time = at, fat = 26.8, carbs = 80.0, protein = 22.0, iconKey = "avocado",
                additionalNutrients = mapOf(Nutrient.CHOLESTEROL to 186.7, Nutrient.SATURATED to 8.1)),
            FoodEntry(name = "Coffee latte", portion = "236.59 ml", kcal = 122.0, meal = Meal.LUNCH,
                time = at, fat = 6.5, carbs = 14.7, protein = 5.0, iconKey = "coffee",
                additionalNutrients = mapOf(Nutrient.CHOLESTEROL to 20.0, Nutrient.SATURATED to 2.1)),
            FoodEntry(name = "Yoghurt", time = at.minusSeconds(86400), portion = "100 g", kcal = 74.0),
            FoodEntry(name = "Chicken fried steak", time = at.minusSeconds(87000), portion = "3 oz", kcal = 228.0, iconKey = "steak"),
            FoodEntry(name = "Crumbed chicken breast steaks", time = at.minusSeconds(89000), portion = "1 steak", kcal = 192.0),
            FoodEntry(name = "Chicken steak", time = at.minusSeconds(91000), portion = "1 serving", kcal = 302.0),
        )
    }
    val scanner = remember { IngredientBarcodes(camera = { null }, searchProducts = { _, _ ->
        BrandResult.Matches(emptyList(), false)
    }, lookup = { BarcodeResult.NotFound(it) }) }
    when (page) {
        "lens" -> OfflineMealLens(close)
        "capture" -> CapturePhotoReview(close)
        "ingredients" -> {
            var manual by remember { mutableStateOf(false) }
            var saved by remember { mutableStateOf<Recipe?>(null) }
            val sample = remember { sampleImport("INGREDIENTS") }
            val done = saved
            when {
                done != null -> MyFoods(samples, today, null, { _, _ -> true },
                    previewTab = "Recipes", previewClose = close, previewBarcodes = scanner,
                    previewImport = sample.copy(step = null), previewRecipes = listOf(done)) { _, _ -> close() }
                manual -> RecipeEditor(null, samples, { saved = it }, close, { manual = false }, barcodes = scanner)
                else -> RecipeImportScreen(null, samples, close, { manual = true }, { saved = it },
                    preview = sample, barcodes = scanner)
            }
        }
        "query", "picked", "mixed" -> {
            val selection = when (page) {
                "picked" -> listOf(samples[3])
                "mixed" -> listOf(samples[2], samples[3])
                else -> emptyList()
            }
            FoodSearchSheet(samples, today, close, initialText = if (page == "mixed") "" else "Chicken steak",
                initialSelection = selection, searchProducts = scanner.searchProducts) { _, _ -> close() }
        }
        "manual" -> BarcodeBatchSheet(scanner, emptyList(), close, initialManual = true) { close() }
        "label", "fat", "energy", "cholesterol" -> {
            var foods by remember { mutableStateOf(samples.take(2) + FoodEntry(name = "Manual fat",
                time = samples.first().time.minusSeconds(900), fat = 5.0, kcal = 45.0, portion = "5 g")) }
            var goals by remember { mutableStateOf(listOf(NutrientGoal(Nutrient.CHOLESTEROL, GoalKind.LIMIT, 300.0, 50.0))) }
            var extra by remember { mutableStateOf(listOf(NutrientEntry(Nutrient.CHOLESTEROL, 50.0, samples.first().time.minusSeconds(1200)))) }
            DailyFacts(foods, today, goals, extra, { goals = it }, { extra = it },
                add = { foods = foods + it }, preview = page, close = close)
        }
        "icon", "icons", "changed" -> {
            val item = remember { recipeIngredient(FoodEntry(name = "Ground black pepper", portion = "100 g",
                kcal = 251.0, protein = 10.4, carbs = 64.0, fat = 3.3, iconKey = if (page == "changed") "salt" else "pepper")) }
            var result by remember { mutableStateOf<Ingredient?>(null) }
            val updated = result
            if (updated == null) IngredientCorrection(item, close, startIcons = page == "icons") { result = it }
            else IngredientAmountSheet(updated, close, close) { close() }
        }
        "import", "processing", "photo-review" -> CatalogPhotoReview(page, samples.take(2), scanner, close)
        else -> {
            var rows by remember { mutableStateOf(samples.take(2).mapIndexed { i, food ->
                ReviewRow(food.id, Portion.of(food).copy(factor = if (page == "reviewed" && i == 0) 2.0 else 1.0))
            }) }
            var meal by remember { mutableStateOf(Meal.LUNCH) }
            var keypad by remember { mutableStateOf(page == "serving" || page == "doubled") }
            OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                ReadyBody(Capture.Words(""), Stage.Ready(null, null), rows, { rows = it }, meal, { meal = it },
                    null, "", FoodTotals.of(emptyList()), { close() }, { close() }, barcodes = scanner)
                if (keypad) ServingKeypad(rows.first().portion, { keypad = false }, if (page == "doubled") "2" else "1") { next ->
                    rows = listOf(rows.first().copy(portion = next)) + rows.drop(1)
                    keypad = false
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CatalogPhotoReview(page: String, foods: List<FoodEntry>, scanner: IngredientBarcodes, close: () -> Unit) {
    val pictures = remember {
        val tiles = listOf("🍳", "☕").map { icon ->
            val tile = android.graphics.Bitmap.createBitmap(230, 230, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                val canvas = android.graphics.Canvas(tile)
                canvas.drawColor(0xFFF6EEDC.toInt())
                canvas.drawText(icon, 115f, 172f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 156f
                    textAlign = android.graphics.Paint.Align.CENTER
                })
                jpeg(tile)
            } finally { tile.recycle() }
        }
        dev.watchtracker.data.CoachAttachment("Sample", tiles, false)
    }
    var rows by remember { mutableStateOf(foods.map { ReviewRow(it.id, Portion.of(it)) }) }
    var meal by remember { mutableStateOf(Meal.LUNCH) }
    var capture by remember { mutableStateOf(Capture.Words("", submit = false, photos = pictures)) }
    var state by remember { mutableStateOf(page) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        when (state) {
            "import" -> DescribeInput(capture, emptyList(), meal, {}, allowPicker = false) { text, photos ->
                capture = Capture.Words(text, photos = photos)
                state = "photo-review"
            }
            "processing" -> LoadingBody(capture, close)
            else -> ReadyBody(capture, Stage.Ready(null, null), rows, { rows = it }, meal, { meal = it },
                null, "", FoodTotals.of(emptyList()), { close() }, { close() }, barcodes = scanner)
        }
    }
}


/** Real picker and normal editor, with no AI client, send callback, persistence or auto-shutter. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineMealLens(close: () -> Unit) {
    var editor by remember { mutableStateOf<Capture.Words?>(null) }
    val draft = remember { CoachDraft() }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Text("Offline preview · Nothing sent", Modifier.padding(horizontal = 20.dp), color = Palette.textSecondary)
        val photo = editor
        if (photo == null) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp)) {
                fun edit() { editor = Capture.Words("", submit = false, photos = draft.file) }
                MealPhotoPicker(draft, MealPicker.CAMERA, describe = ::edit)
                TextButton(::edit, enabled = !draft.loading) { Text("Describe meal") }
            }
        } else {
            DescribeInput(photo, emptyList(), Meal.LUNCH, {}, allowPicker = false) { _, _ -> close() }
        }
    }
}
