package dev.watchtracker.data.social

import android.content.Context
import dev.watchtracker.BuildConfig
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.FoundPerson
import dev.watchtracker.domain.social.Inbox
import dev.watchtracker.domain.social.Me
import dev.watchtracker.domain.social.RelationState
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import dev.watchtracker.domain.social.Streaks
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Why the social function said no; [code] matches its `error` (sign_in, no_username, taken, slow_down...). */
class SocialException(val code: String, message: String) : Exception(message)

/**
 * The Worker social handler (server/functions/social), called as the signed-in user through
 * the app's existing [Cloud] session. Every call is one synchronous execution.
 */
class SocialApi(context: Context) {
    private val cloud = Cloud.get(context)

    private suspend fun call(action: String, build: JSONObject.() -> Unit = {}): JSONObject {
        val body = JSONObject().put("action", action).put("today", LocalDate.now().toString()).apply(build)
        val execution = cloud.execute(FUNCTION, body)
        val json = runCatching { JSONObject(execution.body) }.getOrNull()
            ?: throw SocialException("server_error", "Friends are not reachable right now (HTTP ${execution.status}).")
        if (execution.status !in 200..299 || json.has("error")) {
            throw SocialException(json.optString("error", "server_error"), json.optString("message").ifBlank { "Something went wrong. Try again." })
        }
        return json
    }

    /** The raw overview, so the repository can cache exactly what the server said. */
    suspend fun overviewJson(): JSONObject = call("overview")

    suspend fun check(username: String): Triple<Boolean, String?, List<String>> = call("check") { put("username", username) }.let { o ->
        Triple(o.optBoolean("available"), o.optString("problem").takeIf { it.isNotEmpty() && it != "null" }, o.optJSONArray("ideas")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty())
    }

    suspend fun claim(username: String, name: String, color: String): Me =
        SocialJson.me(call("claim") { put("username", username); put("name", name); put("color", color) }.getJSONObject("me"))

    suspend fun settings(build: JSONObject.() -> Unit): Me = SocialJson.me(call("settings", build).getJSONObject("me"))

    suspend fun salt(): String = call("salt").getString("salt")

    suspend fun find(username: String): FoundPerson? = call("find") { put("username", username) }.optJSONObject("user")?.let(SocialJson::found)

    suspend fun match(hashes: Collection<String>): List<FoundPerson> = call("match") { put("hashes", JSONArray(hashes.toList())) }
        .optJSONArray("users")?.let { a -> (0 until a.length()).map { SocialJson.found(a.getJSONObject(it)) } }.orEmpty()

    suspend fun relation(action: String, userId: String, accept: Boolean? = null): RelationState =
        RelationState.of(call(action) { put("userId", userId); accept?.let { put("accept", it) } }.optString("state"))

    suspend fun share(userId: String, categories: Set<ShareCategory>) {
        call("share") { put("userId", userId); put("categories", SocialJson.categoriesJson(categories)) }
    }

    suspend fun publish(days: List<SocialDay>, streaks: Streaks?) {
        call("publish") {
            put("days", JSONArray(days.map(SocialJson::dayJson)))
            streaks?.let { s -> put("streaks", JSONObject().put("sleep", s.sleep ?: 0).put("steps", s.steps ?: 0).put("active", s.active ?: 0)) }
        }
    }

    suspend fun nudge(userId: String, preset: String?, text: String?) {
        call("nudge") { put("userId", userId); put("kind", "nudge"); preset?.let { put("preset", it) }; text?.let { put("text", it) } }
    }

    /** False when that cheer was already sent for that day. */
    suspend fun cheer(userId: String, preset: String, date: LocalDate): Boolean =
        call("nudge") { put("userId", userId); put("kind", "cheer"); put("preset", preset); put("date", date.toString()) }.optBoolean("sent", false)

    suspend fun markRead(ids: List<String>? = null) {
        call("read") { ids?.let { put("ids", JSONArray(it)) } }
    }

    suspend fun clear(ids: List<String>?) {
        call("clear") { ids?.let { put("ids", JSONArray(it)) } }
    }

    suspend fun inbox(since: String?): Inbox = SocialJson.inbox(call("inbox") { since?.let { put("since", it) } })

    suspend fun createChallenge(metric: ChallengeMetric, days: Int, startTomorrow: Boolean, invite: List<String>, title: String?): String =
        call("challenge_create") {
            put("metric", metric.key); put("days", days); put("start", if (startTomorrow) "tomorrow" else "today")
            put("invite", JSONArray(invite)); title?.let { put("title", it) }
        }.optString("id")

    suspend fun respondChallenge(id: String, accept: Boolean) {
        call("challenge_respond") { put("id", id); put("accept", accept) }
    }

    suspend fun leaveChallenge(id: String) {
        call("challenge_leave") { put("id", id) }
    }

    suspend fun leave() {
        call("leave")
    }

    companion object {
        const val FUNCTION = "social"
        /** Public page behind invite links (server/functions/invite). */
        val INVITE_BASE = BuildConfig.OPENWATCH_WORKER_URL + "/?u="
    }
}
