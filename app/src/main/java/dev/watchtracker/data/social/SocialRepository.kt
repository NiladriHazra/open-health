package dev.watchtracker.data.social

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.ContactHash
import dev.watchtracker.domain.social.FoundPerson
import dev.watchtracker.domain.social.Me
import dev.watchtracker.domain.social.RelationState
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import dev.watchtracker.domain.social.SocialOverview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/** What the Friends screen draws from. [overview] is the last server answer (cached across launches). */
data class SocialState(
    val overview: SocialOverview? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val refreshedAt: Instant? = null,
    /** The user's own shareable days, unfiltered, for their live row on a leaderboard. */
    val myDays: List<SocialDay> = emptyList(),
)

/**
 * Friends, one place for the whole app: keeps the latest overview, runs every action against the
 * `social` function and refreshes after it. The cache is only ever what the server returned.
 */
class SocialRepository private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(dev.watchtracker.data.cloud.cloudPrefsName("social"), Context.MODE_PRIVATE)
    val api = SocialApi(app)
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshLock = Mutex()

    private val _state = MutableStateFlow(SocialState(overview = cachedOverview()))
    val state: StateFlow<SocialState> = _state.asStateFlow()

    val overview: SocialOverview? get() = _state.value.overview

    /** A username from an invite link, waiting for the Friends screen to offer adding them. */
    val pendingUsername = MutableStateFlow<String?>(null)

    private fun cachedOverview(): SocialOverview? =
        prefs.getString(KEY_OVERVIEW, null)?.let { runCatching { SocialJson.overview(JSONObject(it)) }.getOrNull() }

    suspend fun refresh(): Result<SocialOverview> = refreshLock.withLock {
        _state.update { it.copy(loading = true) }
        runCatching {
            val json = api.overviewJson()
            val overview = SocialJson.overview(json)
            prefs.edit { putString(KEY_OVERVIEW, json.toString()) }
            _state.update { it.copy(overview = overview, loading = false, error = null, refreshedAt = Instant.now()) }
            if (overview.me != null) SocialWorker.schedule(app) else SocialWorker.cancel(app)
            overview
        }.onFailure { e ->
            _state.update { it.copy(loading = false, error = e.message ?: "Friends are not reachable right now.") }
        }
    }

    fun refreshAsync() {
        scope.launch { refresh() }
    }

    /** Runs [block] against the server, then refreshes so the screen shows the result. */
    private suspend fun <T> act(refreshAfter: Boolean = true, block: suspend SocialApi.() -> T): Result<T> {
        val result = runCatching { api.block() }
        if (refreshAfter) refresh()
        result.exceptionOrNull()?.let { e -> _state.update { it.copy(error = e.message) } }
        return result
    }

    fun clearError() = _state.update { it.copy(error = null) }

    internal fun setMyDays(days: List<SocialDay>) = _state.update { it.copy(myDays = days) }

    // ---- Account --------------------------------------------------------------------------------

    suspend fun check(username: String) = runCatching { api.check(username) }
    suspend fun claim(username: String, name: String, color: String): Result<Me> = act { claim(username, name, color) }
    suspend fun updateProfile(name: String? = null, color: String? = null) = act {
        settings { name?.let { put("name", it) }; color?.let { put("color", it) } }
    }
    suspend fun setPaused(paused: Boolean) = act { settings { put("paused", paused) } }
    suspend fun setDiscoverEmail(on: Boolean) = act { settings { put("discoverEmail", on) } }
    suspend fun setPhone(phone: String?) = act { settings { put("phone", phone ?: JSONObject.NULL) } }
    suspend fun setDefaults(categories: Set<ShareCategory>) = act { settings { put("defaults", SocialJson.categoriesJson(categories)) } }

    /** Removes the user's friends profile and everything shared; the Google account stays. */
    suspend fun leave(): Result<Unit> = act { leave() }.onSuccess { forget() }

    /** Signed out of the app: drop the cache and stop background checks. Nothing on the server changes. */
    fun forget() {
        SocialSync.clearReadings(app)
        prefs.edit { clear() }
        SocialWorker.cancel(app)
        _state.value = SocialState()
    }

    // ---- Finding people -------------------------------------------------------------------------

    suspend fun find(username: String): Result<FoundPerson?> = runCatching { api.find(username) }

    /** Hashes [emails] and [phones] on the phone and asks which belong to OpenWatch users. */
    suspend fun matchContacts(emails: Collection<String>, phones: Collection<String>): Result<List<FoundPerson>> = runCatching {
        val salt = api.salt()
        val hashes = ContactHash.hashAll(salt, emails, phones)
        if (hashes.isEmpty()) emptyList() else hashes.chunked(1000).flatMap { api.match(it) }.distinctBy { it.person.userId }
    }

    // ---- Friendship -----------------------------------------------------------------------------

    suspend fun request(userId: String): Result<RelationState> = act { relation("request", userId) }
    suspend fun respond(userId: String, accept: Boolean) = act { relation("respond", userId, accept) }
    suspend fun remove(userId: String) = act { relation("remove", userId) }
    suspend fun block(userId: String) = act { relation("block", userId) }
    suspend fun unblock(userId: String) = act { relation("unblock", userId) }
    suspend fun share(userId: String, categories: Set<ShareCategory>) = act {
        share(userId, categories)
    }.onSuccess { scope.launch { SocialSync.republish(app) } }

    // ---- Nudges and cheers ----------------------------------------------------------------------

    suspend fun nudge(userId: String, preset: String?, text: String?) = act(refreshAfter = false) { nudge(userId, preset, text) }
    suspend fun cheer(userId: String, preset: String, date: LocalDate) = act { cheer(userId, preset, date) }
    suspend fun markRead(ids: List<String>? = null) = act { markRead(ids) }

    /** Removes nudges from the inbox (all of them when [ids] is null); hidden at once, then confirmed. */
    suspend fun clearNudges(ids: List<String>?): Result<Unit> {
        _state.update { s -> s.copy(overview = s.overview?.let { o -> o.copy(nudges = if (ids == null) emptyList() else o.nudges.filterNot { it.id in ids }) }) }
        return act { clear(ids) }
    }

    // ---- Challenges -----------------------------------------------------------------------------

    suspend fun createChallenge(metric: ChallengeMetric, days: Int, startTomorrow: Boolean, invite: List<String>, title: String?) =
        act { createChallenge(metric, days, startTomorrow, invite, title) }.onSuccess { scope.launch { SocialSync.republish(app) } }

    suspend fun respondChallenge(id: String, accept: Boolean) =
        act { respondChallenge(id, accept) }.onSuccess { if (accept) scope.launch { SocialSync.republish(app) } }

    suspend fun leaveChallenge(id: String) = act { leaveChallenge(id) }

    // ---- Background check bookkeeping -----------------------------------------------------------

    internal var inboxSince: String?
        get() = prefs.getString(KEY_SINCE, null)
        set(value) = prefs.edit { putString(KEY_SINCE, value) }

    /** IDs already notified, so a nudge never pops twice. */
    internal fun notified(id: String): Boolean {
        val seen = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
        if (id in seen) return true
        prefs.edit { putStringSet(KEY_NOTIFIED, (seen.toList().takeLast(80) + id).toSet()) }
        return false
    }

    internal var lastPublish: Pair<Long, Int>
        get() = prefs.getLong(KEY_PUBLISHED_AT, 0L) to prefs.getInt(KEY_PUBLISHED_HASH, 0)
        set(value) = prefs.edit { putLong(KEY_PUBLISHED_AT, value.first); putInt(KEY_PUBLISHED_HASH, value.second) }

    companion object {
        private const val KEY_OVERVIEW = "overview"
        private const val KEY_SINCE = "inbox_since"
        private const val KEY_NOTIFIED = "notified"
        private const val KEY_PUBLISHED_AT = "published_at"
        private const val KEY_PUBLISHED_HASH = "published_hash"

        @Volatile private var instance: SocialRepository? = null

        fun get(context: Context): SocialRepository =
            instance ?: synchronized(this) { instance ?: SocialRepository(context).also { instance = it } }
    }
}
