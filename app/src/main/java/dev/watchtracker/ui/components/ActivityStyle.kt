package dev.watchtracker.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DownhillSkiing
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Kayaking
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.RollerSkating
import androidx.compose.material.icons.filled.Rowing
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Snowboarding
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsCricket
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsGolf
import androidx.compose.material.icons.filled.SportsGymnastics
import androidx.compose.material.icons.filled.SportsHandball
import androidx.compose.material.icons.filled.SportsHockey
import androidx.compose.material.icons.filled.SportsKabaddi
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.SportsMma
import androidx.compose.material.icons.filled.SportsRugby
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.SportsVolleyball
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.Surfing
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** How an activity type looks everywhere: a one-word label, a colour and an icon. */
data class ActivityStyle(val label: String, val color: Color, val icon: ImageVector)

fun activityStyle(type: String): ActivityStyle = when {
    type.contains("Walk", ignoreCase = true) -> ActivityStyle("Walk", CardThemes.recovery.deep, Icons.AutoMirrored.Filled.DirectionsWalk)
    type.contains("Run", ignoreCase = true) -> ActivityStyle("Run", CardThemes.stress.deep, Icons.AutoMirrored.Filled.DirectionsRun)
    type.contains("Hik", ignoreCase = true) -> ActivityStyle("Hike", CardThemes.goals.deep, Icons.Filled.Hiking)
    type.contains("Cycl", ignoreCase = true) || type.contains("Bik", ignoreCase = true) ->
        ActivityStyle("Ride", CardThemes.atom.deep, Icons.AutoMirrored.Filled.DirectionsBike)
    type.contains("Swim", ignoreCase = true) -> ActivityStyle("Swim", CardThemes.atom.deep, Icons.Filled.Pool)
    type.contains("Yoga", ignoreCase = true) || type.contains("Pilates", ignoreCase = true) || type.contains("Stretch", ignoreCase = true) ->
        ActivityStyle("Yoga", CardThemes.sleep.deep, Icons.Filled.SelfImprovement)
    type.contains("Strength", ignoreCase = true) || type.contains("Weight", ignoreCase = true) ->
        ActivityStyle("Lift", CardThemes.strain.deep, Icons.Filled.FitnessCenter)
    else -> ActivityStyle("Workout", CardThemes.strain.deep, sportIcon(type))
}

private val sportIcons = listOf(
    "American Football" to Icons.Filled.SportsFootball, "Football" to Icons.Filled.SportsSoccer, "Soccer" to Icons.Filled.SportsSoccer,
    "Tennis" to Icons.Filled.SportsTennis, "Badminton" to Icons.Filled.SportsTennis, "Squash" to Icons.Filled.SportsTennis,
    "Pickleball" to Icons.Filled.SportsTennis, "Racquet" to Icons.Filled.SportsTennis, "Baseball" to Icons.Filled.SportsBaseball,
    "Softball" to Icons.Filled.SportsBaseball, "Basketball" to Icons.Filled.SportsBasketball, "Volleyball" to Icons.Filled.SportsVolleyball,
    "Handball" to Icons.Filled.SportsHandball, "Cricket" to Icons.Filled.SportsCricket, "Golf" to Icons.Filled.SportsGolf,
    "Hockey" to Icons.Filled.SportsHockey, "Rugby" to Icons.Filled.SportsRugby, "Boxing" to Icons.Filled.SportsMma,
    "Martial" to Icons.Filled.SportsMartialArts, "Wrestling" to Icons.Filled.SportsKabaddi, "Tai Chi" to Icons.Filled.SelfImprovement,
    "Cooldown" to Icons.Filled.SelfImprovement, "Barre" to Icons.Filled.SportsGymnastics, "Gymnastics" to Icons.Filled.SportsGymnastics,
    "Calisthenics" to Icons.Filled.SportsGymnastics, "Dance" to Icons.Filled.MusicNote, "Rowing" to Icons.Filled.Rowing,
    "Kayak" to Icons.Filled.Kayaking, "Surf" to Icons.Filled.Surfing, "Skating" to Icons.Filled.RollerSkating,
    "Skiing" to Icons.Filled.DownhillSkiing, "Snowboard" to Icons.Filled.Snowboarding, "Climbing" to Icons.Filled.Terrain,
    "Training" to Icons.Filled.FitnessCenter,
)

/** Stairs come first: "Stair Climbing" is not a mountain. Unknown sports keep the plain bolt. */
private fun sportIcon(type: String): ImageVector =
    if (type.contains("Stair", ignoreCase = true)) Icons.Filled.Stairs
    else sportIcons.firstOrNull { type.contains(it.first, ignoreCase = true) }?.second ?: Icons.Outlined.Bolt

/** One chip in a chart's activity lane: the first activity it stands for and how many it covers. */
internal data class LaneChip(val first: Int, val count: Int, val x: Float, val width: Float)

/**
 * Places activity chips in a lane above a chart so they never overlap. Each chip starts at its
 * span; if the previous chip is in the way it slides right, and if that would push it past its
 * span (by more than [slack]) or off the end, it folds into the previous chip as "Walk +1".
 * [spans] are (start, end) x positions sorted by start; [measure] gives a chip's width for a label.
 */
internal fun layoutLaneChips(
    spans: List<Pair<Float, Float>>,
    labels: List<String>,
    measure: (String) -> Float,
    gap: Float,
    maxX: Float,
    slack: Float,
): List<LaneChip> {
    val chips = ArrayList<LaneChip>()
    for (i in spans.indices) {
        val w = measure(labels[i])
        val last = chips.lastOrNull()
        var x = spans[i].first
        if (last != null) x = maxOf(x, last.x + last.width + gap)
        x = minOf(x, maxX - w).coerceAtLeast(0f)
        val blocked = last != null && x < last.x + last.width + gap
        if (last != null && (blocked || x > spans[i].second + slack)) {
            val count = last.count + 1
            val mw = measure(chipLabel(labels[last.first], count))
            chips[chips.lastIndex] = LaneChip(last.first, count, minOf(last.x, maxX - mw).coerceAtLeast(0f), mw)
            continue
        }
        chips += LaneChip(i, 1, x, w)
    }
    return chips
}

/** "Walk", or "Walk +2" when a chip stands for three activities. */
internal fun chipLabel(label: String, count: Int): String = if (count <= 1) label else "$label +${count - 1}"
