package dev.watchtracker.domain.workout

/** Body region an exercise trains. Grouped into [MuscleGroup] for filters and volume charts. */
enum class Muscle(val label: String, val group: MuscleGroup) {
    CHEST("Chest", MuscleGroup.CHEST),
    UPPER_BACK("Upper back", MuscleGroup.BACK),
    LATS("Lats", MuscleGroup.BACK),
    TRAPS("Traps", MuscleGroup.BACK),
    LOWER_BACK("Lower back", MuscleGroup.BACK),
    FRONT_DELTS("Front delts", MuscleGroup.SHOULDERS),
    SIDE_DELTS("Side delts", MuscleGroup.SHOULDERS),
    REAR_DELTS("Rear delts", MuscleGroup.SHOULDERS),
    BICEPS("Biceps", MuscleGroup.ARMS),
    TRICEPS("Triceps", MuscleGroup.ARMS),
    FOREARMS("Forearms", MuscleGroup.ARMS),
    ABS("Abs", MuscleGroup.CORE),
    OBLIQUES("Obliques", MuscleGroup.CORE),
    GLUTES("Glutes", MuscleGroup.LEGS),
    QUADS("Quads", MuscleGroup.LEGS),
    HAMSTRINGS("Hamstrings", MuscleGroup.LEGS),
    CALVES("Calves", MuscleGroup.LEGS),
    ADDUCTORS("Adductors", MuscleGroup.LEGS),
    CARDIO("Conditioning", MuscleGroup.CONDITIONING),
}

enum class MuscleGroup(val label: String) {
    CHEST("Chest"),
    BACK("Back"),
    SHOULDERS("Shoulders"),
    ARMS("Arms"),
    CORE("Core"),
    LEGS("Legs"),
    CONDITIONING("Conditioning"),
}

enum class Equipment(val label: String, /** Smallest sensible jump in kg. */ val incrementKg: Double) {
    BARBELL("Barbell", 2.5),
    DUMBBELL("Dumbbell", 2.0),
    MACHINE("Machine", 5.0),
    CABLE("Cable", 2.5),
    BODYWEIGHT("Bodyweight", 0.0),
    KETTLEBELL("Kettlebell", 4.0),
    BAND("Band", 0.0),
    EZ_BAR("EZ bar", 2.5),
    SMITH("Smith machine", 2.5),
    TRAP_BAR("Trap bar", 2.5),
    OTHER("Other", 2.5),
}

/** How a set is measured. */
enum class Measure { WEIGHT_REPS, REPS, SECONDS }

enum class Pattern(val label: String) { COMPOUND("Compound"), ISOLATION("Isolation"), CONDITIONING("Conditioning") }

data class Exercise(
    val id: String,
    val name: String,
    val primary: Muscle,
    val secondary: List<Muscle>,
    val equipment: Equipment,
    val pattern: Pattern,
    val measure: Measure = if (equipment == Equipment.BODYWEIGHT || equipment == Equipment.BAND) Measure.REPS else Measure.WEIGHT_REPS,
    /** For paired equipment. Null preserves unspecific older and built-in entries. */
    val equipmentCount: Int? = null,
) {
    val equipmentLabel: String get() = when (equipmentCount) {
        1 -> "${equipment.label} (Single)"
        2 -> "${equipment.label} (Double)"
        else -> equipment.label
    }
    val group: MuscleGroup get() = primary.group

    /** Lower-body barbell lifts progress faster than upper-body ones. */
    val incrementKg: Double
        get() = if (equipment == Equipment.BARBELL && primary.group == MuscleGroup.LEGS) 5.0 else equipment.incrementKg
}
