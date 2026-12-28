package dev.watchtracker.domain.workout

import java.time.Duration
import java.time.Instant
import kotlin.math.exp
import kotlin.math.ln

/**
 * The muscles the body map can show, each a region of the map artwork ([id] is its value in the
 * label image). Some take in more than one [Muscle]: Shoulders is the front and side delts.
 * [back] marks regions seen only from behind.
 */
enum class MapRegion(val id: Int, val label: String, val muscles: Set<Muscle>, val back: Boolean, val large: Boolean) {
    CHEST(1, "Chest", setOf(Muscle.CHEST), false, true),
    SHOULDERS(2, "Shoulders", setOf(Muscle.FRONT_DELTS, Muscle.SIDE_DELTS), false, false),
    BICEPS(3, "Biceps", setOf(Muscle.BICEPS), false, false),
    FOREARMS(4, "Forearms", setOf(Muscle.FOREARMS), false, false),
    ABS(5, "Abs", setOf(Muscle.ABS), false, false),
    OBLIQUES(6, "Obliques", setOf(Muscle.OBLIQUES), false, false),
    QUADS(7, "Quads", setOf(Muscle.QUADS), false, true),
    ADDUCTORS(8, "Adductors", setOf(Muscle.ADDUCTORS), false, false),
    CALVES(9, "Calves", setOf(Muscle.CALVES), false, false),
    TRAPS(10, "Traps", setOf(Muscle.TRAPS), true, false),
    UPPER_BACK(11, "Upper back", setOf(Muscle.UPPER_BACK), true, true),
    LATS(12, "Lats", setOf(Muscle.LATS), true, true),
    REAR_DELTS(13, "Rear delts", setOf(Muscle.REAR_DELTS), true, false),
    TRICEPS(14, "Triceps", setOf(Muscle.TRICEPS), true, false),
    LOWER_BACK(15, "Lower back", setOf(Muscle.LOWER_BACK), true, true),
    GLUTES(16, "Glutes", setOf(Muscle.GLUTES), true, true),
    HAMSTRINGS(17, "Hamstrings", setOf(Muscle.HAMSTRINGS), true, true),
    ;

    /** Hours for this region's fatigue to fall to about a third; big muscles take longer. */
    val recoveryHours: Double get() = if (large) 30.0 else 22.0

    companion object {
        fun of(id: Int): MapRegion? = entries.firstOrNull { it.id == id }
        fun of(muscle: Muscle): MapRegion? = entries.firstOrNull { muscle in it.muscles }
    }
}

/** How rested a muscle is now. */
enum class Freshness(val label: String) {
    RECOVERED("Recovered"),
    FATIGUED("Fatigued"),
    DEPLETED("Depleted"),
}

/** How this week's work on a muscle compares with its last four weeks. */
enum class MuscleLoad(val label: String) {
    DETRAINING("Detraining"),
    MAINTAINING("Maintaining"),
    BUILDING("Building"),
    PEAKING("Peaking"),
}

/** Where one region stands. [fatigue] is in hard-set equivalents still in the muscle. */
data class RegionState(
    val region: MapRegion,
    val fatigue: Double,
    val freshness: Freshness,
    /** Hours until it reads as recovered again, 0 when it already does. */
    val readyInHours: Int,
    /** Hard sets in the last 7 days. */
    val weekSets: Double,
    /** Average hard sets a week over the 28 days before now. */
    val usualWeekSets: Double,
    /** Null until there are at least two weeks of training to compare with. */
    val load: MuscleLoad?,
    /** When this region was last worked, or null if never in the window. */
    val lastWorked: Instant?,
    /** What worked it most in the last 7 days, biggest first: exercise or activity name and its sets. */
    val sources: List<Pair<String, Double>>,
)

/**
 * Muscle freshness and load from logged sets and cardio. Each working set counts as one hard set
 * for its primary muscle and a half for each secondary. Runs, rides, rows, swims and hikes add a
 * set's worth to the muscles they work for every 20 minutes, and walks for every 40. Fatigue fades exponentially with
 * each muscle's recovery time; load compares the last 7 days with the weekly average of the 28.
 */
object MuscleStates {
    /** Fatigue at or above this reads as fatigued; at or above [DEPLETED_AT], depleted. */
    const val FATIGUED_AT = 3.0
    const val DEPLETED_AT = 8.0

    private val cardioMuscles: Map<CardioType, List<Muscle>> = mapOf(
        CardioType.RUN to listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.CALVES, Muscle.GLUTES),
        CardioType.WALK to listOf(Muscle.CALVES, Muscle.GLUTES, Muscle.QUADS, Muscle.HAMSTRINGS),
        CardioType.HIKE to listOf(Muscle.QUADS, Muscle.GLUTES, Muscle.CALVES),
        CardioType.RIDE to listOf(Muscle.QUADS, Muscle.GLUTES, Muscle.CALVES),
        CardioType.ROW to listOf(Muscle.LATS, Muscle.UPPER_BACK, Muscle.QUADS, Muscle.BICEPS),
        CardioType.SWIM to listOf(Muscle.LATS, Muscle.FRONT_DELTS, Muscle.TRICEPS),
    )

    /** Workouts in the window that say nothing about which muscles they used. */
    fun unmatched(strength: List<StrengthSession>, cardio: List<CardioSession>, now: Instant = Instant.now()): Int {
        val from = now.minus(Duration.ofDays(35))
        return strength.count { it.start in from..now && it.workSets.isEmpty() } +
            cardio.count { it.start in from..now && it.type !in cardioMuscles && Duration.between(it.start, it.end).toMinutes() >= 10 }
    }

    /** One contribution: when, which region, how many hard sets, and what it was. */
    private data class Hit(val at: Instant, val region: MapRegion, val sets: Double, val what: String)

    fun compute(strength: List<StrengthSession>, cardio: List<CardioSession>, now: Instant = Instant.now()): List<RegionState> {
        val from = now.minus(Duration.ofDays(35))
        val hits = buildList {
            strength.filter { it.start in from..now }.forEach { s ->
                s.workSets.forEach { set ->
                    val ex = ExerciseLibrary.find(set.exerciseId) ?: return@forEach
                    MapRegion.of(ex.primary)?.let { add(Hit(s.start, it, 1.0, ex.name)) }
                    ex.secondary.mapNotNull { MapRegion.of(it) }.distinct().filter { it != MapRegion.of(ex.primary) }
                        .forEach { add(Hit(s.start, it, 0.5, ex.name)) }
                }
            }
            cardio.filter { it.start in from..now }.forEach { c ->
                val minutes = Duration.between(c.start, c.end).toMinutes().coerceAtLeast(0)
                if (minutes < 10) return@forEach
                val sets = minutes / if (c.type == CardioType.WALK) 40.0 else 20.0
                cardioMuscles[c.type].orEmpty().mapNotNull { MapRegion.of(it) }.distinct()
                    .forEach { add(Hit(c.start, it, sets, c.type.label)) }
            }
        }
        val weekAgo = now.minus(Duration.ofDays(7))
        val monthAgo = now.minus(Duration.ofDays(28))
        val oldest = hits.minOfOrNull { it.at }
        // Load needs a couple of weeks of history before "usual" means anything.
        val enoughHistory = oldest != null && Duration.between(oldest, now).toDays() >= 14
        return MapRegion.entries.map { region ->
            val mine = hits.filter { it.region == region }
            val fatigue = mine.sumOf { h ->
                val hours = Duration.between(h.at, now).toMinutes() / 60.0
                h.sets * exp(-hours / region.recoveryHours)
            }
            val freshness = when {
                fatigue >= DEPLETED_AT -> Freshness.DEPLETED
                fatigue >= FATIGUED_AT -> Freshness.FATIGUED
                else -> Freshness.RECOVERED
            }
            val ready = if (fatigue < FATIGUED_AT) 0 else (region.recoveryHours * ln(fatigue / FATIGUED_AT)).toInt() + 1
            val week = mine.filter { it.at >= weekAgo }.sumOf { it.sets }
            val usual = mine.filter { it.at >= monthAgo }.sumOf { it.sets } / 4.0
            val load = when {
                !enoughHistory -> null
                usual < 0.5 && week < 0.5 -> MuscleLoad.DETRAINING
                usual < 0.5 -> MuscleLoad.BUILDING
                else -> loadOf(week / usual)
            }
            RegionState(
                region = region,
                fatigue = fatigue,
                freshness = freshness,
                readyInHours = ready,
                weekSets = week,
                usualWeekSets = usual,
                load = load,
                lastWorked = mine.maxOfOrNull { it.at },
                sources = mine.filter { it.at >= weekAgo }.groupBy { it.what }.map { (k, v) -> k to v.sumOf { it.sets } }.sortedByDescending { it.second },
            )
        }
    }

    /** This week against usual: under 0.6 detraining, to 1.1 maintaining, to 1.5 building, above peaking. */
    fun loadOf(ratio: Double): MuscleLoad = when {
        ratio < 0.6 -> MuscleLoad.DETRAINING
        ratio <= 1.1 -> MuscleLoad.MAINTAINING
        ratio <= 1.5 -> MuscleLoad.BUILDING
        else -> MuscleLoad.PEAKING
    }
}
