package dev.watchtracker.domain

import java.time.LocalTime

/** Part of the day from local time; drives the sky artwork and, in Auto theme, light or dark. */
enum class DayPhase(val art: String, val dark: Boolean) {
    DAWN("bg_sky_dawn", false),
    MORNING("bg_sky_morning", false),
    NOON("bg_sky_noon", false),
    EVENING("bg_sky_evening", false),
    DUSK("bg_sky_dusk", true),
    NIGHT("bg_sky_night", true);

    companion object {
        fun at(time: LocalTime): DayPhase = when (time.hour) {
            in 5..7 -> DAWN
            in 8..10 -> MORNING
            in 11..15 -> NOON
            in 16..18 -> EVENING
            in 19..20 -> DUSK
            else -> NIGHT
        }
    }
}
