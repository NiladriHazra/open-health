package dev.watchtracker.domain

import java.time.LocalDate
import kotlin.math.roundToInt

/** A max heart rate estimate and the formula it came from, so the UI can say which one. */
data class MaxHrEstimate(val bpm: Int, val formula: String)

/** Recommended nightly sleep for an age group, with a one-line personal hint. */
data class SleepNeed(val minHours: Double, val maxHours: Double, val hint: String) {
    val typicalHours: Double get() = (minHours + maxHours) / 2
}

/** One body-fat category, with its lower bound inclusive and upper bound exclusive. */
data class BodyFatBand(val label: String, val from: Double, val until: Double) {
    operator fun contains(pct: Double): Boolean = pct >= from && pct < until
}

/**
 * Sex- and age-aware defaults. Each formula is a population average with a few beats or points
 * of spread either way, so the UI should present them as starting points the user can override.
 */
object Personalise {

    /**
     * Gulati et al. 2010 (206 minus 0.88 times age) for women, which fits women better than
     * formulas fitted mostly on men; Tanaka et al. 2001 (208 minus 0.7 times age) otherwise.
     */
    fun maxHr(sex: Sex, age: Int): MaxHrEstimate = when (sex) {
        Sex.FEMALE -> MaxHrEstimate((206 - 0.88 * age).roundToInt(), "Gulati")
        else -> MaxHrEstimate((208 - 0.7 * age).roundToInt(), "Tanaka")
    }

    /** Max HR for scoring: the user's own override wins, then the sex-aware estimate. */
    fun maxHr(profile: UserProfile, settings: UserSettings, today: LocalDate = LocalDate.now()): Int =
        if (settings.maxHrOverride > 0) settings.maxHrOverride
        else maxHr(profile.sex, profile.age(today) ?: settings.age).bpm

    /** Settings with the age taken from the profile's birth date; other fields untouched. */
    fun userSettings(profile: UserProfile, base: UserSettings, today: LocalDate = LocalDate.now()): UserSettings =
        profile.age(today)?.takeIf { it in 13..110 }?.let { base.copy(age = it) } ?: base

    /**
     * The settings every score is built with: the profile's age and sex on top of the saved ones,
     * exactly as the app does, so the widget worker and friends' summary can't compute a
     * different max heart rate (and so different strain, zones and recovery) than the app shows.
     */
    fun scoringSettings(profile: UserProfile, base: UserSettings, today: LocalDate = LocalDate.now()): UserSettings =
        userSettings(profile, base, today).copy(sex = profile.sex)

    /**
     * Hours per night from the National Sleep Foundation and AASM consensus panels
     * (teens 8 to 10, adults 7 to 9, over 65 7 to 8), plus a hint for the user.
     */
    fun sleepNeed(age: Int?, sex: Sex = Sex.UNSPECIFIED, trackCycle: Boolean = false): SleepNeed {
        val (min, max) = when {
            age == null -> 7.0 to 9.0
            age < 18 -> 8.0 to 10.0
            age < 65 -> 7.0 to 9.0
            else -> 7.0 to 8.0
        }
        val hint = when {
            trackCycle && sex != Sex.MALE -> "Sleep earlier the days before your period."
            age != null && age < 18 -> "Teens need more sleep than adults."
            age != null && age >= 65 -> "Morning daylight keeps sleep steady."
            else -> "Keep a steady wake time."
        }
        return SleepNeed(min, max, hint)
    }

    /**
     * American Council on Exercise body-fat categories. Without a stated sex the bounds sit
     * halfway between the two tables, since healthy body fat differs by sex hormones.
     */
    fun bodyFatBands(sex: Sex): List<BodyFatBand> {
        val female = listOf(10.0, 14.0, 21.0, 25.0, 32.0)
        val male = listOf(2.0, 6.0, 14.0, 18.0, 25.0)
        val bounds = when (sex) {
            Sex.FEMALE -> female
            Sex.MALE -> male
            else -> female.zip(male) { f, m -> (f + m) / 2 }
        }
        return listOf(
            BodyFatBand("Essential", bounds[0], bounds[1]),
            BodyFatBand("Athletic", bounds[1], bounds[2]),
            BodyFatBand("Fit", bounds[2], bounds[3]),
            BodyFatBand("Average", bounds[3], bounds[4]),
            BodyFatBand("High", bounds[4], 100.0),
        )
    }

    /** Category for [pct]; below the essential floor counts as "Below essential". */
    fun bodyFatBand(sex: Sex, pct: Double): String {
        val bands = bodyFatBands(sex)
        if (pct < bands.first().from) return "Below essential"
        return bands.firstOrNull { pct in it }?.label ?: bands.last().label
    }

    /**
     * Caveats that matter for this person's BMI: it can't tell muscle from fat, it reads low on
     * fat for older adults, and body fat (when measured) is the better guide.
     */
    fun bmiNotes(profile: UserProfile, bmi: Double, bodyFatPct: Double? = null, today: LocalDate = LocalDate.now()): List<String> = buildList {
        val age = profile.age(today)
        val band = Body.bmiBand(bmi)
        if (bodyFatPct != null) {
            val fatBand = bodyFatBand(profile.sex, bodyFatPct)
            if (band == BmiBand.OVER && fatBand in setOf("Athletic", "Fit")) {
                add("Body fat is $fatBand, so BMI likely reflects muscle.")
            } else {
                add("Body fat is $fatBand for your profile.")
            }
        } else {
            add("BMI can't tell muscle from fat.")
        }
        if (age != null && age >= 65) add("Over 65, a BMI of 23 to 30 is fine.")
        if (age != null && age < 18) add("Under 18, adult BMI bands don't apply.")
        if (profile.sex == Sex.FEMALE && profile.trackCycle) add("Weight swings across your cycle.")
    }
}
