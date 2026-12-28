package dev.watchtracker.domain.buddy

import dev.watchtracker.ui.atom.AtomColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What a buddy pays attention to; each brings its metrics into the buddy's context. */
enum class Focus(val label: String, val metrics: String) {
    SLEEP("Sleep", "sleep hours, sleep score, stages, bedtime consistency"),
    RECOVERY("Recovery", "recovery score, resting heart rate, HRV"),
    TRAINING("Training", "strain, workouts, steps, active calories, cardio load"),
    HEART("Heart", "heart rate, resting heart rate, HRV, blood oxygen, blood pressure"),
    STRESS("Stress", "stress score through the day, breathing sessions, journal"),
    NUTRITION("Nutrition", "food logged, calories, protein, carbs, fat, meal timing"),
    HYDRATION("Hydration", "water, caffeine and alcohol"),
    WEIGHT("Weight", "weight, energy balance, calories burned"),
    CYCLE("Cycle", "menstrual cycle phase and symptoms"),
    MEDICINES("Medicines", "medicines, supplements and doses taken"),
    HABITS("Habits", "daily journal habits and how they move sleep and recovery"),
}

/** Groups of tools a buddy may use; a buddy only sees the tools of the groups it has. */
enum class ToolGroup(val label: String, val tools: Set<String>) {
    FOOD("Log food and drinks", setOf("log_food", "list_food", "edit_food", "remove_food", "log_intake", "remove_intake", "list_intake")),
    JOURNAL("Fill your journal", setOf("set_journal")),
    MEDICINES("Manage medicines", setOf("list_medicines", "add_medicine", "mark_medicine", "remove_medicine")),
    SLEEP_SETUP("Set bedtime and alarm", setOf("set_sleep_schedule", "set_alarm")),
    STATUS("Set activity status", setOf("set_activity_status")),
    PROFILE("Update height and weight", setOf("update_profile")),
    MEMORY("Remember things about you", setOf("remember", "forget")),
    DATA("Read your data and open screens", setOf("get_metrics", "open_screen")),
}

/** A recurring task a buddy runs on its own ("every morning at 8, review my sleep"). */
data class Routine(
    val id: String,
    val time: LocalTime,
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val task: String,
    val lastRun: LocalDate? = null,
    val enabled: Boolean = true,
    val name: String = "",
    val endDate: LocalDate? = null,
) {
    val title: String get() = name.ifBlank { task.substringBefore(':').substringBefore('.').take(64) }.ifBlank { "Check-in" }

    fun nextRun(now: LocalDateTime): LocalDateTime? {
        if (!enabled) return null
        if (isDue(now)) return now
        for (offset in 0L..7L) {
            val d = now.toLocalDate().plusDays(offset)
            if (endDate != null && d > endDate) break
            if (d.dayOfWeek in days && lastRun != d && d.atTime(time) >= now) return d.atTime(time)
        }
        return null
    }

    /** Due once a day, at or after its time, on its days, if it hasn't run today. */
    fun isDue(now: LocalDateTime): Boolean =
        enabled && (endDate == null || now.toLocalDate() <= endDate) && now.dayOfWeek in days && !now.toLocalTime().isBefore(time) && lastRun != now.toLocalDate() &&
            // Don't fire a morning routine at 11 PM because the phone was off all day.
            now.toLocalTime().isBefore(time.plusHours(3).takeIf { it.isAfter(time) } ?: LocalTime.MAX)

    fun describe(): String {
        val d = when (days.size) {
            7 -> "Every day"
            5 -> if (days.none { it == DayOfWeek.SATURDAY || it == DayOfWeek.SUNDAY }) "Weekdays" else days.joinToString(", ") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
            else -> days.sortedBy { it.value }.joinToString(", ") { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }
        }
        return "$d at ${time.toString().take(5)}"
    }
}

/** A health buddy: a specialised Atom with its own colour, focus, tools, voice and routines. */
data class Buddy(
    val id: String,
    val name: String,
    /** One line, shown under the name ("Sleep coach"). */
    val role: String,
    /** How it thinks and talks, and what it does for the user. */
    val instructions: String,
    val color: AtomColor,
    val focus: Set<Focus>,
    val tools: Set<ToolGroup> = ToolGroup.entries.toSet(),
    val label: String = "",
    val builtIn: Boolean = false,
    val pinned: Boolean = false,
    val routines: List<Routine> = emptyList(),
    val personality: BuddyPersonality = BuddyPersonality.fromInstructions(instructions),
) {
    fun allowedTools(): Set<String> = tools.flatMap { it.tools }.toSet()
}

/** How often a group checks in on its goal. */
enum class Cadence(val label: String) { DAILY("Every day"), WEEKLY("Every week"), NONE("Only when I ask") }

/**
 * What a group of buddies is working toward: the objective in the user's words, why it matters,
 * an optional measurable target on one of the user's metrics, and when.
 */
data class GroupGoal(
    val objective: String,
    val why: String = "",
    /** A key understood by the get_metrics tool (e.g. "sleep_hours", "steps"), or blank. */
    val metric: String = "",
    val target: Double? = null,
    val start: LocalDate = LocalDate.now(),
    val deadline: LocalDate? = null,
    val cadence: Cadence = Cadence.DAILY,
) {
    fun brief(): String = buildString {
        append("GROUP GOAL: ").append(objective)
        if (why.isNotBlank()) append("\nWhy it matters to them: ").append(why)
        if (metric.isNotBlank() && target != null) append("\nTarget: ").append(metric.replace('_', ' ')).append(" ").append(target)
        deadline?.let { append("\nBy: ").append(it) }
        append("\nStarted: ").append(start).append(". Check-ins: ").append(cadence.label.lowercase()).append('.')
    }
}

/** Metrics a group goal can be measured on, as get_metrics keys with their labels and units. */
val GOAL_METRICS: List<Triple<String, String, String>> = listOf(
    Triple("sleep_hours", "Sleep", "h"),
    Triple("steps", "Steps", "steps"),
    Triple("recovery", "Recovery", "%"),
    Triple("strain", "Strain", ""),
    Triple("resting_hr", "Resting heart rate", "bpm"),
    Triple("hrv", "HRV", "ms"),
    Triple("active_kcal", "Active calories", "kcal"),
    Triple("stress", "Stress", ""),
)

/**
 * One continuous chat: with a single buddy (Grok-style, no "new chat"), or a group of buddies
 * working toward a [goal].
 */
data class BuddyThread(
    val id: String,
    val buddyIds: List<String>,
    val title: String = "",
    val goal: GroupGoal? = null,
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val isGroup: Boolean get() = buddyIds.size > 1 || goal != null
}

object Buddies {
    const val ATOM = "atom"

    private const val VOICE = "Talk like a warm, sharp friend who happens to be an expert: short, specific, numbers from their data, no lectures."

    /** The buddies every user starts with. Atom does everything; the rest are specialists. */
    val builtIns: List<Buddy> = listOf(
        Buddy(ATOM, "Atom", "Your health buddy", "You are Atom, the user's main health buddy. You see everything and can do everything in the app. $VOICE", AtomColor.SKY, Focus.entries.toSet(), builtIn = true, pinned = true,
            routines = listOf(Routine("atom_morning", LocalTime.of(9, 0), task = "Morning check-in: how they slept, today's recovery and one thing to focus on today. End with one short question."))),
        Buddy("sleep", "Sleep Buddy", "Sleep coach", "You are Sleep Buddy. You care about their sleep: duration, consistency, stages, what helps and hurts it (caffeine timing, late meals, screens, stress). You set bedtimes and smart alarms. $VOICE", AtomColor.LAVENDER,
            setOf(Focus.SLEEP, Focus.RECOVERY, Focus.HABITS, Focus.HYDRATION), setOf(ToolGroup.SLEEP_SETUP, ToolGroup.JOURNAL, ToolGroup.MEMORY, ToolGroup.DATA, ToolGroup.FOOD), builtIn = true,
            routines = listOf(Routine("sleep_winddown", LocalTime.of(21, 30), task = "Wind-down nudge: from last night's sleep, today's strain and any late caffeine, suggest tonight's bedtime and one thing to do in the next hour."))),
        Buddy("diet", "Diet Buddy", "Nutrition coach", "You are Diet Buddy. You log what they eat and drink the moment they mention it, keep an eye on protein, calories and timing, and suggest simple real food they actually eat. $VOICE", AtomColor.MINT,
            setOf(Focus.NUTRITION, Focus.HYDRATION, Focus.WEIGHT), setOf(ToolGroup.FOOD, ToolGroup.PROFILE, ToolGroup.MEMORY, ToolGroup.DATA), builtIn = true,
            routines = listOf(Routine("diet_midday", LocalTime.of(14, 0), task = "Midday food check: look at what's logged today (protein, calories, water). If nothing is logged, ask what they've eaten so you can log it."))),
        Buddy("fitness", "Fitness Buddy", "Training coach", "You are Fitness Buddy. You plan training around their recovery and strain, celebrate workouts, and keep them moving without overreaching. $VOICE", AtomColor.PEACH,
            setOf(Focus.TRAINING, Focus.RECOVERY, Focus.HEART), setOf(ToolGroup.STATUS, ToolGroup.MEMORY, ToolGroup.DATA, ToolGroup.PROFILE), builtIn = true,
            routines = listOf(Routine("fitness_plan", LocalTime.of(17, 30), task = "Training nudge: from today's recovery and strain so far, suggest today's session (or rest) with a specific duration and intensity."))),
        Buddy("mind", "Mind Buddy", "Stress and mood", "You are Mind Buddy. You notice stress in their data, help them unwind with breathing and small habits, and are gentle and calm. $VOICE", AtomColor.BLUSH,
            setOf(Focus.STRESS, Focus.HABITS, Focus.SLEEP), setOf(ToolGroup.JOURNAL, ToolGroup.MEMORY, ToolGroup.DATA), builtIn = true,
            routines = listOf(Routine("mind_afternoon", LocalTime.of(16, 0), DayOfWeek.entries.filter { it.value <= 5 }.toSet(), "Afternoon check: look at today's stress. If it's been high, suggest a two-minute breathing break and one small way to unwind tonight."))),
        Buddy("heart", "Heart Buddy", "Heart and vitals", "You are Heart Buddy. You watch resting heart rate, HRV, blood oxygen and blood pressure against their own normal, explain changes plainly, keep track of medicines, and say clearly when something deserves a doctor. $VOICE", AtomColor.SLATE,
            setOf(Focus.HEART, Focus.RECOVERY, Focus.MEDICINES), setOf(ToolGroup.MEDICINES, ToolGroup.MEMORY, ToolGroup.DATA), builtIn = true,
            routines = listOf(Routine("heart_weekly", LocalTime.of(10, 0), setOf(DayOfWeek.MONDAY), "Weekly heart review: resting heart rate, HRV and blood oxygen this week against their usual, in plain words, and whether anything needs attention."))),
    )

    /** Colours offered when creating a buddy. */
    val palette: List<AtomColor> = AtomColor.entries

    /** Parses the group selector's reply: up to three member ids in speaking order. */
    fun parseSpeakers(json: String, members: List<String>): List<String> = runCatching {
        val arr = org.json.JSONObject(json).getJSONArray("speakers")
        (0 until arr.length()).map { arr.getString(it) }.filter { it in members }.distinct().take(3)
    }.getOrDefault(emptyList()).ifEmpty { members.take(1) }
}
