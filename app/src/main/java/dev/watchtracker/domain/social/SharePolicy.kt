package dev.watchtracker.domain.social

import dev.watchtracker.domain.DayMetrics
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * What leaves the phone for friends. Two layers: the app uploads only the categories the user
 * shares with at least one friend (or needs for a challenge they joined), and the server then
 * filters each friend's view down to what was shared with that friend.
 */
object SharePolicy {

    /** Day fields each category reveals; mirrors CATEGORY_FIELDS on the server. */
    fun filter(day: SocialDay, categories: Set<ShareCategory>): SocialDay {
        fun <T> keep(c: ShareCategory, v: T?): T? = if (c in categories) v else null
        return SocialDay(
            date = day.date,
            recovery = keep(ShareCategory.RECOVERY, day.recovery),
            sleepMin = keep(ShareCategory.SLEEP, day.sleepMin),
            sleepScore = keep(ShareCategory.SLEEP, day.sleepScore),
            strain = keep(ShareCategory.ACTIVITY, day.strain),
            steps = keep(ShareCategory.ACTIVITY, day.steps),
            activeKcal = keep(ShareCategory.ACTIVITY, day.activeKcal),
            workouts = keep(ShareCategory.ACTIVITY, day.workouts),
            rhr = keep(ShareCategory.HEART, day.rhr),
            hrv = keep(ShareCategory.HEART, day.hrv),
            stress = keep(ShareCategory.STRESS, day.stress),
            cyclePhase = keep(ShareCategory.CYCLE, day.cyclePhase),
            foodKcal = keep(ShareCategory.FOOD, day.foodKcal),
            workoutList = if (ShareCategory.ACTIVITY in categories) day.workoutList else emptyList(),
        )
    }

    /**
     * Categories to upload: whatever is shared with any friend plus what joined, unfinished
     * challenges need. Nothing at all while sharing is paused or there is no one to share with.
     */
    fun toPublish(overview: SocialOverview): Set<ShareCategory> {
        val me = overview.me ?: return emptySet()
        if (me.paused) return emptySet()
        val forFriends = overview.friends.flatMap { it.iShare }
        val forChallenges = overview.challenges.filter { it.joined && !it.final }.map { it.metric.category }
        return (forFriends + forChallenges).toSet()
    }

    /** How many days back to upload: two weeks, or back to the start of the oldest running challenge. */
    fun window(overview: SocialOverview, today: LocalDate): Int {
        val oldest = overview.challenges.filter { it.joined && !it.final }.minOfOrNull { it.start }
        val needed = oldest?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today).toInt() + 1 } ?: 0
        return needed.coerceIn(14, 35)
    }

    /** A scored day reduced to the shareable summary; [foodKcal] and [cyclePhase] come from their own stores. */
    fun summarize(d: DayMetrics, foodKcal: Int? = null, cyclePhase: String? = null): SocialDay = SocialDay(
        date = d.date,
        recovery = d.recovery,
        sleepMin = d.sleep?.asleep?.toMinutes()?.toInt(),
        sleepScore = d.sleep?.performance ?: d.samsungSleepScore,
        strain = d.strain?.let { (it * 10).roundToInt() / 10.0 },
        steps = d.steps?.toInt(),
        activeKcal = d.activeKcal?.roundToInt(),
        workouts = d.workouts.size.takeIf { d.workouts.isNotEmpty() || d.steps != null || d.strain != null },
        rhr = d.restingHr,
        hrv = d.hrv?.let { (it * 10).roundToInt() / 10.0 },
        stress = d.stress?.average?.let { (it * 100).roundToInt() / 100.0 },
        cyclePhase = cyclePhase,
        foodKcal = foodKcal,
        workoutList = d.workouts.take(6).map { w ->
            SharedWorkout(w.type, w.title?.trim()?.takeIf { it.isNotEmpty() }?.take(40), w.duration.toMinutes().toInt().coerceAtLeast(1), w.strain?.let { (it * 10).roundToInt() / 10.0 })
        },
    )

    const val SLEEP_GOAL_MIN = 420
    const val STEP_GOAL = 10_000
    const val ACTIVE_KCAL_GOAL = 300

    /**
     * Days in a row ending today, or ending yesterday while today hasn't met the goal yet (so a
     * streak doesn't read zero every morning).
     */
    fun streaks(days: List<SocialDay>, today: LocalDate): Streaks {
        val byDate = days.associateBy { it.date }
        fun run(hit: (SocialDay) -> Boolean): Int {
            var d = if (byDate[today]?.let(hit) == true) today else today.minusDays(1)
            var n = 0
            while (true) {
                val day = byDate[d] ?: break
                if (!hit(day)) break
                n++
                d = d.minusDays(1)
            }
            return n
        }
        return Streaks(
            sleep = run { (it.sleepMin ?: 0) >= SLEEP_GOAL_MIN },
            steps = run { (it.steps ?: 0) >= STEP_GOAL },
            active = run { (it.workouts ?: 0) > 0 || (it.activeKcal ?: 0) >= ACTIVE_KCAL_GOAL },
        )
    }
}
