package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.R
import dev.watchtracker.data.CoachAttachment
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.components.SheetGrabber
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

internal fun sampleLoggedMeal(at: java.time.Instant) = listOf(
        FoodEntry(time = at, name = "Linzer cookies", portion = "6 cookies", kcal = 2820.0, fat = 126.0, carbs = 384.0, protein = 48.0),
        FoodEntry(time = at, name = "Candied almonds", portion = "118.29 ml", kcal = 380.0, fat = 24.0, carbs = 30.0, protein = 11.0),
        FoodEntry(time = at, name = "Avocado toast", portion = "1 toast", kcal = 189.0, fat = 8.0, carbs = 24.0, protein = 5.0),
    )

/** Sample meals only. No scanner, external catalog, camera, storage writes or AI gateway. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodLogReview(route: String, source: IngredientBarcodes, close: () -> Unit) {
    val toast = remember { FoodEntry(name = "Avocado toast with fried egg", portion = "1 serving",
        kcal = 577.0, protein = 25.0, carbs = 80.0, fat = 17.5, iconKey = "avocado") }
    val coffee = remember { FoodEntry(name = "Coffee latte", portion = "1 cup", kcal = 122.0,
        protein = 8.0, carbs = 15.0, fat = 3.3, iconKey = "coffee") }
    val oats = remember { Product("860004246480", "Rolled oats", null, "40 g", 40.0,
        380.0, 13.0, 67.0, 7.0, 10.0, 1.0, 4.0).ingredientEntry()!! }
    val ingredient = remember { FoodEntry(name = "Chocolate chip sea salt cookies", portion = "2 cookies",
        kcal = 146.0, fat = 5.0, carbs = 24.0, protein = 1.0, iconKey = "cookie", barcode = "4006381333931", source = FoodSource.BARCODE) }
    val sauce = remember { FoodEntry(name = "Sea salt caramel sauce", portion = "354.88 ml",
        kcal = 1060.0, carbs = 265.0) }
    val scannerPages = setOf("scan", "multi", "batch", "pair", "manual", "digits")
    val description = "Avocado toast with cookies"
    var page by remember(route) { mutableStateOf(route) }
    var text by remember(route) { mutableStateOf(if (route == "empty") "" else description) }
    var meal by remember { mutableStateOf(Meal.BREAKFAST) }
    val photoFlow = route in setOf("loading", "ready", "review", "missing")
    val context = LocalContext.current
    val photos = remember(photoFlow, context) {
        if (!photoFlow) null else {
            val tile = android.graphics.Bitmap.createBitmap(384, 384, android.graphics.Bitmap.Config.ARGB_8888)
            try {
                val canvas = android.graphics.Canvas(tile)
                canvas.drawColor(0xFFEFE5DA.toInt())
                canvas.drawCircle(188f, 192f, 168f, android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
                context.getDrawable(R.drawable.food_art_avocado_toast)?.apply {
                    setBounds(30, 50, 276, 296)
                    draw(canvas)
                }
                context.getDrawable(R.drawable.food_art_cookies)?.apply {
                    setBounds(175, 142, 348, 315)
                    draw(canvas)
                }
                CoachAttachment("Sample", listOf(jpeg(tile)), false)
            } finally { tile.recycle() }
        }
    }
    var rows by remember(route) { mutableStateOf(if (photoFlow) sampleLoggedMeal(java.time.Instant.now()).map { ReviewRow(it.id, Portion.of(it)) } else listOf(
        ReviewRow(toast.id, Portion.of(toast)),
        ReviewRow(coffee.id, Portion.of(coffee), removed = route == "removed"),
    )) }
    var message by remember { mutableStateOf("Offline preview") }
    if (page !in setOf("trends", "energy-history", "energy-sparse")) Text(message, Modifier.padding(18.dp), color = Palette.textPrimary)
    when (page) {
        "done" -> Unit
        "trends", "energy-history", "energy-sparse" -> {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val history = remember(today, zone, page) {
                val days = if (page == "trends") 12 else 180
                (0 until days).filter { page != "energy-sparse" || it in setOf(0, 2, 5, 6, 12) }
                    .map { i -> toast.copy(time = today.minusDays(i.toLong()).atTime(12, 0).atZone(zone).toInstant(),
                    kcal = 550.0 + (i * 37 % 150), carbs = 60.0 + (i * 12 % 35), protein = 22.0 + (i * 7 % 10),
                    fat = 14.0 + (i * 11 % 8)) }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("Sample data", color = Palette.textSecondary)
                FoodTrends(history, today, zone, startEnergy = page != "trends") { close() }
            }
        }
        "cookies", "cookies-menu", "cookies-added" -> {
            val additions = page == "cookies-added"
            val item = remember(additions) {
                if (additions) FoodEntry(name = "Vanilla ice cream", portion = "1 scoop", kcal = 96.0, protein = 1.6, carbs = 11.2, fat = 5.0)
                else FoodEntry(name = "Linzer Cookies", portion = "6 cookies", kcal = 2820.0,
                    fat = 126.0, carbs = 384.0, protein = 48.0, iconKey = "cookie")
            }
            FoodItemEditor(Portion.of(item), listOf(ingredient, sauce, oats), source, close, close,
                initialMenu = page == "cookies-menu",
                initialExtras = if (additions) listOf(ingredient, sauce).map(::recipeIngredient) else emptyList()) { updated ->
                rows = listOf(ReviewRow(item.id, updated))
                page = "review"
            }
        }
        in scannerPages -> BarcodeBatchSheet(source, emptyList(), close, initialBatch = when (page) {
            "multi", "manual", "digits" -> emptyList()
            "batch" -> listOf(oats)
            "pair" -> listOf(oats, ingredient)
            else -> null
        }, initialManual = page == "manual" || page == "digits",
            initialDigits = if (page == "digits") "860004246480" else "") { selected ->
            rows = selected.map { ReviewRow(it.id, Portion.of(it)) }
            page = "review"
        }
        else -> OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            when (page) {
                "empty", "typed" -> DescribeInput(Capture.Words(text, submit = false, photos = photos), emptyList(), meal, {},
                    allowPicker = false) { descriptionText, _ ->
                    text = descriptionText
                    message = "No data sent"
                    page = "done"
                }
                "loading" -> LoadingBody(Capture.Words(text, photos = photos)) { page = "typed" }
                "missing" -> ProblemBody(AtomExpression.CONFUSED, "No food found", "Edit the meal and try again.",
                    null, Capture.Words(text, photos = photos), {}, {}, { page = "typed" }, dismiss = close)
                "ready" -> PhotoEstimateReady(rows, review = { page = "review" }, dismiss = close)
                else -> ReadyBody(Capture.Words(if (route in scannerPages || route.startsWith("cookies")) "" else text,
                    photos = photos),
                    Stage.Ready(null, null), rows, { rows = it }, meal, { meal = it }, null, "",
                    FoodTotals.of(emptyList()), onLog = { items ->
                        message = "${items.size} items · ${kcalText(items.sumOf { it.kcal })} kcal · Nothing saved"
                        page = "done"
                    }, onDelete = {}, barcodes = source, ingredientHistory = listOf(ingredient, sauce, oats))
            }
        }
    }
}
