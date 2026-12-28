package dev.watchtracker.domain

import java.time.LocalDate
import java.time.Period

/** Sex as the user describes it; drives formulas and reference ranges, never what they can see. */
enum class Sex(val label: String) {
    FEMALE("Female"),
    MALE("Male"),
    OTHER("Intersex or another identity"),
    UNSPECIFIED("Prefer not to say"),
}

/** What the user wants the app to help with; orders cards and coach advice. */
enum class FocusArea(val label: String, val blurb: String) {
    WELLBEING("Wellbeing", "Build everyday habits that help you feel better"),
    SLEEP("Sleep", "Fall asleep easier and wake up rested"),
    FITNESS("Fitness", "Build endurance and strength"),
    STRESS("Stress", "Notice tension and recover from it"),
    WEIGHT("Weight", "Understand body composition over time"),
    CYCLE("Cycle health", "Track periods and how your cycle feels"),
    LONGEVITY("Longevity", "Habits that keep biological age down"),
}

/** Setup preferences. They guide the recap, without changing score formulas or targets. */
enum class FocusPriority(val area: FocusArea, val label: String, val guidance: String) {
    EATING_HABITS(FocusArea.WELLBEING, "Eating habits", "Log a meal in Food and review its nutrition breakdown."),
    STRESS_MANAGEMENT(FocusArea.WELLBEING, "Managing stress", "Log your mood in Journal and note what affected it."),
    DAILY_ROUTINE(FocusArea.WELLBEING, "Keeping up daily habits", "Pin a habit in Journal to make it easier to track."),
    SLEEP_SCHEDULE(FocusArea.SLEEP, "Keep a consistent sleep schedule", "Review your bedtime and wake time in Settings."),
    SLEEP_QUALITY(FocusArea.SLEEP, "Improve sleep quality", "Review sleep stages and time awake after your next tracked night."),
    FALL_ASLEEP(FocusArea.SLEEP, "Fall asleep faster", "Track evening habits in Journal and compare them with your sleep."),
    CARDIO(FocusArea.FITNESS, "Improve cardio endurance", "Review your heart rate zones in Fitness after a recorded workout."),
    TRAINING_ROUTINE(FocusArea.FITNESS, "Build a consistent training routine", "Use the Fitness calendar to spot gaps between workouts."),
    STRENGTH(FocusArea.FITNESS, "Build muscular strength", "Save a strength routine in Fitness and log your sets.");

    companion object {
        fun options(area: FocusArea) = entries.filter { it.area == area }

        fun toggleAll(selected: Set<FocusPriority>, area: FocusArea): Set<FocusPriority> {
            val group = options(area)
            return if (selected.containsAll(group)) selected - group.toSet() else selected + group
        }

        fun forGoals(selected: Set<FocusPriority>, goals: Set<FocusArea>) =
            selected.filterTo(linkedSetOf()) { it.area in goals }
    }
}

enum class Units(val label: String) { METRIC("Metric"), IMPERIAL("Imperial") }

/** Who the user is, as told during onboarding. Everything but the name is optional. */
data class UserProfile(
    val name: String = "",
    val sex: Sex = Sex.UNSPECIFIED,
    val birthDate: LocalDate? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val goals: Set<FocusArea> = emptySet(),
    val trackCycle: Boolean = false,
    val units: Units = Units.METRIC,
    val priorities: Set<FocusPriority> = emptySet(),
) {
    /** Whole years on [today]; null without a birth date. */
    fun age(today: LocalDate = LocalDate.now()): Int? =
        birthDate?.takeIf { !it.isAfter(today) }?.let { Period.between(it, today).years }

    /** Cycle tracking is offered to women and to anyone who didn't pick male. */
    val canTrackCycle: Boolean get() = sex == Sex.FEMALE || sex == Sex.OTHER

    /** True when the user opted in and the option applies to them. */
    val cycleEnabled: Boolean get() = trackCycle && canTrackCycle

    val bmi: Double? get() {
        val h = heightCm?.takeIf { it in 50.0..260.0 } ?: return null
        val w = weightKg?.takeIf { it in 20.0..400.0 } ?: return null
        return w / ((h / 100) * (h / 100))
    }
}

/** Metric/imperial conversions for the profile fields. */
object UnitConvert {
    const val CM_PER_INCH = 2.54
    const val KG_PER_LB = 0.45359237

    /** Feet and inches, rounded to the nearest inch. */
    fun cmToFeetInches(cm: Double): Pair<Int, Int> {
        val inches = Math.round(cm / CM_PER_INCH).toInt()
        return inches / 12 to inches % 12
    }

    fun feetInchesToCm(feet: Int, inches: Int): Double = (feet * 12 + inches) * CM_PER_INCH

    fun kgToLb(kg: Double): Double = kg / KG_PER_LB

    fun lbToKg(lb: Double): Double = lb * KG_PER_LB
}
