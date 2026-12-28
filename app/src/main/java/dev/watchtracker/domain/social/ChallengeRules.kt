package dev.watchtracker.domain.social

import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** How a challenge turns days into one number. */
enum class Aggregate { SUM, AVERAGE, STREAK }

/**
 * What friends compete on. Keys, fields and aggregation match the server's CHALLENGE_METRICS,
 * which scores for real; the app uses the same rules to show the user's own number live.
 */
enum class ChallengeMetric(
    val key: String,
    val title: String,
    val blurb: String,
    val unit: String,
    val aggregate: Aggregate,
    /** The category a member's days must include for the score to count. */
    val category: ShareCategory,
    val threshold: Int? = null,
) {
    STEPS("steps", "Most steps", "Total steps over the challenge", "steps", Aggregate.SUM, ShareCategory.ACTIVITY),
    SLEEP7("sleep7", "Sleep 7h+ streak", "Longest run of nights with 7 hours or more", "nights", Aggregate.STREAK, ShareCategory.SLEEP, threshold = 420),
    RECOVERY("recovery", "Best recovery", "Average recovery across the days", "%", Aggregate.AVERAGE, ShareCategory.RECOVERY),
    WORKOUTS("workouts", "Most workouts", "Count of workouts logged", "workouts", Aggregate.SUM, ShareCategory.ACTIVITY),
    ACTIVE_KCAL("active_kcal", "Most active calories", "Total active calories burned", "kcal", Aggregate.SUM, ShareCategory.ACTIVITY);

    fun value(day: SocialDay): Double? = when (this) {
        STEPS -> day.steps?.toDouble()
        SLEEP7 -> day.sleepMin?.toDouble()
        RECOVERY -> day.recovery?.toDouble()
        WORKOUTS -> day.workouts?.toDouble()
        ACTIVE_KCAL -> day.activeKcal?.toDouble()
    }

    fun format(score: Double?): String = when {
        score == null -> "No data yet"
        this == RECOVERY -> "${score.roundToInt()}%"
        this == SLEEP7 -> "${score.roundToInt()} ${if (score.roundToInt() == 1) "night" else "nights"}"
        this == WORKOUTS -> "${score.roundToInt()} ${if (score.roundToInt() == 1) "workout" else "workouts"}"
        this == ACTIVE_KCAL -> "%,d kcal".format(Locale.US, score.roundToInt())
        else -> "%,d".format(Locale.US, score.roundToInt())
    }

    companion object {
        fun of(key: String?): ChallengeMetric? = entries.firstOrNull { it.key == key }
        val LENGTHS = listOf(3 to "3 days", 7 to "1 week", 14 to "2 weeks", 28 to "4 weeks")
        const val MAX_MEMBERS = 10
    }
}

data class Score(val score: Double?, val tiebreak: Int, val days: Int)

object ChallengeRules {
    /** A member's score over [start] to the earlier of [end] and [today]; mirrors the server's scoreMember. */
    fun score(metric: ChallengeMetric, days: List<SocialDay>, start: LocalDate, end: LocalDate, today: LocalDate): Score {
        val last = if (end.isBefore(today)) end else today
        val values = days.filter { !it.date.isBefore(start) && !it.date.isAfter(last) }
            .mapNotNull { d -> metric.value(d)?.let { d.date to it } }
            .toMap()
        if (values.isEmpty()) return Score(null, 0, 0)
        return when (metric.aggregate) {
            Aggregate.SUM -> Score(values.values.sum().roundToInt().toDouble(), 0, values.size)
            Aggregate.AVERAGE -> Score((values.values.average() * 10).roundToInt() / 10.0, values.size, values.size)
            Aggregate.STREAK -> {
                var best = 0
                var run = 0
                var hits = 0
                var d = start
                while (!d.isAfter(last)) {
                    val v = values[d]
                    if (v != null && v >= (metric.threshold ?: 0)) {
                        run++; hits++; best = maxOf(best, run)
                    } else {
                        run = 0
                    }
                    d = d.plusDays(1)
                }
                Score(best.toDouble(), hits, values.size)
            }
        }
    }

    /**
     * Best first with shared places for equal score and tiebreak; unscored members last without a
     * rank. Mirrors the server's rank(), so a re-ranked live board matches the final one.
     */
    fun rank(standings: List<Standing>): List<Standing> {
        val scored = standings.filter { it.score != null }
            .sortedWith(compareByDescending<Standing> { it.score }.thenByDescending { it.tiebreak }.thenBy { it.person.userId })
        var place = 0
        var prev: Standing? = null
        val ranked = scored.mapIndexed { i, s ->
            if (prev == null || prev!!.score != s.score || prev!!.tiebreak != s.tiebreak) place = i + 1
            prev = s
            s.copy(rank = place)
        }
        return ranked + standings.filter { it.score == null }.map { it.copy(rank = null) }
    }

    fun winners(ranked: List<Standing>): List<String> = ranked.filter { it.rank == 1 && (it.score ?: 0.0) > 0 }.map { it.person.userId }

    /**
     * The board with the user's own row recomputed from their own, freshest days, so a walk shows up
     * before the next upload. Final results are never touched.
     */
    fun live(challenge: Challenge, myId: String, myDays: List<SocialDay>, today: LocalDate): Challenge {
        if (challenge.final || !challenge.joined || challenge.phase == ChallengePhase.UPCOMING) return challenge
        val mine = challenge.standings.firstOrNull { it.person.userId == myId } ?: return challenge
        if (mine.paused) return challenge
        val local = score(challenge.metric, myDays, challenge.start, challenge.end, today)
        if (local.score == null) return challenge
        val serverScore = mine.score
        // Only ever move forward: a partial local window must not undo what the server already counted.
        val better = serverScore == null || local.score > serverScore || (local.score == serverScore && local.tiebreak > mine.tiebreak)
        if (!better) return challenge
        val ranked = rank(challenge.standings.map { if (it.person.userId == myId) it.copy(score = local.score, tiebreak = local.tiebreak, days = local.days) else it })
        return challenge.copy(standings = ranked, winners = winners(ranked))
    }

    /** "3 days left", "Ends today", "Starts tomorrow", "Ended". */
    fun timeLeft(c: Challenge, today: LocalDate): String {
        val toStart = java.time.temporal.ChronoUnit.DAYS.between(today, c.start)
        val toEnd = java.time.temporal.ChronoUnit.DAYS.between(today, c.end)
        return when {
            toStart == 1L -> "Starts tomorrow"
            toStart > 1 -> "Starts in $toStart days"
            toEnd == 0L -> "Ends today"
            toEnd == 1L -> "1 day left"
            toEnd > 1 -> "$toEnd days left"
            else -> if (c.final) "Final" else "Ended"
        }
    }
}
