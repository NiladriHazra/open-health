package dev.watchtracker.ui.screens

import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.data.weather.WeatherForecast
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Focus
import dev.watchtracker.domain.buddy.ToolGroup
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

internal enum class TodayAction(val label: String) {
    SCHEDULE("Sleep schedule"), SLEEP("View sleep"), RECOVERY("View recovery"),
    JOURNAL("Open journal"), STEPS("View steps"), ACTIVITY("View activities"), WEEK("Weekly report"),
}

internal data class AtomTodayPlan(
    val heading: String,
    val title: String,
    val reason: String,
    val action: TodayAction,
    val canPlanTime: Boolean = false,
    val weather: WeatherAdvice? = null,
)

/** One on-device suggestion. Never consumes chats, free-form goal text, calendar events or cloud memory. */
internal fun atomTodayPlan(
    state: UiState, now: ZonedDateTime, status: ActivityStatus, use24h: Boolean,
    forecast: WeatherForecast? = null,
): AtomTodayPlan? {
    val today = now.toLocalDate()
    if (state.selectedDate != today || !state.ai.ready || state.phase != Phase.Ready ||
        state.deletingAccount || state.syncFailed || state.refreshing || now.hour < 4) return null
    val atom = state.ai.buddy(Buddies.ATOM) ?: return null
    if (ToolGroup.DATA !in atom.tools || atom.routines.none {
            it.enabled && today.dayOfWeek in it.days && (it.endDate == null || today <= it.endDate)
        }) return null
    val day = state.selectedDay ?: return null
    val morning = now.hour < 12
    val evening = now.hour >= 18
    val heading = when {
        morning -> "This morning"
        evening -> "Tonight"
        else -> "This afternoon"
    }
    if (status != ActivityStatus.ACTIVE) {
        return if (Focus.HABITS in atom.focus && ToolGroup.JOURNAL in atom.tools)
            AtomTodayPlan(heading, "Note how you feel", "Your status is “${status.label}”. Activity prompts are paused.", TodayAction.JOURNAL)
        else null
    }

    val training = Focus.TRAINING in atom.focus
    val steps = day.steps?.takeIf { training && it >= 0 }
    val number = NumberFormat.getIntegerInstance()
    val target = state.goals.stepTarget(today)
    if (!morning && !evening && steps != null &&
        (target?.let { steps >= it } ?: (today.dayOfWeek == DayOfWeek.SUNDAY))) {
        val recent = state.days.asSequence().filter { it.date in today.minusDays(6)..today }.distinctBy { it.date }
        val values = recent.mapNotNull { it.steps?.takeIf { value -> value >= 0 } }.toList()
        if (values.size >= 3) return AtomTodayPlan(
            "Last 7 days", "Review your week",
            "You averaged ${number.format(values.average().roundToLong())} steps across ${values.size} recorded days.",
            TodayAction.WEEK,
        )
    }
    val sleep = day.sleep?.takeIf { Focus.SLEEP in atom.focus && it.end <= now.toInstant() && it.asleep.toMinutes() > 0 }
    val bedtime = state.settings.bedtime?.takeIf { Focus.SLEEP in atom.focus }
    val canSchedule = ToolGroup.SLEEP_SETUP in atom.tools
    if (evening && canSchedule && bedtime != null) {
        val time = bedtime.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a"))
        return AtomTodayPlan(heading, "Plan your wind-down", "Your saved bedtime is $time. Adjust it for tonight if needed.", TodayAction.SCHEDULE)
    }
    if (sleep != null && (morning || evening)) {
        val minutes = sleep.asleep.toMinutes()
        val amount = "${minutes / 60}h ${minutes % 60}m"
        val shortfall = sleep.need.toMinutes() - minutes
        if (canSchedule && shortfall >= 30) return AtomTodayPlan(
            heading, "Make room for sleep", "You slept $amount, $shortfall min below your sleep target.", TodayAction.SCHEDULE,
        )
        return AtomTodayPlan(heading, "Check last night’s sleep", "You logged $amount. See how it compares with recent nights.", TodayAction.SLEEP)
    }
    val recovery = day.recovery?.takeIf { Focus.RECOVERY in atom.focus && it in 0..100 }
    if (recovery != null && morning) return AtomTodayPlan(
        heading, "Review your recovery", "Today’s score is $recovery%. See which readings contributed.", TodayAction.RECOVERY,
    )
    val completed = day.workouts.filter {
        training && it.start < it.end && it.end <= now.toInstant() && it.end.atZone(now.zone).toLocalDate() == today
    }
    if (completed.isNotEmpty()) {
        val minutes = completed.sumOf { it.duration.seconds } / 60
        val duration = if (minutes == 0L) "Under a minute" else "$minutes min"
        return AtomTodayPlan(heading, "Review your activity",
            "$duration recorded across ${completed.size} ${if (completed.size == 1) "workout" else "workouts"} today.", TodayAction.ACTIVITY)
    }
    if (steps != null) {
        if (target != null && steps < target && !evening) {
            val progress = "${number.format(steps)} of ${number.format(target)} steps logged."
            val advice = forecast?.let { weatherAdvice(it, now, use24h, state.profile.units) }
            return AtomTodayPlan(
                heading, advice?.title ?: "Fit in a short walk",
                "$progress " + (advice?.reason ?: "${number.format(target - steps)} to go."),
                TodayAction.STEPS, canPlanTime = true, weather = advice,
            )
        }
        val met = target != null && steps >= target
        return AtomTodayPlan(heading, if (met) "Review your step goal" else "Check your step trend",
            if (met) "You’ve reached your goal with ${number.format(steps)} steps." else "${number.format(steps)} steps logged today. Compare your recent days.",
            TodayAction.STEPS)
    }
    return null
}
