package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.LoggedIngredient
import dev.watchtracker.data.food.Portion
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.flow.first

/** Extras belong to the selected amount. Save the combination as one serving, not as a new label for the barcode. */
internal fun Portion.withIngredients(extras: List<Ingredient>): Portion {
    if (extras.isEmpty()) return this
    val current = entry(base.meal)
    val totals = FoodTotals.of(listOf(current) + extras.map { it.scaled() })
    val parts = current.ingredients.ifEmpty { listOf(LoggedIngredient(current.name, current.portion, 1.0)) }
    return Portion.of(current.copy(
        barcode = null, portion = "1 serving",
        kcal = totals.kcal, protein = totals.protein, carbs = totals.carbs, fat = totals.fat,
        fiber = totals.fiber, sugar = totals.sugar, sodiumMg = totals.sodiumMg,
        additionalNutrients = totals.additionalNutrients,
        ingredients = parts + extras.map { LoggedIngredient(it.name, it.portion, it.quarters / 4.0) },
    ))
}

/** All edits are local until Save, including products returned by the scanner. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodItemEditor(
    original: Portion,
    history: List<FoodEntry>,
    barcodes: IngredientBarcodes?,
    close: () -> Unit,
    remove: (() -> Unit)?,
    initialMenu: Boolean = false,
    initialExtras: List<Ingredient> = emptyList(),
    initialSearch: String? = null,
    initialSelection: List<FoodEntry> = emptyList(),
    save: (Portion) -> Unit,
) {
    var draft by remember { mutableStateOf(original) }
    var extras by remember { mutableStateOf(initialExtras) }
    var menu by remember { mutableStateOf(initialMenu) }
    var scan by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(initialSearch != null) }
    var seed by remember { mutableStateOf(initialSelection) }
    var keypad by remember { mutableStateOf(false) }
    var customize by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Int?>(null) }
    val result = remember(draft, extras) { draft.withIngredients(extras) }
    val base = remember(draft) { draft.entry(draft.base.meal) }
    val combined = remember(result) { result.entry(result.base.meal) }
    val scroll = rememberScrollState()
    LaunchedEffect(initialMenu) {
        if (initialMenu) snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }.let { scroll.scrollTo(it) }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 740.dp).navigationBarsPadding().padding(horizontal = 18.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Cancel edits", tint = Palette.textPrimary)
                }
                Text("Edit food details", Modifier.padding(horizontal = 48.dp), textAlign = TextAlign.Center,
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).fadingEdges(scroll).verticalScroll(scroll).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoodThumb(base, null)
                    Text(base.name, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
                }
                RecipeNutrition(FoodTotals.of(listOf(combined)), 1, null, "Nutrition facts", inline = true)
                Text("Portion size", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                PortionStepper(draft, { draft = it }, { keypad = true }, Modifier.fillMaxWidth())
                if (base.ingredients.isNotEmpty()) LoggedIngredients(base)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Additional ingredients", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    if (extras.isNotEmpty()) Text("Amounts for the selected portion", color = Palette.textSecondary,
                        style = MaterialTheme.typography.bodyMedium)
                    extras.forEachIndexed { index, part ->
                        Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp), 1.dp)
                            .clickable(role = Role.Button, onClickLabel = "Change amount") { edit = index }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FoodThumb(remember(part) { part.scaled() }, null, compact = true)
                            Column(Modifier.weight(1f)) {
                                Text(part.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                                val unit = part.portion.ifEmpty { "1 portion" }
                                Text(if (part.quarters == 4) unit else "${reviewAmount(part.quarters / 4.0)} × $unit",
                                    color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            }
                            Chevron()
                        }
                    }
                    Box {
                        Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp), 1.dp)
                            .clickable(role = Role.Button) { if (barcodes == null) search = true else menu = true }
                            .heightIn(min = 52.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Add ingredient", Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.Outlined.Add, null, tint = Palette.textPrimary)
                        }
                        GlassMenu(menu, { menu = false }) {
                            if (barcodes != null) GlassMenuItem("Scan barcode", { menu = false; scan = true }, icon = Icons.Outlined.QrCodeScanner)
                            GlassMenuItem("Search foods", { menu = false; search = true }, icon = Icons.Outlined.Search)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (remove != null) TextButton(remove, Modifier.weight(1f).heightIn(min = 48.dp), destructive = true) {
                        Text("Remove")
                    }
                    SecondaryButton("Customize", null, Modifier.weight(1f)) { customize = true }
                }
            }
            PrimaryButton("Save", Modifier.padding(vertical = 12.dp)) { save(result) }
        }
    }
    if (scan && barcodes != null) BarcodeBatchSheet(barcodes, listOfNotNull(base.barcode), close = { scan = false }) {
        extras = it.map(::recipeIngredient) + extras
        scan = false
    }
    fun cancelSearch() {
        seed = emptyList()
        search = false
    }
    if (search) OpenHealthBottomSheet(onDismissRequest = ::cancelSearch, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        var query by remember { mutableStateOf(if (seed.isNotEmpty()) initialSearch.orEmpty() else "") }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            IngredientPicker(history, query, { query = it }, barcodes, initialSelection = seed, cancel = ::cancelSearch) {
                extras = it + extras
                cancelSearch()
            }
        }
    }
    if (keypad) ServingKeypad(draft, { keypad = false }) { draft = it; keypad = false }
    if (customize) OpenHealthBottomSheet(onDismissRequest = { customize = false }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Customize food", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text(base.portion, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            EditFields(base) { name, kcal, protein, carbs, fat ->
                draft = draft.edited(name, kcal, protein, carbs, fat)
                customize = false
            }
            GlassTextButton({ customize = false }, Modifier.ownRow()) { Text("Cancel") }
        }
    }
    edit?.let { index ->
        IngredientAmountSheet(extras[index], dismiss = { edit = null }, remove = {
            extras = extras.toMutableList().also { it.removeAt(index) }
            edit = null
        }) { part ->
            extras = extras.toMutableList().also { it[index] = part }
            edit = null
        }
    }
}
