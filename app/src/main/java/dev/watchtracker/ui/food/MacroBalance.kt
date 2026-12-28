package dev.watchtracker.ui.food

import kotlin.math.roundToInt

/** Preserve the user's proportions and locked values. Integer shares total exactly 100. */
internal fun balanceMacros(
    calories: Int, values: List<Int>, percent: Boolean, locked: Set<Int> = emptySet(),
): List<Int>? {
    if (values.size != 3 || values.any { it !in 0..999999 } || locked.any { it !in values.indices }) return null
    val energy = values.mapIndexed { i, amount -> amount * if (percent) 1 else Macro.entries[i].calories }
    val total = if (percent) 100 else calories.takeIf { it in 1..99999 } ?: return null
    val budget = total - locked.sumOf { energy[it] }
    val free = values.indices.filterNot { it in locked }
    if (free.isEmpty() || budget < 0) return null
    val sum = free.sumOf { energy[it] }
    if (sum == 0 && budget > 0) return null
    val exact = free.associateWith { i -> budget.toDouble() * energy[i] / sum.coerceAtLeast(1) }
    val result = values.toMutableList()
    free.forEach { i ->
        val quota = exact.getValue(i)
        result[i] = if (percent) quota.toInt() else (quota / Macro.entries[i].calories).roundToInt()
    }
    if (percent) {
        free.sortedByDescending { exact.getValue(it) - result[it] }
            .take(total - result.sum()).forEach { result[it]++ }
    }
    return result
}

internal fun macroPercentages(grams: List<Int>): List<Int>? {
    if (grams.size != 3 || grams.any { it !in 0..99999 }) return null
    val energy = grams.mapIndexed { i, g -> g * Macro.entries[i].calories }
    return balanceMacros(100, energy, percent = true)
}
