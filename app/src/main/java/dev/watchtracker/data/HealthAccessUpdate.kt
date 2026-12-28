package dev.watchtracker.data

import dev.watchtracker.domain.FocusArea

/** Remember capabilities, never a person's grants or readings. A provider downgrade must not
 * make a previously declined read look new when the provider catches up. */
internal data class HealthAccessUpdate(
    val known: Set<String>,
    val offered: Map<String, String>,
)

internal fun healthAccessUpdate(
    previous: Set<String>?,
    supported: Map<String, String>,
    granted: Set<String>,
    goals: Set<FocusArea>,
): HealthAccessUpdate {
    val known = previous.orEmpty() + supported.keys
    if (previous == null || granted.none { it in supported }) return HealthAccessUpdate(known, emptyMap())
    val offered = supported.filter { (permission, name) ->
        permission !in previous && permission !in granted && when (name) {
            "Skin temperature", "Sleep", "Blood oxygen", "Respiratory rate" -> FocusArea.SLEEP in goals
            "Workouts", "Steps", "VO2 max", "Power", "Speed", "Distance",
            "Cycling cadence", "Running cadence" -> FocusArea.FITNESS in goals
            "Heart rate", "Resting heart rate", "HRV" -> FocusArea.STRESS in goals || FocusArea.FITNESS in goals
            "Weight", "Body fat", "Lean body mass" -> FocusArea.WEIGHT in goals
            else -> false
        }
    }
    return HealthAccessUpdate(known, offered)
}
