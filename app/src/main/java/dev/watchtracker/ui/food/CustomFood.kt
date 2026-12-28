package dev.watchtracker.ui.food

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import org.json.JSONObject

/** Keep the editable label separate from the display name and serving logged in a meal. */
internal data class CustomFoodRecord(
    val food: FoodEntry,
    val label: String = food.name,
    val brand: String = "",
    val serving: String = food.portion,
    val weight: String = "",
) {
    fun encode(): String = FoodStore.encode(food).put("customLabel", label).put("customBrand", brand)
        .put("customServing", serving).put("customWeight", weight).toString()
}

internal fun customFoodRecord(raw: String): CustomFoodRecord? = runCatching {
    val obj = JSONObject(raw)
    val item = FoodStore.decode(obj)
    require(item.id.isNotBlank() && item.name.isNotBlank() &&
        listOf(item.kcal, item.protein, item.carbs, item.fat).all { it in 0.0..1_000_000.0 })
    CustomFoodRecord(item, obj.optString("customLabel", item.name), obj.optString("customBrand"),
        obj.optString("customServing", item.portion), obj.optString("customWeight"))
}.getOrNull()

internal fun customFood(raw: String): FoodEntry? = customFoodRecord(raw)?.food

internal fun customLabel(
    base: FoodEntry, name: String, brand: String, serving: String, weight: String, barcode: String,
): CustomFoodRecord? {
    val label = name.trim()
    val maker = brand.trim()
    val unit = serving.trim()
    val code = ProductBarcode.digits(barcode).takeIf { barcode.isNotBlank() }
    if (label.isBlank() || unit.isBlank() || code != null && !ProductBarcode.valid(code)) return null
    val grams = if (weight.isBlank()) null else (customAmount(weight)?.takeIf { it > 0 } ?: return null)
    val display = if (maker.isBlank() || label.startsWith(maker, ignoreCase = true)) label else "$maker $label"
    val portion = if (grams == null) unit else "$unit (${amountText(grams)} g)"
    return CustomFoodRecord(base.copy(name = display, portion = portion, barcode = code),
        label, maker, unit, grams?.let(::amountText).orEmpty())
}

internal fun customAmount(raw: String): Double? =
    raw.trim().replace(',', '.').takeIf { it.matches(Regex("[0-9]{1,7}([.][0-9]{1,3})?")) }
        ?.toDoubleOrNull()?.takeIf { it in 0.0..1_000_000.0 }

@Composable
internal fun CustomFoodEditor(
    existing: CustomFoodRecord?, close: () -> Unit, remove: () -> Unit,
    allowCamera: Boolean = true, prefill: CustomFoodRecord? = null, save: (CustomFoodRecord) -> Unit,
) {
    val record = existing ?: prefill
    val original = record?.food
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(16.dp)
    var snapshot by rememberSaveable(original?.id) {
        mutableStateOf(FoodStore.encode(original ?: FoodEntry(name = "Food", kcal = 0.0)).toString())
    }
    val base = remember(snapshot) { FoodStore.decode(JSONObject(snapshot)) }
    var name by rememberSaveable { mutableStateOf(record?.label.orEmpty()) }
    var brand by rememberSaveable { mutableStateOf(record?.brand.orEmpty()) }
    var serving by rememberSaveable { mutableStateOf(record?.serving ?: "1 serving") }
    var weight by rememberSaveable { mutableStateOf(record?.weight.orEmpty()) }
    var barcode by rememberSaveable { mutableStateOf(original?.barcode.orEmpty()) }
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf(false) }
    val badWeight = weight.isNotBlank() && (customAmount(weight) ?: 0.0) <= 0
    val badCode = barcode.isNotBlank() && !ProductBarcode.valid(barcode)
    var fields by rememberSaveable { mutableStateOf(ArrayList(if (original == null) listOf("", "", "", "")
        else listOf(base.kcal, base.protein, base.carbs, base.fat).map(::amountText))) }
    var nutrients by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var icon by rememberSaveable { mutableStateOf(false) }
    val values = fields.map { customAmount(it) }
    val food = base.copy(name = name.trim().ifBlank { "Food" }, portion = serving.trim(),
        kcal = values[0] ?: 0.0, protein = values[1] ?: 0.0, carbs = values[2] ?: 0.0, fat = values[3] ?: 0.0)
    val result = customLabel(food, name, brand, serving, weight, barcode)
    val ready = !scanning && result != null && values[0] != null &&
        fields.indices.all { fields[it].isBlank() || values[it] != null }
    BackHandler { close() }
    if (nutrients) NutritionLabel(food.name, listOf(food), onChange = { n, amount ->
        snapshot = FoodStore.encode(Portion(food).withNutrient(n, amount).base).toString()
    }) { nutrients = false }
    if (icon) FoodIconPicker(food, dismiss = { icon = false }) { key ->
        snapshot = FoodStore.encode(food.copy(iconKey = key)).toString()
        true
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete ${food.name}?") },
        text = { Text("Logged meals and saved recipes won’t change.") },
        confirmButton = { TextButton(remove, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
    Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().imePadding().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (existing == null) "Add custom food" else "Edit food", Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            GlassTextButton(close) { Text("Cancel") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FoodIconButton(food) { icon = true }
                TextField(name, { name = it.take(100) }, Modifier.weight(1f), singleLine = true, label = { Text("Food name") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(serving, { serving = it.take(64) }, Modifier.weight(1f), singleLine = true, label = { Text("Serving size") }, placeholder = { Text("1 slice") })
                TextField(weight, { weight = it }, Modifier.weight(1f), singleLine = true, label = { Text("Weight (g)") }, placeholder = { Text("Optional") },
                    isError = badWeight, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            TextField(brand, { brand = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Brand (optional)") })
            TextField(barcode, { barcode = it; scanError = false }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Barcode (optional)") }, isError = badCode || scanError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                trailingIcon = {
                    IconButton(enabled = !scanning, onClick = {
                        focus.clearFocus()
                        scanError = false
                        scanning = true
                        scope.launch {
                            try {
                                val raw = if (allowCamera) readProductBarcode(context) else null
                                if (raw != null && ProductBarcode.valid(raw)) barcode = ProductBarcode.digits(raw)
                                else scanError = true
                            } catch (cancelled: CancellationException) {
                                currentCoroutineContext().ensureActive()
                            } catch (_: Exception) {
                                scanError = true
                            } finally { scanning = false }
                        }
                    }) { Icon(Icons.Outlined.QrCodeScanner, "Scan barcode", tint = Palette.textPrimary) }
                })
            if (badCode || scanError || badWeight) Text(when {
                badCode -> "Check the barcode on the package."
                scanError -> "Couldn’t scan. Enter the number or try again."
                else -> "Enter a weight greater than zero."
            }, color = Palette.critical, style = MaterialTheme.typography.bodySmall)
            Text("Nutrition per serving", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            MacroSplit(food.protein, food.carbs, food.fat, legend = false)
            val labels = listOf("Energy (kcal)", "Protein (g)", "Carbs (g)", "Fat (g)")
            repeat(2) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(2) { column ->
                        val i = 2 * row + column
                        TextField(fields[i], { text -> fields = ArrayList(fields).apply { set(i, text) } },
                            Modifier.weight(1f), singleLine = true, label = { Text(labels[i]) },
                            isError = fields[i].isNotBlank() && values[i] == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                }
            }
            GlassTextButton({ nutrients = true }) { Text("Edit additional nutrients") }
            if (existing != null) TextButton({ deleting = true }, destructive = true) { Text("Delete food") }
        }
        PrimaryButton("Save food", enabled = ready) { if (result != null) save(result) }
    }
}
