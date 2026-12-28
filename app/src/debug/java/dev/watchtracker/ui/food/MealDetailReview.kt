package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.TimedValue
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** Anonymous offline meal, including a synthetic cover. No camera, AI, preferences, or log writes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealDetailReview(section: String, close: () -> Unit) {
    key(section) {
        val zone = ZoneId.systemDefault()
        val today = remember { LocalDate.now(zone) }
        val sensor = section.startsWith("SENSOR")
        val initial = remember { today.atTime(14, if (sensor) 7 else 34).atZone(zone).toInstant() }
        val previous = remember { today.minusDays(3).atTime(12, 30).atZone(zone).toInstant() }
        val displayMg = remember { mutableStateOf(sensor) }
        val changed = remember { today.minusDays(1).atTime(13, 0).atZone(zone).toInstant() }
        val withLatte = section in setOf("NUTRITION", "DETAIL", "CONTRIBUTIONS", "FACTORS")
        var items by remember {
            mutableStateOf(if (sensor) listOf(
                FoodEntry(name = "Avocado with scrambled egg", portion = "1 serving", time = initial,
                    meal = Meal.LUNCH, kcal = 422.0, protein = 15.7, carbs = 11.2, fat = 36.4, sodiumMg = 324.0,
                    fiber = 7.0, additionalNutrients = mapOf(Nutrient.OMEGA3 to .35),
                    ingredients = listOf(LoggedIngredient("Scrambled egg", "1 egg", 2.0), LoggedIngredient("Butter", "7.39 ml", 1.0),
                        LoggedIngredient("Avocado", "1 avocado", .5), LoggedIngredient("Salt", "1 dash", 1.0))),
                FoodEntry(name = "Butter cookies", portion = "2 cookies", time = initial, meal = Meal.LUNCH,
                    kcal = 232.0, protein = 4.0, carbs = 28.0, fat = 12.0),
                FoodEntry(name = "Fried chicken with coconut", portion = "1 serving", time = initial.minusSeconds(5820), meal = Meal.LUNCH,
                    kcal = 312.0, protein = 24.0, carbs = 12.0, fat = 18.7),
            ) else listOf(
                FoodEntry(name = "Avocado toast with fried egg", portion = "1 serving", time = initial,
                    meal = Meal.LUNCH, kcal = 279.0, protein = 10.1, carbs = 20.4, fat = 17.8, sodiumMg = 317.0,
                    fiber = 5.1, photo = if (section.endsWith("PHOTO")) "sample" else null,
                    ingredients = listOf(LoggedIngredient("Avocado", "80 g", 1.0),
                        LoggedIngredient("Fried egg", "1 egg", 1.0), LoggedIngredient("Bread", "1 slice", 1.0))),
                if (withLatte) FoodEntry(name = "Coffee latte", portion = "1 cup", time = initial,
                    meal = Meal.LUNCH, kcal = 122.0, protein = 8.0, carbs = 15.0, fat = 3.3)
                else FoodEntry(name = "Candied almonds", portion = "30 g", time = initial, meal = Meal.LUNCH,
                    kcal = 160.0, protein = 4.2, carbs = 11.4, fat = 10.9),
                FoodEntry(name = "Linzer cookies", portion = "2 cookies", time = initial, meal = Meal.LUNCH,
                    kcal = 232.0, protein = 4.0, carbs = 28.0, fat = 12.0),
            ).take(if (withLatte) 2 else 3))
        }
        var id by remember { mutableStateOf(items.first().id) }
        val item = items.first { it.id == id }
        val new = section.startsWith("DATE") || section == "SUMMARY"
        val targets = remember {
            FoodTargets(mapOf(Macro.PROTEIN to 80, Macro.CARBS to 200, Macro.FAT to 65),
                listOf(NutrientGoal(Nutrient.SODIUM, GoalKind.LIMIT, 2300.0, 100.0)))
        }
        val history = remember(items) {
            if (section == "SENSOR_COMPARE") items + items.first().copy(id = "prior", time = previous) else items
        }
        val readings = remember {
            when {
                !sensor -> emptyList()
                section == "SENSOR_ONE" -> listOf(TimedValue(initial.plusSeconds(1080), 5.0))
                else -> {
                    val current = listOf(5.1, 5.3, 5.4, 5.8, 6.2, 6.8, 7.1, 7.0, 6.9, 6.4, 5.9, 5.7, 5.5)
                        .mapIndexed { i, value -> TimedValue(initial.plusSeconds(i * 600L), value) }
                    if (section == "SENSOR_COMPARE") current + listOf(5.4, 5.8, 6.5, 6.2, 5.8, 5.5, 5.3)
                        .mapIndexed { i, value -> TimedValue(previous.plusSeconds(i * 1200L), value) }
                    else current
                }
            }
        }
        var editing by remember { mutableStateOf(new || section == "FAVORITE" || section == "FAVORITED") }
        if (!editing && section in setOf("TIMELINE", "SENSOR_TIMELINE", "NUTRITION", "COVERAGE", "GOAL_HISTORY", "GOAL_TOTAL")) {
            val totals = remember(items) {
                (1L..89L).filter { it % 8 != 0L }.associate { offset ->
                    today.minusDays(offset) to FoodTotals.of(listOf(FoodEntry(name = "Sample day", kcal = 1720.0,
                        protein = 66.0 + offset % 6 * 7, carbs = 160.0 + offset % 7 * 16, fat = 56.0 + offset % 5 * 5)))
                } + (today to FoodTotals.of(items))
            }
            var balance by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (section == "NUTRITION") {
                    val total = FoodTotals.of(items)
                    var facts by remember { mutableStateOf(false) }
                    var selected by remember { mutableStateOf<Macro?>(null) }
                    Column(Modifier.fillMaxWidth().softCard().padding(16.dp)) {
                        MacroDetailGrid(total, onFacts = { facts = true }, onSource = { selected = it })
                    }
                    if (facts) NutritionLabel("Nutrition facts", items) { facts = false }
                    selected?.let { macro ->
                        OpenHealthBottomSheet(onDismissRequest = { selected = null }, containerColor = Palette.background,
                            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                            Sources(macro, items, macro.total(total), targets.macros.getValue(macro), today)
                        }
                    }
                    EnergyCard(total.kcal, dev.watchtracker.domain.EnergyBudget(216.0, 884.0))
                }
                if (readings.isNotEmpty()) GlucoseTimeline(today, zone, readings, items, true, false, false, null, null, displayMg)
                Text("Timeline", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                MealCard(Meal.LUNCH, items, null, zone, emptySet(), 0,
                    onOpen = { id = it.id; editing = true }, onRemove = null, onAdd = null, readings = readings, history = history, displayMg = displayMg)
                if (section == "NUTRITION") {
                    val sampleHistory = remember(totals, items) {
                        items + totals.filterKeys { it < today }.map { (day, total) ->
                            FoodEntry(name = "Sample day", time = day.atTime(12, 0).atZone(zone).toInstant(),
                                kcal = total.kcal, protein = total.protein, carbs = total.carbs, fat = total.fat)
                        }
                    }
                    FoodTrends(sampleHistory, today, zone, previewTargets = targets,
                        burn = { if (it == today) 884.0 else 1800.0 }) { close() }
                } else {
                    Text("Trends", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    MacroGoalCard(totals, today, targets.macros, expanded = section.startsWith("GOAL_"),
                        startWindow = if (section == "GOAL_TOTAL") 2 else 0)
                    MacroHistoryCard(totals, today) { balance = true }
                }
            }
            if (balance) MacroHistory(totals, today, { close() }, { balance = false })
        } else if (editing) {
            var meal by remember { mutableStateOf(item.meal) }
            var time by remember { mutableStateOf(if (section == "DATE_SAVED") changed else item.time) }
            var rows by remember { mutableStateOf((if (new) items else listOf(item)).map { ReviewRow(it.id, Portion.of(it)) }) }
            val source = remember { IngredientBarcodes(camera = { null }, searchProducts = { _, _ -> BrandResult.Unavailable },
                lookup = { BarcodeResult.Invalid }) }
            OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                ReadyBody(if (new) Capture.Words("") else Capture.Existing(item), Stage.Ready(null, null),
                    rows, { rows = it }, meal, { meal = it }, null, "", FoodTotals.of(emptyList()),
                    onLog = { list ->
                        if (new) {
                            items = mealEntries(list, meal, today, zone, selectedAt = time)
                            id = items.first().id
                        } else items = items.map { if (it.id == id) editedMeal(item, list.first(), time) else it }
                        editing = false
                    }, onDelete = { close() }, barcodes = source, selectedAt = time, chooseTime = { time = it },
                    initialFavorite = section == "FAVORITED",
                    startSummary = section == "SUMMARY", startPicker = when (section) {
                        "DATE" -> initial
                        "DATE_CHANGED" -> changed
                        else -> null
                    })
            }
        } else {
            val context = LocalContext.current
            // A local illustration exercises the same crop and full-screen controls as a picked photo.
            val cover = if (item.photo == null) null else remember(context) {
                val tile = Bitmap.createBitmap(840, 420, Bitmap.Config.ARGB_8888)
                Canvas(tile).apply canvas@ {
                    val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(0f, 0f, 840f, 420f, 0xFFF6DCA9.toInt(), 0xFFF7EEDD.toInt(), Shader.TileMode.CLAMP)
                    }
                    drawPaint(brush)
                    brush.shader = null
                    brush.color = 0x22000000
                    drawCircle(427f, 218f, 248f, brush)
                    brush.color = 0xFFFAFAF7.toInt()
                    drawCircle(420f, 210f, 248f, brush)
                    brush.color = 0xFFECEAE3.toInt()
                    drawCircle(420f, 210f, 203f, brush)
                    context.getDrawable(R.drawable.food_art_avocado_toast)?.apply {
                        setBounds(220, 10, 620, 410)
                        draw(this@canvas)
                    }
                    brush.textSize = 22f
                    brush.color = 0xFF6B4B29.toInt()
                    drawText("Sample", 32f, 80f, brush)
                }
                tile.asImageBitmap()
            }
            MealEntryDetail(item, items, null, zone, close, { id = it.id }, remove = {
                val others = items - item
                if (others.isEmpty()) close() else {
                    id = others.first().id
                    items = others
                }
            },
                initialMenu = section.endsWith("MENU"), sampleImage = cover, readings = readings, history = history,
                displayMg = displayMg, startComparison = section == "SENSOR_COMPARE",
                sampleTargets = targets, startHelp = section == "FACTORS",
                samplePhoto = { add -> items = items.withMealPhoto(id, item.photo, if (add) "sample" else null) ?: items }) {
                editing = true
            }
        }
    }
}
