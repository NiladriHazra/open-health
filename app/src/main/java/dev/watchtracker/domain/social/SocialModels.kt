package dev.watchtracker.domain.social

import java.time.Instant
import java.time.LocalDate

/**
 * What a user can share with one friend. Keys match the server (server/functions/social/src/rules.js).
 * Recovery, sleep, activity and streaks are on for a new friend; the rest stay private until turned on.
 */
enum class ShareCategory(val key: String, val label: String, val detail: String) {
    RECOVERY("recovery", "Recovery", "Daily recovery score"),
    SLEEP("sleep", "Sleep", "Hours asleep and sleep score"),
    ACTIVITY("activity", "Activity", "Strain, steps, active calories, workouts"),
    STREAKS("streaks", "Streaks", "Sleep, step and active day streaks"),
    HEART("heart", "Heart", "Resting heart rate and HRV"),
    STRESS("stress", "Stress", "Average stress for the day"),
    CYCLE("cycle", "Cycle", "Which cycle phase you are in"),
    FOOD("food", "Food", "Calories eaten");

    companion object {
        val DEFAULTS: Set<ShareCategory> = setOf(RECOVERY, SLEEP, ACTIVITY, STREAKS)
        fun of(key: String?): ShareCategory? = entries.firstOrNull { it.key == key }
    }
}

/** One day's shareable summary. Every field is optional; a friend only receives what they may see. */
data class SocialDay(
    val date: LocalDate,
    val recovery: Int? = null,
    val sleepMin: Int? = null,
    val sleepScore: Int? = null,
    val strain: Double? = null,
    val steps: Int? = null,
    val activeKcal: Int? = null,
    val workouts: Int? = null,
    val rhr: Int? = null,
    val hrv: Double? = null,
    val stress: Double? = null,
    val cyclePhase: String? = null,
    val foodKcal: Int? = null,
    /** The day's workouts, shared with activity. */
    val workoutList: List<SharedWorkout> = emptyList(),
) {
    val empty: Boolean
        get() = workoutList.isEmpty() && listOf(recovery, sleepMin, sleepScore, strain, steps, activeKcal, workouts, rhr, hrv, stress, cyclePhase, foodKcal).all { it == null }
}

/** A workout as a friend sees it: kind, title, minutes and strain. */
data class SharedWorkout(val type: String, val title: String?, val minutes: Int, val strain: Double?)

/** Days in a row; null when not shared or not known. */
data class Streaks(val sleep: Int? = null, val steps: Int? = null, val active: Int? = null) {
    val any: Boolean get() = listOfNotNull(sleep, steps, active).any { it > 0 }
}

/** Someone on OpenWatch as others see them: an Atom in their colour, a name and a @username. */
data class Person(val userId: String, val username: String, val name: String, val color: String)

data class Me(
    val person: Person,
    val paused: Boolean,
    val discoverEmail: Boolean,
    val phoneSet: Boolean,
    val defaults: Set<ShareCategory>,
)

data class Friend(
    val person: Person,
    val since: Instant?,
    /** They paused sharing: nothing of theirs is visible right now. */
    val paused: Boolean,
    val sharesWithMe: Set<ShareCategory>,
    val iShare: Set<ShareCategory>,
    val updatedAt: Instant?,
    val streaks: Streaks?,
    /** Oldest first, at most 14 days, already filtered by the server. */
    val days: List<SocialDay>,
    /** Cheers I sent them in the last week: (day, cheer). */
    val cheered: List<Pair<LocalDate, String>>,
) {
    fun day(date: LocalDate): SocialDay? = days.firstOrNull { it.date == date }
    fun latest(): SocialDay? = days.lastOrNull()
}

/** [mutualNames] are up to three friends you have in common; [mutualCount] is all of them. */
data class FriendRequest(val person: Person, val at: Instant?, val mutualCount: Int = 0, val mutualNames: List<String> = emptyList()) {
    /** One line under the name: who you both know, or why it's here. */
    val reason: String
        get() = when {
            mutualCount == 1 && mutualNames.isNotEmpty() -> "You both know ${mutualNames[0]}"
            mutualCount > 1 && mutualNames.isNotEmpty() -> "$mutualCount mutual friends, including ${mutualNames[0]}"
            else -> "Wants to compete with you"
        }
}

enum class RelationState { NONE, SELF, FRIENDS, OUTGOING, INCOMING, BLOCKED;
    companion object {
        fun of(s: String?): RelationState = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: NONE
    }
}

data class FoundPerson(val person: Person, val state: RelationState)

enum class ChallengePhase { UPCOMING, ACTIVE, ENDED;
    companion object {
        fun of(s: String?): ChallengePhase = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: ACTIVE
    }
}

data class Standing(
    val person: Person,
    val score: Double?,
    val tiebreak: Int,
    val days: Int,
    val rank: Int?,
    val paused: Boolean,
)

data class Challenge(
    val id: String,
    val title: String?,
    val metric: ChallengeMetric,
    val start: LocalDate,
    val end: LocalDate,
    val phase: ChallengePhase,
    val final: Boolean,
    val creator: Person,
    val joined: Boolean,
    val invited: Boolean,
    val pending: List<Person>,
    val standings: List<Standing>,
    val winners: List<String>,
) {
    val displayTitle: String get() = title?.takeIf { it.isNotBlank() } ?: metric.title
    val lengthDays: Int get() = (java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1).toInt()
}

/** A nudge ("Time to move") or a cheer on a day. */
data class Nudge(
    val id: String,
    val from: Person,
    val cheer: Boolean,
    val preset: String?,
    val text: String?,
    val date: LocalDate?,
    val at: Instant?,
    val read: Boolean,
) {
    /** What the receiver reads: the custom text, else the preset's words. */
    val message: String
        get() = text?.takeIf { it.isNotBlank() }
            ?: if (cheer) Cheers.line(preset) else NudgePresets.text(preset) ?: "Thinking of you"
}

data class Suggestion(val name: String, val username: String)

/** Everything the Friends screen shows, as the server returned it. */
data class SocialOverview(
    val signedIn: Boolean,
    val me: Me?,
    val suggestion: Suggestion? = null,
    val friends: List<Friend> = emptyList(),
    val incoming: List<FriendRequest> = emptyList(),
    val outgoing: List<FriendRequest> = emptyList(),
    val blocked: List<Person> = emptyList(),
    val challenges: List<Challenge> = emptyList(),
    val nudges: List<Nudge> = emptyList(),
) {
    val unread: Int get() = nudges.count { !it.read } + incoming.size + challenges.count { it.invited }
}

/** What arrived since the last background check. */
data class Inbox(
    val nudges: List<Nudge>,
    val requests: List<FriendRequest>,
    val invites: List<Triple<String, String, Person?>>,
    val at: String?,
)

object NudgePresets {
    /** key -> words, same keys as the server. */
    val all: List<Pair<String, String>> = listOf(
        "move" to "Time to move",
        "bed" to "Go to bed",
        "water" to "Drink some water",
        "outside" to "Get some fresh air",
        "breathe" to "Take a breather",
        "proud" to "Nice work",
    )

    /** One-tap answers to a nudge; the server knows them as presets too. */
    val replies: List<Pair<String, String>> = listOf("thanks" to "Thanks", "onit" to "On it")

    fun text(key: String?): String? = (all + replies).firstOrNull { it.first == key }?.second
}

object Cheers {
    val all: List<Pair<String, String>> = listOf("clap" to "Applause", "fire" to "On fire", "strong" to "Strong", "heart" to "Love it")
    fun label(key: String?): String = all.firstOrNull { it.first == key }?.second ?: "Cheer"
    fun line(key: String?): String = when (key) {
        "clap" -> "Applauded your day"
        "fire" -> "Says you are on fire today"
        "strong" -> "Says you are looking strong"
        "heart" -> "Loved your day"
        else -> "Cheered your day"
    }
}
