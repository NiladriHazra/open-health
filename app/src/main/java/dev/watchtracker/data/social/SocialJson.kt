package dev.watchtracker.data.social

import dev.watchtracker.domain.social.Challenge
import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.ChallengePhase
import dev.watchtracker.domain.social.FoundPerson
import dev.watchtracker.domain.social.Friend
import dev.watchtracker.domain.social.FriendRequest
import dev.watchtracker.domain.social.Inbox
import dev.watchtracker.domain.social.Me
import dev.watchtracker.domain.social.Nudge
import dev.watchtracker.domain.social.Person
import dev.watchtracker.domain.social.RelationState
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import dev.watchtracker.domain.social.SharedWorkout
import dev.watchtracker.domain.social.SocialOverview
import dev.watchtracker.domain.social.Standing
import dev.watchtracker.domain.social.Streaks
import dev.watchtracker.domain.social.Suggestion
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/** The social function's JSON, both ways. Pure, so it is unit tested with the real org.json. */
object SocialJson {

    fun overview(o: JSONObject): SocialOverview = SocialOverview(
        signedIn = o.optBoolean("signedIn", false),
        me = o.optJSONObject("me")?.let(::me),
        suggestion = o.optJSONObject("suggestion")?.let { Suggestion(it.str("name").orEmpty(), it.str("username").orEmpty()) },
        friends = o.objects("friends").map(::friend),
        incoming = o.objects("incoming").map(::request),
        outgoing = o.objects("outgoing").map(::request),
        blocked = o.objects("blocked").map(::person),
        challenges = o.objects("challenges").mapNotNull(::challenge),
        nudges = o.objects("nudges").map(::nudge),
    )

    fun me(o: JSONObject) = Me(
        person = person(o),
        paused = o.optBoolean("paused", false),
        discoverEmail = o.optBoolean("discoverEmail", true),
        phoneSet = o.optBoolean("phoneSet", false),
        defaults = categories(o.optJSONArray("defaults")) ?: ShareCategory.DEFAULTS,
    )

    fun person(o: JSONObject) = Person(
        userId = o.optString("userId"),
        username = o.optString("username"),
        name = o.str("name") ?: o.optString("username"),
        color = o.str("color") ?: "SKY",
    )

    fun found(o: JSONObject) = FoundPerson(person(o), RelationState.of(o.str("state")))

    private fun request(o: JSONObject) = FriendRequest(
        person(o),
        instant(o.str("at")),
        mutualCount = o.optJSONObject("mutual")?.optInt("count", 0) ?: 0,
        mutualNames = o.optJSONObject("mutual")?.optJSONArray("names")?.strings().orEmpty(),
    )

    private fun friend(o: JSONObject) = Friend(
        person = person(o),
        since = instant(o.str("since")),
        paused = o.optBoolean("paused", false),
        sharesWithMe = categories(o.optJSONArray("sharesWithMe")) ?: emptySet(),
        iShare = categories(o.optJSONArray("iShare")) ?: ShareCategory.DEFAULTS,
        updatedAt = instant(o.str("updatedAt")),
        streaks = o.optJSONObject("streaks")?.let { Streaks(it.int("sleep"), it.int("steps"), it.int("active")) },
        days = o.objects("days").mapNotNull(::day).sortedBy { it.date },
        cheered = o.objects("cheered").mapNotNull { c -> date(c.str("date"))?.let { it to c.optString("preset") } },
    )

    fun day(o: JSONObject): SocialDay? = date(o.str("date"))?.let { d ->
        SocialDay(
            date = d,
            recovery = o.int("recovery"),
            sleepMin = o.int("sleepMin"),
            sleepScore = o.int("sleepScore"),
            strain = o.num("strain"),
            steps = o.int("steps"),
            activeKcal = o.int("activeKcal"),
            workouts = o.int("workouts"),
            rhr = o.int("rhr"),
            hrv = o.num("hrv"),
            stress = o.num("stress"),
            cyclePhase = o.str("cyclePhase"),
            foodKcal = o.int("foodKcal"),
            workoutList = o.objects("workoutList").mapNotNull { w ->
                val minutes = w.int("min") ?: return@mapNotNull null
                SharedWorkout(w.optString("type"), w.str("title"), minutes, w.num("strain"))
            },
        )
    }

    /** A day for upload; fields that are null are sent as null so the server clears them. */
    fun dayJson(d: SocialDay): JSONObject = JSONObject()
        .put("date", d.date.toString())
        .put("recovery", d.recovery ?: JSONObject.NULL)
        .put("sleepMin", d.sleepMin ?: JSONObject.NULL)
        .put("sleepScore", d.sleepScore ?: JSONObject.NULL)
        .put("strain", d.strain ?: JSONObject.NULL)
        .put("steps", d.steps ?: JSONObject.NULL)
        .put("activeKcal", d.activeKcal ?: JSONObject.NULL)
        .put("workouts", d.workouts ?: JSONObject.NULL)
        .put("rhr", d.rhr ?: JSONObject.NULL)
        .put("hrv", d.hrv ?: JSONObject.NULL)
        .put("stress", d.stress ?: JSONObject.NULL)
        .put("cyclePhase", d.cyclePhase ?: JSONObject.NULL)
        .put("foodKcal", d.foodKcal ?: JSONObject.NULL)
        .put(
            "workoutList",
            if (d.workoutList.isEmpty()) JSONObject.NULL
            else JSONArray(d.workoutList.map { w -> JSONObject().put("type", w.type).put("title", w.title ?: "").put("min", w.minutes).put("strain", w.strain ?: JSONObject.NULL) }),
        )

    fun challenge(o: JSONObject): Challenge? {
        val metric = ChallengeMetric.of(o.str("metric")) ?: return null
        val start = date(o.str("start")) ?: return null
        val end = date(o.str("end")) ?: return null
        return Challenge(
            id = o.optString("id"),
            title = o.str("title"),
            metric = metric,
            start = start,
            end = end,
            phase = ChallengePhase.of(o.str("phase")),
            final = o.optBoolean("final", false),
            creator = o.optJSONObject("creator")?.let(::person) ?: Person("", "", "Someone", "SLATE"),
            joined = o.optBoolean("joined", false),
            invited = o.optBoolean("invited", false),
            pending = o.objects("pending").map(::person),
            standings = o.objects("standings").map { s ->
                Standing(person(s), s.num("score"), s.optInt("tiebreak", 0), s.optInt("days", 0), s.int("rank"), s.optBoolean("paused", false))
            },
            winners = o.optJSONArray("winners")?.strings().orEmpty(),
        )
    }

    fun nudge(o: JSONObject) = Nudge(
        id = o.optString("id"),
        from = o.optJSONObject("from")?.let(::person) ?: Person("", "", "A friend", "SKY"),
        cheer = o.optString("kind") == "cheer",
        preset = o.str("preset"),
        text = o.str("text"),
        date = date(o.str("date")),
        at = instant(o.str("at")),
        read = o.optBoolean("read", false),
    )

    fun inbox(o: JSONObject) = Inbox(
        nudges = o.objects("nudges").map(::nudge),
        requests = o.objects("requests").map(::request),
        invites = o.objects("invites").map { Triple(it.optString("id"), it.str("title") ?: (ChallengeMetric.of(it.str("metric"))?.title ?: "A challenge"), it.optJSONObject("from")?.let(::person)) },
        at = o.str("at"),
    )

    fun categories(a: JSONArray?): Set<ShareCategory>? = a?.strings()?.mapNotNull(ShareCategory::of)?.toSet()

    fun categoriesJson(c: Collection<ShareCategory>): JSONArray = JSONArray(c.map { it.key })

    // ---- helpers --------------------------------------------------------------------------------

    private fun JSONObject.objects(key: String): List<JSONObject> = optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    private fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotEmpty() } }
    private fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
    private fun JSONObject.num(key: String): Double? = if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
    private fun JSONObject.int(key: String): Int? = num(key)?.toInt()

    private fun date(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    /** Server timestamps look like "2026-10-09T10:13:54.099+00:00". */
    fun instant(s: String?): Instant? = s?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrElse { runCatching { Instant.parse(s) }.getOrNull() } }
}
