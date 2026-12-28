package dev.watchtracker.domain.workout

internal enum class TrainingLevel(val label: String) { EXPERT("Expert"), INTERMEDIATE("Intermediate"), BEGINNER("Beginner") }

internal enum class TemplateGoal(val label: String, val reps: Int, val rest: Int) {
    STRENGTH("Get stronger", 6, 120),
    MUSCLE("Build muscle", 10, 90),
    COMPOSITION("Improve body composition", 10, 75),
    WEIGHT("Lose weight", 12, 60),
    ENDURANCE("Improve endurance", 14, 60),
}

internal enum class TemplateEffort(val label: String, val sets: Int) {
    LIGHT("Light", 2), MODERATE("Moderate", 3), HIGH("High", 4), MAX("Max", 5),
}

internal enum class TrainingSpace(val label: String, val equipment: Set<Equipment>) {
    LARGE("Large gym", Equipment.entries.toSet() - Equipment.OTHER),
    SMALL("Small gym", setOf(Equipment.BODYWEIGHT, Equipment.BARBELL, Equipment.DUMBBELL, Equipment.CABLE, Equipment.MACHINE)),
    HOME("Home", setOf(Equipment.BODYWEIGHT)),
    CUSTOM("Custom", emptySet()),
}

/** Remember equipment and goals only after an explicit save. Ignore incomplete or outdated entries. */
internal data class TemplateSetup(
    val level: TrainingLevel, val space: TrainingSpace, val equipment: Set<Equipment>, val goal: TemplateGoal,
    val excluded: Set<String> = emptySet(),
) {
    fun encode() = listOf(level.name, space.name, goal.name, equipment.joinToString(",") { it.name },
        excluded.sorted().joinToString(",")).joinToString("|")

    companion object {
        fun decode(raw: String?): TemplateSetup? {
            val parts = raw?.split("|") ?: return null
            if (parts.size !in 4..5) return null
            val level = TrainingLevel.entries.find { it.name == parts[0] } ?: return null
            val space = TrainingSpace.entries.find { it.name == parts[1] } ?: return null
            val goal = TemplateGoal.entries.find { it.name == parts[2] } ?: return null
            val equipment = parts[3].split(",").map { name ->
                Equipment.entries.find { it.name == name && it != Equipment.OTHER } ?: return null
            }.toSet()
            val excluded = parts.getOrNull(4).orEmpty().split(",").filter { it.isNotEmpty() }.toSet()
            if (GuidedTemplate.choices(level, equipment, excluded).isEmpty()) return null
            return TemplateSetup(level, space, equipment, goal, excluded)
        }
    }
}

/** A draft is always local. Never fill a gap with equipment the user didn't select. */
internal object GuidedTemplate {
    private val floor = setOf("push_up", "diamond_push_up", "pike_push_up", "glute_bridge", "bodyweight_squat",
        "single_leg_calf_raise", "plank", "side_plank", "crunch", "lying_leg_raise", "dead_bug", "bird_dog", "superman_hold")
    private val advanced = setOf("diamond_push_up", "pike_push_up", "good_morning", "push_press", "pendlay_row",
        "pause_squat", "front_squat", "sumo_deadlift", "deadlift", "single_leg_romanian_deadlift", "bulgarian_split_squat")

    fun choices(level: TrainingLevel, equipment: Set<Equipment>, excluded: Set<String> = emptySet()): List<Exercise> = ExerciseLibrary.builtIns.filter {
        it.id !in excluded && it.equipment in equipment && it.pattern != Pattern.CONDITIONING &&
            (it.equipment != Equipment.BODYWEIGHT || it.id in floor) &&
            (level != TrainingLevel.BEGINNER || it.id !in advanced)
    }

    fun draft(level: TrainingLevel, equipment: Set<Equipment>, goal: TemplateGoal, minutes: Int,
              groups: Set<MuscleGroup>, effort: TemplateEffort, muscles: Set<Muscle> = emptySet(),
              excluded: Set<String> = emptySet()): Routine? {
        if (minutes !in 15..120 || minutes % 5 != 0) return null
        val pool = choices(level, equipment, excluded)
        if (muscles.isNotEmpty() && !pool.map { it.primary }.containsAll(muscles)) return null
        if (groups.isNotEmpty() && muscles.any { it.group !in groups }) return null
        val available = pool.map { it.group }.toSet()
        if (!available.containsAll(groups)) return null
        val focus = groups.ifEmpty {
            listOf(MuscleGroup.LEGS, MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.CORE,
                MuscleGroup.SHOULDERS, MuscleGroup.ARMS).intersect(available)
        }
        if (focus.isEmpty()) return null
        val targetSets = (effort.sets + when (level) {
            TrainingLevel.BEGINNER -> -1
            TrainingLevel.INTERMEDIATE -> 0
            TrainingLevel.EXPERT -> 1
        }).coerceIn(1, 5)
        // Keep a short full-body request balanced before adding extra sets.
        val count = if (groups.isNotEmpty() || muscles.isNotEmpty()) targetSets else (targetSets downTo 1).first { sets ->
            val sample = List(minOf(3, focus.size)) { RoutineExercise("", sets, goal.reps, goal.rest) }
            RoutineMath.estimateMinutes(sample) <= minutes || sets == 1
        }
        // Round-robin across regions before adding another exercise for a region.
        val byGroup = if (muscles.isNotEmpty()) {
            muscles.map { muscle -> pool.filter { it.primary == muscle }.sortedBy { it.pattern != Pattern.COMPOUND } }
        } else {
            focus.map { group -> pool.filter { it.group == group }.sortedBy { it.pattern != Pattern.COMPOUND } }
        }
        if (byGroup.size > 10) return null
        val exercises = mutableListOf<RoutineExercise>()
        for (round in 0..3) {
            for (options in byGroup) {
                val exercise = options.getOrNull(round) ?: continue
                val reps = if (exercise.measure == Measure.SECONDS) 30 else goal.reps
                val item = RoutineExercise(exercise.id, count, reps, goal.rest)
                if (RoutineMath.estimateMinutes(exercises + item) > minutes) {
                    if (round == 0 && (groups.isNotEmpty() || muscles.isNotEmpty())) return null
                    break
                }
                if (exercises.size >= 10) break
                exercises += item
            }
            if (exercises.size >= 10) break
        }
        if (exercises.isEmpty()) return null
        val selected = if (muscles.isEmpty()) groups else muscles.map { it.group }.toSet()
        val name = when {
            muscles.size == 1 -> muscles.first().label
            selected.isEmpty() -> "Full body"
            selected.size == 1 -> selected.first().label
            else -> "Mixed"
        }
        return Routine(0L, "$name · ${goal.label}", exercises)
    }
}
