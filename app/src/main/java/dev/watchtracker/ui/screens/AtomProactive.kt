package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class AtomStarter(val label: String, val draft: String)
internal data class AtomBrief(val heading: String, val note: String, val starters: List<AtomStarter>)

internal fun List<Goal>.stepTarget(date: LocalDate) =
    filter { it.metric == GoalMetric.STEPS && it.createdOn <= date && it.target.isFinite() && it.target >= 1 }
        .maxByOrNull { it.createdOn }?.target?.roundToLong()

/** Keep this local and deterministic. No chat history, journal text or free-form goal titles in drafts. */
internal fun atomBrief(date: LocalDate, days: List<DayMetrics>, goals: List<Goal>, today: LocalDate): AtomBrief {
    val day = days.firstOrNull { it.date == date }
    val previous = days.filter { it.date < date && it.date >= date.minusDays(7) }.distinctBy { it.date }
    val heading = if (date == today) "Today’s check-in" else date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    val items = mutableListOf<AtomStarter>()
    var note: String? = null
    fun offer(context: String, label: String, draft: String) {
        if (note == null) note = context
        items.add(AtomStarter(label, draft))
    }
    val steps = day?.steps?.takeIf { it >= 0 }
    val goal = goals.stepTarget(date)
    val numbers = NumberFormat.getIntegerInstance()
    if (steps != null && goal != null) {
        val progress = "${numbers.format(steps)} of ${numbers.format(goal)} steps"
        val met = steps >= goal
        offer(
            if (met) "Step goal reached. $progress." else "$progress recorded.",
            if (met) "Review my step streak" else "Check my step goal",
            "How often did I meet my step goal in the seven days ending $date? Leave out days with no readings.",
        )
    }
    day?.sleep?.asleep?.toMinutes()?.takeIf { it > 0 }?.let { minutes ->
        val nights = previous.mapNotNull { it.sleep?.asleep?.toMinutes()?.takeIf { n -> n > 0 } }
        val delta = if (nights.size >= 3) minutes - nights.average().roundToLong() else 0L
        val total = "${minutes / 60}h ${minutes % 60}m"
        val comparison = if (delta == 0L) "" else ", ${abs(delta)} min ${if (delta > 0) "more" else "less"} than your previous ${nights.size} recorded nights on average"
        offer("You slept $total$comparison.", "Break down my sleep",
            "Summarize my sleep for $date and compare it with the preceding week where data is available.")
    }
    val workouts = day?.workouts.orEmpty().filter { it.end > it.start }
    if (workouts.isNotEmpty()) {
        val minutes = workouts.sumOf { it.duration.seconds } / 60
        val count = if (workouts.size == 1) "1 workout" else "${workouts.size} workouts"
        offer(if (minutes > 0) "$count logged · $minutes min in total." else "$count logged.",
            "Review my training", "Walk me through my recorded workouts on $date and how they compare with my recent sessions.")
    }
    day?.recovery?.takeIf { it in 0..100 }?.let { score ->
        val recent = previous.mapNotNull { it.recovery?.takeIf { n -> n in 0..100 } }
        val comparison = if (recent.size >= 3) " Your previous ${recent.size} recorded scores averaged ${recent.average().roundToInt()}%." else ""
        offer("Recovery score · $score%.$comparison", "Explain my recovery score",
            "What readings went into my recovery score on $date? Explain what is known and what’s missing.")
    }
    if (steps != null && goal == null) {
        offer("${numbers.format(steps)} steps recorded.", "Find my walking patterns",
            "Show my daily steps for the week ending $date. Mark missing days separately.")
    }
    if (items.isEmpty()) {
        items.add(AtomStarter("How do I connect my watch?", "Help me check my data source and start syncing my watch."))
    }
    items.add(AtomStarter("Build a short workout", "Help me draft a short workout. Ask about my equipment and available time first."))
    items.add(AtomStarter("Set a weekly goal", "Help me choose one measurable goal for the coming week. Ask what I want to focus on first."))
    return AtomBrief(heading, note ?: "What would you like to work on? We can start with a goal or check your watch connection.", items.take(3))
}

/** Selecting a suggestion only fills the composer. The user decides whether to send it. */
@Composable
internal fun AtomProactive(state: UiState, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val brief = atomBrief(state.selectedDate, state.days, state.goals, LocalDate.now())
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Column(
            Modifier.fillMaxWidth().cardSurface().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(Palette.strain, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(brief.heading, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            }
            Text(brief.note, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        }
        brief.starters.forEach { starter ->
            Row(
                Modifier.fillMaxWidth().pressSquish(0.985f).clip(RoundedCornerShape(15.dp))
                    .background(Palette.surface).clickable(role = Role.Button, onClickLabel = "Fill message") { onPick(starter.draft) }
                    .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(starter.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            }
        }
    }
}

/** One optional draft in a new direct chat. A reminder's name and instructions stay private.
 * Never claim the reminder was delivered or change when it runs. */
internal fun todayStarter(
    state: UiState?, buddy: Buddy?, today: LocalDate, hour: Int,
): Triple<String, String, String>? {
    if (buddy?.id != Buddies.ATOM || state == null || state.selectedDate != today ||
        state.syncFailed || state.refreshing) return null
    // This is a suggestion, not a second delivery. Respect scheduled days even after a check-in ran.
    if (buddy.routines.none { it.enabled && today.dayOfWeek in it.days && it.endDate?.isBefore(today) != true }) return null
    val day = state.selectedDay ?: return null
    val minutes = day.sleep?.asleep?.toMinutes()?.takeIf { it > 0 }
    if (hour in 4..11 && minutes != null) {
        val earlier = state.days.asSequence().filter { it.date in today.minusDays(7)..today.minusDays(1) }
            .distinctBy { it.date }.mapNotNull { it.sleep?.asleep?.toMinutes()?.takeIf { n -> n > 0 } }.toList()
        val delta = if (earlier.size >= 3) minutes - earlier.average().roundToLong() else 0L
        val note = if (abs(delta) >= 15) "${abs(delta)}m ${if (delta > 0) "above" else "below"} average"
            else "${minutes / 60}h ${minutes % 60}m asleep"
        return Triple("Plan my morning", note,
            "Compare last night’s sleep with the previous seven nights, skipping missing readings. Help me choose one priority for this morning.")
    }
    val training = day.workouts.filter { it.end > it.start }.sumOf { it.duration.seconds } / 60
    if (training > 0) return Triple("Review my sessions", "$training min logged",
        "Summarize today’s workouts and ask how they felt before suggesting a next step.")
    val steps = day.steps?.takeIf { it >= 0 }
    val target = state.goals.stepTarget(today)
    if (steps != null && target != null && steps < target && hour in 12..18) {
        val remaining = NumberFormat.getIntegerInstance().format(target - steps)
        return Triple("Fit in a walk", "$remaining steps to goal",
            "How far am I from today’s step goal? Ask how much time I have before helping me plan a walk.")
    }
    if (hour >= 19 && steps != null && steps > 0) return Triple("Wrap up today", "${NumberFormat.getIntegerInstance().format(steps)} steps",
        "Recap my recorded activity today and help me choose one realistic goal for tomorrow.")
    return null
}

/** Use measured values and topic cues locally. Never copy conversation text into a draft. */
internal fun buddySuggestions(
    state: UiState?,
    buddy: Buddy?,
    previous: String?,
    today: LocalDate = LocalDate.now(),
    hour: Int = java.time.LocalTime.now().hour,
    offerToday: Boolean = false,
): List<Triple<String, String, String>> {
    val date = state?.selectedDate ?: today
    val day = state?.days?.firstOrNull { it.date == date }
    val options = mutableListOf<Triple<String, String, String>>()
    fun offer(label: String, subtitle: String, draft: String) {
        if (options.none { it.first == label } && !draft.equals(previous?.trim(), ignoreCase = true))
            options.add(Triple(label, subtitle, draft))
    }
    val night = hour >= 17 || hour < 4
    val past = date != today
    val next = if (past) "Plan my next day" else if (night) "Plan tomorrow" else "Plan the rest of today"
    val topic = previous.orEmpty().lowercase()
    if (offerToday && previous == null) {
        todayStarter(state, buddy, today, hour)?.let { (label, note, draft) -> offer(label, note, draft) }
    }
    if (topic.isNotBlank()) {
        when {
            topic.contains("sleep") || topic.contains("bedtime") ->
                offer("Build a wind-down plan", "For tonight", "Turn that into a short wind-down routine for tonight.")
            topic.contains("train") || topic.contains("workout") || topic.contains("recovery") ->
                offer("Adjust my workout", "Based on our chat", "How would you adjust my next workout based on that?")
            topic.contains("meal") || topic.contains("food") ->
                offer("Suggest a swap", "Food and nutrition", "What is one simple swap I can make for that meal?")
            topic.contains("week") ->
                offer("Choose one goal", "For the next seven days", "What is one measurable goal I could try based on this week?")
            else -> offer("What should I do next?", "Based on our chat", "What is one practical next step based on your last answer?")
        }
    }
    when (buddy?.id) {
        "sleep" -> offer(if (night) "Get ready for bed" else "Review my sleep",
            day?.sleep?.asleep?.toMinutes()?.takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m asleep" } ?: "Sleep and routines",
            if (night) "Help me choose a wind-down time based on my schedule." else "What stands out about my sleep on $date? Use only recorded nights.")
        "diet" -> offer(if (night) "Plan a light dinner" else "Plan my next meal", "Food and nutrition", "Help me plan my next meal. Ask about my preferences and ingredients first.")
        "fitness" -> offer("Plan my workout", day?.recovery?.let { "$it% recovery" } ?: "Time and equipment",
            "Help me plan a workout around my available time, equipment and recent activity.")
        "mind" -> offer("Take a short pause", if (night) "Evening check-in" else "Two-minute reset", "Guide me through a two-minute pause and ask how I feel.")
        "heart" -> offer("Review my heart rate", day?.restingHr?.let { "$it bpm at rest" } ?: "Recent trends", "Compare my recorded resting heart rates over the week ending $date. Flag missing days.")
        null, "atom" -> Unit
        else -> offer("Check in with me", buddy.role, "Give me one thing to focus on based on my recent data.")
    }
    if (state != null) {
        val brief = atomBrief(date, state.days, state.goals, today)
        brief.starters.forEachIndexed { index, starter ->
            val context = when {
                index == 0 -> brief.note.substringBefore(", ")
                "recovery" in starter.label -> day?.recovery?.let { "Recovery · $it%" }
                "training" in starter.label -> day?.workouts?.sumOf { it.duration.toMinutes() }?.let { "$it min recorded" }
                "walking" in starter.label -> day?.steps?.let { "${NumberFormat.getIntegerInstance().format(it)} steps" }
                else -> null
            }
            offer(starter.label, context ?: brief.heading, starter.draft)
        }
        if (state.days.count { it.date in date.minusDays(6)..date } >= 2)
            offer("Analyse my week", "Last seven days", "Compare my sleep, strain and recovery for the week ending $date. Skip missing readings.")
    }
    offer(next, "Sleep and training", "$next around my schedule and recent activity.")
    return options
}
