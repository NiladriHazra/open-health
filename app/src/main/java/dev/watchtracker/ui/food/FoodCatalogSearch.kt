package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import java.text.Normalizer
import java.util.Locale

internal data class FoodSection(val letter: String, val start: Int, val foods: List<FoodEntry>)

private val separators = Regex("[^\\p{L}\\p{N}]+")
private val accents = Regex("\\p{M}+")
private fun searchable(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(accents, "").lowercase(Locale.ROOT).replace(separators, " ").trim()

/** Index only saved food records. Each section starts with one heading in the lazy list. */
internal fun foodSections(foods: List<FoodEntry>, query: String): List<FoodSection> {
    val words = searchable(query).split(' ').filter { it.isNotEmpty() }
    val indexed = foods.mapNotNull { food ->
        val name = searchable(food.name)
        if (words.isNotEmpty()) {
            val fields = "$name ${searchable(food.portion)} ${food.barcode.orEmpty()}"
            if (!words.all { it in fields }) return@mapNotNull null
        }
        name to food
    }
    val groups = indexed.sortedBy { it.first }.groupBy(
        keySelector = { it.first.firstOrNull()?.takeIf(Char::isLetter)?.uppercase() ?: "#" },
        valueTransform = { it.second },
    )
    var index = 0
    return groups.map { (letter, rows) ->
        FoodSection(letter, index, rows).also { index += rows.size + 1 }
    }
}

internal fun matchesRecipe(recipe: Recipe, query: String): Boolean {
    val words = searchable(query)
    if (words.isEmpty()) return true
    val fields = searchable(recipe.name + " " + recipe.ingredients.joinToString(" ") { it.name })
    return words.split(' ').all { it in fields }
}

/** Search results stay alphabetical. Browsing preserves recent-first groups in the phone’s local time. */
internal fun catalogGroups(
    foods: List<FoodEntry>, query: String, zone: java.time.ZoneId, today: java.time.LocalDate,
): List<Pair<String, List<FoodEntry>>> {
    if (foods.isEmpty()) return emptyList()
    if (query.isNotBlank()) return listOf("Matching foods" to foods)
    val formatter = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
    return foods.groupBy { it.time.atZone(zone).toLocalDate() }.toSortedMap(reverseOrder()).map { (day, items) ->
        val label = when (day) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> day.format(formatter)
        }
        label to items.sortedByDescending { it.time }
    }
}
