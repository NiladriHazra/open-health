package dev.watchtracker.ui.food

import android.content.Context
import dev.watchtracker.data.food.BarcodeResult
import dev.watchtracker.data.food.BrandResult
import dev.watchtracker.data.food.BrandSearch
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.OpenFoodFacts
import dev.watchtracker.data.food.Product
import dev.watchtracker.data.food.ProductBarcode
import dev.watchtracker.data.food.hasUsableNutrition

internal class IngredientBarcodes(
    val camera: suspend (Context) -> String? = ::readProductBarcode,
    val searchProducts: suspend (String, Int) -> BrandResult = BrandSearch::search,
    val lookup: suspend (String) -> BarcodeResult = OpenFoodFacts::find,
)

/** The recipe stores a snapshot, never a new meal. Repeat scans select the same row. */
internal fun Product.ingredientEntry(): FoodEntry? {
    if (name.isBlank() || !ProductBarcode.valid(barcode) || !hasUsableNutrition()) return null
    val grams = if (servingKnown) servingGrams else 100.0
    return entry(grams, Meal.SNACK).copy(
        id = "ingredient-${ProductBarcode.digits(barcode)}",
        // Product.entry rounds the display weight. Keep the exact grams for recipe scaling.
        portion = "${grams.toString().removeSuffix(".0")} g",
    )
}

/** Match UPC-A and its zero-padded EAN equivalent without rewriting the logged code. */
internal fun barcodeKey(code: String): String = ProductBarcode.digits(code).padStart(14, '0')

internal fun BarcodeResult.problem(): String = when (this) {
    BarcodeResult.Invalid -> "Check the number on the package."
    is BarcodeResult.Offline -> "Couldn’t reach the food database. Try again."
    is BarcodeResult.NotFound -> "Product not found. Try another barcode."
    is BarcodeResult.NoNutrition, is BarcodeResult.Found -> "No usable nutrition label for this product."
}
