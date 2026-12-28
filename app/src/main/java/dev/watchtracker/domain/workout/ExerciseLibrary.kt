package dev.watchtracker.domain.workout

import dev.watchtracker.domain.workout.Equipment.BAND
import dev.watchtracker.domain.workout.Equipment.BARBELL
import dev.watchtracker.domain.workout.Equipment.BODYWEIGHT
import dev.watchtracker.domain.workout.Equipment.CABLE
import dev.watchtracker.domain.workout.Equipment.DUMBBELL
import dev.watchtracker.domain.workout.Equipment.EZ_BAR
import dev.watchtracker.domain.workout.Equipment.KETTLEBELL
import dev.watchtracker.domain.workout.Equipment.MACHINE
import dev.watchtracker.domain.workout.Equipment.OTHER
import dev.watchtracker.domain.workout.Equipment.SMITH
import dev.watchtracker.domain.workout.Equipment.TRAP_BAR
import dev.watchtracker.domain.workout.Muscle.ABS
import dev.watchtracker.domain.workout.Muscle.ADDUCTORS
import dev.watchtracker.domain.workout.Muscle.BICEPS
import dev.watchtracker.domain.workout.Muscle.CALVES
import dev.watchtracker.domain.workout.Muscle.CARDIO
import dev.watchtracker.domain.workout.Muscle.CHEST
import dev.watchtracker.domain.workout.Muscle.FOREARMS
import dev.watchtracker.domain.workout.Muscle.FRONT_DELTS
import dev.watchtracker.domain.workout.Muscle.GLUTES
import dev.watchtracker.domain.workout.Muscle.HAMSTRINGS
import dev.watchtracker.domain.workout.Muscle.LATS
import dev.watchtracker.domain.workout.Muscle.LOWER_BACK
import dev.watchtracker.domain.workout.Muscle.OBLIQUES
import dev.watchtracker.domain.workout.Muscle.QUADS
import dev.watchtracker.domain.workout.Muscle.REAR_DELTS
import dev.watchtracker.domain.workout.Muscle.SIDE_DELTS
import dev.watchtracker.domain.workout.Muscle.TRAPS
import dev.watchtracker.domain.workout.Muscle.TRICEPS
import dev.watchtracker.domain.workout.Muscle.UPPER_BACK
import dev.watchtracker.domain.workout.Pattern.COMPOUND
import dev.watchtracker.domain.workout.Pattern.CONDITIONING
import dev.watchtracker.domain.workout.Pattern.ISOLATION

/** The built-in exercise catalogue. Ids are stable slugs, so logged history survives renames. */
object ExerciseLibrary {
    private fun slug(name: String) = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    private fun e(
        name: String,
        primary: Muscle,
        secondary: List<Muscle>,
        equipment: Equipment,
        pattern: Pattern,
        measure: Measure? = null,
    ) = Exercise(slug(name), name, primary, secondary, equipment, pattern).let { if (measure != null) it.copy(measure = measure) else it }

    internal val builtIns: List<Exercise> = listOf(
        // Chest
        e("Barbell Bench Press", CHEST, listOf(TRICEPS, FRONT_DELTS), BARBELL, COMPOUND),
        e("Incline Barbell Bench Press", CHEST, listOf(FRONT_DELTS, TRICEPS), BARBELL, COMPOUND),
        e("Decline Barbell Bench Press", CHEST, listOf(TRICEPS), BARBELL, COMPOUND),
        e("Close-Grip Bench Press", TRICEPS, listOf(CHEST, FRONT_DELTS), BARBELL, COMPOUND),
        e("Dumbbell Bench Press", CHEST, listOf(TRICEPS, FRONT_DELTS), DUMBBELL, COMPOUND),
        e("Incline Dumbbell Press", CHEST, listOf(FRONT_DELTS, TRICEPS), DUMBBELL, COMPOUND),
        e("Dumbbell Fly", CHEST, listOf(FRONT_DELTS), DUMBBELL, ISOLATION),
        e("Incline Dumbbell Fly", CHEST, listOf(FRONT_DELTS), DUMBBELL, ISOLATION),
        e("Cable Crossover", CHEST, listOf(FRONT_DELTS), CABLE, ISOLATION),
        e("Low-to-High Cable Fly", CHEST, listOf(FRONT_DELTS), CABLE, ISOLATION),
        e("Machine Chest Press", CHEST, listOf(TRICEPS), MACHINE, COMPOUND),
        e("Pec Deck", CHEST, emptyList(), MACHINE, ISOLATION),
        e("Smith Machine Incline Press", CHEST, listOf(FRONT_DELTS, TRICEPS), SMITH, COMPOUND),
        e("Push-Up", CHEST, listOf(TRICEPS, FRONT_DELTS, ABS), BODYWEIGHT, COMPOUND),
        e("Incline Push-Up", CHEST, listOf(TRICEPS), BODYWEIGHT, COMPOUND),
        e("Decline Push-Up", CHEST, listOf(FRONT_DELTS, TRICEPS), BODYWEIGHT, COMPOUND),
        e("Diamond Push-Up", TRICEPS, listOf(CHEST), BODYWEIGHT, COMPOUND),
        e("Chest Dip", CHEST, listOf(TRICEPS, FRONT_DELTS), BODYWEIGHT, COMPOUND),
        e("Weighted Dip", CHEST, listOf(TRICEPS, FRONT_DELTS), OTHER, COMPOUND),
        e("Dumbbell Pullover", CHEST, listOf(LATS), DUMBBELL, ISOLATION),

        // Back
        e("Deadlift", LOWER_BACK, listOf(GLUTES, HAMSTRINGS, TRAPS, FOREARMS), BARBELL, COMPOUND),
        e("Sumo Deadlift", GLUTES, listOf(QUADS, ADDUCTORS, LOWER_BACK), BARBELL, COMPOUND),
        e("Trap Bar Deadlift", QUADS, listOf(GLUTES, HAMSTRINGS, TRAPS), TRAP_BAR, COMPOUND),
        e("Rack Pull", LOWER_BACK, listOf(TRAPS, GLUTES), BARBELL, COMPOUND),
        e("Barbell Row", UPPER_BACK, listOf(LATS, BICEPS, REAR_DELTS), BARBELL, COMPOUND),
        e("Pendlay Row", UPPER_BACK, listOf(LATS, BICEPS), BARBELL, COMPOUND),
        e("T-Bar Row", UPPER_BACK, listOf(LATS, BICEPS), OTHER, COMPOUND),
        e("One-Arm Dumbbell Row", LATS, listOf(UPPER_BACK, BICEPS), DUMBBELL, COMPOUND),
        e("Chest-Supported Dumbbell Row", UPPER_BACK, listOf(REAR_DELTS, BICEPS), DUMBBELL, COMPOUND),
        e("Seated Cable Row", UPPER_BACK, listOf(LATS, BICEPS), CABLE, COMPOUND),
        e("Machine Row", UPPER_BACK, listOf(LATS, BICEPS), MACHINE, COMPOUND),
        e("Lat Pulldown", LATS, listOf(BICEPS, UPPER_BACK), CABLE, COMPOUND),
        e("Close-Grip Lat Pulldown", LATS, listOf(BICEPS), CABLE, COMPOUND),
        e("Straight-Arm Pulldown", LATS, emptyList(), CABLE, ISOLATION),
        e("Pull-Up", LATS, listOf(BICEPS, UPPER_BACK), BODYWEIGHT, COMPOUND),
        e("Chin-Up", LATS, listOf(BICEPS), BODYWEIGHT, COMPOUND),
        e("Weighted Pull-Up", LATS, listOf(BICEPS, UPPER_BACK), OTHER, COMPOUND),
        e("Assisted Pull-Up", LATS, listOf(BICEPS), MACHINE, COMPOUND),
        e("Inverted Row", UPPER_BACK, listOf(BICEPS, REAR_DELTS), BODYWEIGHT, COMPOUND),
        e("Barbell Shrug", TRAPS, listOf(FOREARMS), BARBELL, ISOLATION),
        e("Dumbbell Shrug", TRAPS, listOf(FOREARMS), DUMBBELL, ISOLATION),
        e("Back Extension", LOWER_BACK, listOf(GLUTES, HAMSTRINGS), BODYWEIGHT, ISOLATION),
        e("Good Morning", HAMSTRINGS, listOf(LOWER_BACK, GLUTES), BARBELL, COMPOUND),
        e("Superman Hold", LOWER_BACK, listOf(GLUTES), BODYWEIGHT, ISOLATION, Measure.SECONDS),

        // Shoulders
        e("Overhead Press", FRONT_DELTS, listOf(SIDE_DELTS, TRICEPS), BARBELL, COMPOUND),
        e("Push Press", FRONT_DELTS, listOf(TRICEPS, QUADS), BARBELL, COMPOUND),
        e("Seated Dumbbell Press", FRONT_DELTS, listOf(SIDE_DELTS, TRICEPS), DUMBBELL, COMPOUND),
        e("Arnold Press", FRONT_DELTS, listOf(SIDE_DELTS, TRICEPS), DUMBBELL, COMPOUND).copy(equipmentCount = 2),
        e("Machine Shoulder Press", FRONT_DELTS, listOf(TRICEPS), MACHINE, COMPOUND),
        e("Landmine Press", FRONT_DELTS, listOf(CHEST, TRICEPS), OTHER, COMPOUND),
        e("Dumbbell Lateral Raise", SIDE_DELTS, emptyList(), DUMBBELL, ISOLATION),
        e("Cable Lateral Raise", SIDE_DELTS, emptyList(), CABLE, ISOLATION),
        e("Machine Lateral Raise", SIDE_DELTS, emptyList(), MACHINE, ISOLATION),
        e("Dumbbell Front Raise", FRONT_DELTS, emptyList(), DUMBBELL, ISOLATION),
        e("Rear Delt Fly", REAR_DELTS, listOf(UPPER_BACK), DUMBBELL, ISOLATION),
        e("Reverse Pec Deck", REAR_DELTS, listOf(UPPER_BACK), MACHINE, ISOLATION),
        e("Face Pull", REAR_DELTS, listOf(UPPER_BACK, TRAPS), CABLE, ISOLATION),
        e("Upright Row", SIDE_DELTS, listOf(TRAPS), BARBELL, COMPOUND),
        e("Band Pull-Apart", REAR_DELTS, listOf(UPPER_BACK), BAND, ISOLATION),
        e("Arm Circles", SIDE_DELTS, listOf(FRONT_DELTS, REAR_DELTS), BODYWEIGHT, ISOLATION),
        e("Pike Push-Up", FRONT_DELTS, listOf(TRICEPS), BODYWEIGHT, COMPOUND),
        e("Handstand Push-Up", FRONT_DELTS, listOf(TRICEPS, TRAPS), BODYWEIGHT, COMPOUND),

        // Arms
        e("Barbell Curl", BICEPS, listOf(FOREARMS), BARBELL, ISOLATION),
        e("EZ Bar Curl", BICEPS, listOf(FOREARMS), EZ_BAR, ISOLATION),
        e("Dumbbell Curl", BICEPS, listOf(FOREARMS), DUMBBELL, ISOLATION),
        e("Hammer Curl", BICEPS, listOf(FOREARMS), DUMBBELL, ISOLATION),
        e("Incline Dumbbell Curl", BICEPS, emptyList(), DUMBBELL, ISOLATION),
        e("Preacher Curl", BICEPS, emptyList(), EZ_BAR, ISOLATION),
        e("Concentration Curl", BICEPS, emptyList(), DUMBBELL, ISOLATION),
        e("Cable Curl", BICEPS, listOf(FOREARMS), CABLE, ISOLATION),
        e("Spider Curl", BICEPS, emptyList(), DUMBBELL, ISOLATION),
        e("Tricep Pushdown", TRICEPS, emptyList(), CABLE, ISOLATION),
        e("Rope Pushdown", TRICEPS, emptyList(), CABLE, ISOLATION),
        e("Overhead Cable Extension", TRICEPS, emptyList(), CABLE, ISOLATION),
        e("Skull Crusher", TRICEPS, emptyList(), EZ_BAR, ISOLATION),
        e("Overhead Dumbbell Extension", TRICEPS, emptyList(), DUMBBELL, ISOLATION),
        e("Dumbbell Kickback", TRICEPS, emptyList(), DUMBBELL, ISOLATION),
        e("Bench Dip", TRICEPS, listOf(CHEST), BODYWEIGHT, COMPOUND),
        e("Wrist Curl", FOREARMS, emptyList(), DUMBBELL, ISOLATION),
        e("Reverse Wrist Curl", FOREARMS, emptyList(), DUMBBELL, ISOLATION),
        e("Reverse Curl", FOREARMS, listOf(BICEPS), EZ_BAR, ISOLATION),
        e("Farmer's Carry", FOREARMS, listOf(TRAPS, ABS), DUMBBELL, COMPOUND, Measure.SECONDS),
        e("Dead Hang", FOREARMS, listOf(LATS), BODYWEIGHT, ISOLATION, Measure.SECONDS),

        // Legs
        e("Back Squat", QUADS, listOf(GLUTES, ADDUCTORS, LOWER_BACK), BARBELL, COMPOUND),
        e("Front Squat", QUADS, listOf(GLUTES, ABS), BARBELL, COMPOUND),
        e("Pause Squat", QUADS, listOf(GLUTES), BARBELL, COMPOUND),
        e("Box Squat", QUADS, listOf(GLUTES, HAMSTRINGS), BARBELL, COMPOUND),
        e("Goblet Squat", QUADS, listOf(GLUTES, ABS), DUMBBELL, COMPOUND),
        e("Hack Squat", QUADS, listOf(GLUTES), MACHINE, COMPOUND),
        e("Smith Machine Squat", QUADS, listOf(GLUTES), SMITH, COMPOUND),
        e("Leg Press", QUADS, listOf(GLUTES, HAMSTRINGS), MACHINE, COMPOUND),
        e("Bulgarian Split Squat", QUADS, listOf(GLUTES, ADDUCTORS), DUMBBELL, COMPOUND),
        e("Lunge", QUADS, listOf(GLUTES, HAMSTRINGS), BODYWEIGHT, COMPOUND),
        e("Walking Lunge", QUADS, listOf(GLUTES, HAMSTRINGS), DUMBBELL, COMPOUND),
        e("Reverse Lunge", QUADS, listOf(GLUTES), DUMBBELL, COMPOUND),
        e("Step-Up", QUADS, listOf(GLUTES), DUMBBELL, COMPOUND),
        e("Leg Extension", QUADS, emptyList(), MACHINE, ISOLATION),
        e("Sissy Squat", QUADS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Bodyweight Squat", QUADS, listOf(GLUTES), BODYWEIGHT, COMPOUND),
        e("Jump Squat", QUADS, listOf(GLUTES, CALVES), BODYWEIGHT, CONDITIONING),
        e("Romanian Deadlift", HAMSTRINGS, listOf(GLUTES, LOWER_BACK), BARBELL, COMPOUND),
        e("Dumbbell Romanian Deadlift", HAMSTRINGS, listOf(GLUTES, LOWER_BACK), DUMBBELL, COMPOUND),
        e("Stiff-Leg Deadlift", HAMSTRINGS, listOf(LOWER_BACK, GLUTES), BARBELL, COMPOUND),
        e("Single-Leg Romanian Deadlift", HAMSTRINGS, listOf(GLUTES), DUMBBELL, COMPOUND),
        e("Lying Leg Curl", HAMSTRINGS, emptyList(), MACHINE, ISOLATION),
        e("Seated Leg Curl", HAMSTRINGS, emptyList(), MACHINE, ISOLATION),
        e("Nordic Curl", HAMSTRINGS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Hip Thrust", GLUTES, listOf(HAMSTRINGS), BARBELL, COMPOUND),
        e("Glute Bridge", GLUTES, listOf(HAMSTRINGS), BODYWEIGHT, ISOLATION),
        e("Cable Pull-Through", GLUTES, listOf(HAMSTRINGS), CABLE, COMPOUND),
        e("Cable Kickback", GLUTES, emptyList(), CABLE, ISOLATION),
        e("Hip Abduction Machine", GLUTES, emptyList(), MACHINE, ISOLATION),
        e("Hip Adduction Machine", ADDUCTORS, emptyList(), MACHINE, ISOLATION),
        e("Copenhagen Plank", ADDUCTORS, listOf(OBLIQUES), BODYWEIGHT, ISOLATION, Measure.SECONDS),
        e("Standing Calf Raise", CALVES, emptyList(), MACHINE, ISOLATION),
        e("Seated Calf Raise", CALVES, emptyList(), MACHINE, ISOLATION),
        e("Single-Leg Calf Raise", CALVES, emptyList(), BODYWEIGHT, ISOLATION),
        e("Kettlebell Swing", GLUTES, listOf(HAMSTRINGS, LOWER_BACK), KETTLEBELL, CONDITIONING),
        e("Kettlebell Goblet Squat", QUADS, listOf(GLUTES), KETTLEBELL, COMPOUND),
        e("Turkish Get-Up", FRONT_DELTS, listOf(ABS, GLUTES), KETTLEBELL, COMPOUND),
        e("Power Clean", GLUTES, listOf(HAMSTRINGS, TRAPS, QUADS), BARBELL, COMPOUND),
        e("Hang Clean", TRAPS, listOf(GLUTES, HAMSTRINGS), BARBELL, COMPOUND),
        e("Snatch", GLUTES, listOf(TRAPS, FRONT_DELTS, QUADS), BARBELL, COMPOUND),
        e("Thruster", QUADS, listOf(FRONT_DELTS, TRICEPS), BARBELL, CONDITIONING),

        // Core
        e("Plank", ABS, listOf(OBLIQUES), BODYWEIGHT, ISOLATION, Measure.SECONDS),
        e("Side Plank", OBLIQUES, listOf(ABS), BODYWEIGHT, ISOLATION, Measure.SECONDS),
        e("Hollow Hold", ABS, emptyList(), BODYWEIGHT, ISOLATION, Measure.SECONDS),
        e("Ab Crunch Machine", ABS, listOf(OBLIQUES), MACHINE, ISOLATION),
        e("Crunch", ABS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Cable Crunch", ABS, emptyList(), CABLE, ISOLATION),
        e("Hanging Leg Raise", ABS, listOf(OBLIQUES), BODYWEIGHT, ISOLATION),
        e("Hanging Knee Raise", ABS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Lying Leg Raise", ABS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Ab Wheel Rollout", ABS, listOf(LATS), OTHER, ISOLATION, Measure.REPS),
        e("Russian Twist", OBLIQUES, listOf(ABS), BODYWEIGHT, ISOLATION),
        e("Pallof Press", OBLIQUES, listOf(ABS), CABLE, ISOLATION),
        e("Cable Woodchop", OBLIQUES, listOf(ABS), CABLE, ISOLATION),
        e("Dead Bug", ABS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Bird Dog", LOWER_BACK, listOf(ABS, GLUTES), BODYWEIGHT, ISOLATION),
        e("Mountain Climber", ABS, listOf(CARDIO), BODYWEIGHT, CONDITIONING),
        e("V-Up", ABS, emptyList(), BODYWEIGHT, ISOLATION),
        e("Suitcase Carry", OBLIQUES, listOf(FOREARMS), DUMBBELL, COMPOUND, Measure.SECONDS),

        // Conditioning
        e("Burpee", CARDIO, listOf(CHEST, QUADS), BODYWEIGHT, CONDITIONING),
        e("Box Jump", QUADS, listOf(GLUTES, CALVES), BODYWEIGHT, CONDITIONING),
        e("Jumping Jack", CARDIO, listOf(CALVES), BODYWEIGHT, CONDITIONING),
        e("Jump Rope", CARDIO, listOf(CALVES), OTHER, CONDITIONING, Measure.SECONDS),
        e("Battle Rope Waves", CARDIO, listOf(FRONT_DELTS, FOREARMS), OTHER, CONDITIONING, Measure.SECONDS),
        e("Rowing Machine Interval", CARDIO, listOf(UPPER_BACK, QUADS), MACHINE, CONDITIONING, Measure.SECONDS),
        e("Assault Bike Sprint", CARDIO, listOf(QUADS), MACHINE, CONDITIONING, Measure.SECONDS),
        e("Sled Push", QUADS, listOf(GLUTES, CALVES), OTHER, CONDITIONING),
        e("Wall Ball", QUADS, listOf(FRONT_DELTS), OTHER, CONDITIONING),
        e("Bear Crawl", CARDIO, listOf(FRONT_DELTS, ABS), BODYWEIGHT, CONDITIONING, Measure.SECONDS),
        e("Treadmill Sprint", CARDIO, listOf(QUADS, HAMSTRINGS), MACHINE, CONDITIONING, Measure.SECONDS),
        e("Stair Climber", CARDIO, listOf(GLUTES, QUADS), MACHINE, CONDITIONING, Measure.SECONDS),
    )

    private val byId = builtIns.associateBy { it.id }
    private data class Personal(val indexed: Map<String, Exercise>, val visible: List<Exercise>)
    @Volatile private var personal = Personal(emptyMap(), emptyList())

    val all: List<Exercise> get() = builtIns + personal.visible
    internal fun findBuiltIn(id: String): Exercise? = byId[id]
    private fun base(id: String): Exercise? = byId[id] ?: personal.indexed[id]

    // A timed set and a repetition count must never share a PR or progression history.
    // Keep the base ID for its native measure and derive only the alternate ID.
    private const val ALTERNATE = ":alternate-measure"
    fun find(id: String): Exercise? {
        base(id)?.let { return it }
        if (!id.endsWith(ALTERNATE)) return null
        val original = base(id.removeSuffix(ALTERNATE)) ?: return null
        val measure = when {
            original.measure != Measure.SECONDS -> Measure.SECONDS
            original.equipment == Equipment.BODYWEIGHT || original.equipment == Equipment.BAND -> Measure.REPS
            else -> Measure.WEIGHT_REPS
        }
        return original.copy(id = id, measure = measure)
    }

    internal fun withDuration(id: String, timed: Boolean): String {
        val original = id.removeSuffix(ALTERNATE)
        val exercise = base(original) ?: return id
        return if ((exercise.measure == Measure.SECONDS) == timed) original else original + ALTERNATE
    }

    // Archived definitions still resolve by ID for saved routines, live sets and history.
    internal fun restoreCustom(entries: List<Exercise>, archived: Set<String> = emptySet()) {
        val indexed = entries.filter { it.id.startsWith("custom:") }.associateBy { it.id }
        personal = Personal(indexed, indexed.values.filterNot { it.id in archived })
    }

    /** Case-insensitive match on name, muscle or equipment, optionally limited to one group. */
    fun search(query: String, group: MuscleGroup? = null): List<Exercise> {
        val q = query.trim().lowercase()
        return all.filter { ex ->
            (group == null || ex.group == group || ex.secondary.any { it.group == group }) &&
                (q.isEmpty() || ex.name.lowercase().contains(q) || ex.primary.label.lowercase().contains(q) || ex.equipment.label.lowercase().contains(q))
        }.sortedWith(compareBy({ group != null && it.group != group }, { it.name }))
    }
}
