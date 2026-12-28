package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.*

/** Optional structure changes never replace a movement or extend the requested session. */
internal data class TemplateStructure(
    val warm: Boolean = false,
    val failure: Boolean = false,
    val cool: Boolean = false,
    val drop: Boolean = false,
    val pairs: Boolean = false,
) {
    fun encode() = listOf(warm, failure, cool, drop, pairs).joinToString("") { if (it) "1" else "0" }

    fun apply(plan: Routine): Routine {
        val items = plan.exercises
        if (this == TemplateStructure() || items.isEmpty()) return plan
        // Keep a normal working set on every movement. Reserve the ends of the
        // session for warm-up and cool-down before assigning advanced set types.
        var usedFailure = false
        var usedDrop = false
        val updated = items.mapIndexed { i, item ->
            val rows = MutableList(item.sets) { item.target(it) }
            fun mark(index: Int, type: SetType): Boolean {
                if (rows.getOrNull(index)?.type != SetType.NORMAL || rows.count { it.type == SetType.NORMAL } < 2) return false
                rows[index] = rows[index].copy(type = type)
                return true
            }
            if (warm && i == 0) mark(0, SetType.WARM_UP)
            if (cool && i == items.lastIndex) mark(rows.lastIndex, SetType.COOL_DOWN)
            val exercise = ExerciseLibrary.findBuiltIn(item.exerciseId)
            if (exercise?.measure == Measure.WEIGHT_REPS && exercise.pattern == Pattern.ISOLATION) {
                if (drop && !usedDrop && mark(rows.lastIndex, SetType.DROP)) usedDrop = true
                else if (failure && !usedFailure && mark(rows.lastIndex, SetType.FAILURE)) usedFailure = true
            }
            val group = if (pairs && i < items.size / 2 * 2) 1 + i / 2 else null
            item.withTargets(rows).copy(supersetId = group)
        }
        return plan.copy(exercises = updated)
    }

    companion object {
        fun decode(value: String?): TemplateStructure {
            if (value == null || value.length != 5 || value.any { it != '0' && it != '1' }) return TemplateStructure()
            return TemplateStructure(value[0] == '1', value[1] == '1', value[2] == '1', value[3] == '1', value[4] == '1')
        }
    }
}
