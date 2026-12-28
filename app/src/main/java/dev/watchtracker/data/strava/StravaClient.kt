package dev.watchtracker.data.strava

import android.content.Context
import android.net.Uri
import dev.watchtracker.BuildConfig
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.domain.workout.HrPoint
import dev.watchtracker.domain.workout.Polyline
import dev.watchtracker.domain.workout.RoutePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.Instant

class StravaException(message: String) : Exception(message)

/**
 * Strava sign-in (OAuth 2 in a Custom Tab), token refresh and activity reads. Tokens are kept in
 * the Android Keystore-encrypted [TokenVault].
 */
class StravaClient(context: Context, preview: Boolean = false) {
    private val app = context.applicationContext
    private val cloud = if (preview) null else dev.watchtracker.data.cloud.Cloud.get(app)
    private val owner = cloud?.connectorScope?.value
    private val current get() = owner != null && owner === cloud?.connectorScope?.value
    // The old unpartitioned vault has no trustworthy owner. Leave it private and require a fresh OAuth grant.
    private val vault by lazy { TokenVault(app, "strava_tokens_${checkNotNull(owner).partition}") }
    private val refreshLock = Mutex()

    /** True when the app was built with Strava API credentials (local.properties). */
    val hasCredentials: Boolean get() = BuildConfig.STRAVA_CLIENT_ID.isNotBlank() && BuildConfig.STRAVA_CLIENT_SECRET.isNotBlank()

    val isConnected: Boolean get() = current && hasCredentials && vault.get(KEY_REFRESH) != null

    val athleteName: String? get() = if (current) vault.get(KEY_ATHLETE) else null

    /** The page to open in a Custom Tab to start signing in. */
    fun authorizeUri(): Uri {
        check(current)
        val nonce = java.util.UUID.randomUUID().toString()
        vault.put("pending_state", nonce)
        return Uri.parse("https://www.strava.com/oauth/mobile/authorize").buildUpon()
        .appendQueryParameter("state", nonce)
        .appendQueryParameter("client_id", BuildConfig.STRAVA_CLIENT_ID)
        .appendQueryParameter("redirect_uri", REDIRECT_URI)
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("approval_prompt", "auto")
        .appendQueryParameter("scope", "read,activity:read_all")
        .build()
    }

    /** Finishes sign-in with the code from the redirect. */
    suspend fun exchangeCode(code: String, state: String?) = withContext(Dispatchers.IO) {
        if (!current || state.isNullOrBlank() || state != vault.get("pending_state")) {
            throw StravaException("Please start Strava sign-in again.")
        }
        vault.put("pending_state", null)
        val json = post("https://www.strava.com/oauth/token", mapOf(
            "client_id" to BuildConfig.STRAVA_CLIENT_ID,
            "client_secret" to BuildConfig.STRAVA_CLIENT_SECRET,
            "code" to code,
            "grant_type" to "authorization_code",
        ))
        if (!current) throw StravaException("Please start Strava sign-in again.")
        saveTokens(json)
        json.optJSONObject("athlete")?.let { a ->
            vault.put(KEY_ATHLETE, listOf(a.optString("firstname"), a.optString("lastname")).filter { it.isNotBlank() }.joinToString(" "))
        }
    }

    fun disconnect() { if (current) vault.clear() }

    private fun saveTokens(json: JSONObject) {
        vault.put(KEY_ACCESS, json.getString("access_token"))
        vault.put(KEY_REFRESH, json.getString("refresh_token"))
        vault.put(KEY_EXPIRES, json.getLong("expires_at").toString())
    }

    /** A valid access token, refreshing it a minute before it expires. */
    private suspend fun accessToken(): String = refreshLock.withLock {
        check(current)
        val access = vault.get(KEY_ACCESS)
        val expires = vault.get(KEY_EXPIRES)?.toLongOrNull() ?: 0
        if (access != null && Instant.now().epochSecond < expires - 60) return@withLock access
        val refresh = vault.get(KEY_REFRESH) ?: throw StravaException("Not connected to Strava.")
        val json = post("https://www.strava.com/oauth/token", mapOf(
            "client_id" to BuildConfig.STRAVA_CLIENT_ID,
            "client_secret" to BuildConfig.STRAVA_CLIENT_SECRET,
            "refresh_token" to refresh,
            "grant_type" to "refresh_token",
        ))
        saveTokens(json)
        json.getString("access_token")
    }

    /** Activities from the last [days] days, with routes from the summary polyline. */
    suspend fun activities(days: Long): List<CardioSession> = withContext(Dispatchers.IO) {
        val after = Instant.now().minus(Duration.ofDays(days)).epochSecond
        val out = mutableListOf<CardioSession>()
        var page = 1
        while (page <= 5) {
            val array = JSONArray(get("https://www.strava.com/api/v3/athlete/activities?per_page=100&page=$page&after=$after"))
            if (array.length() == 0) break
            for (i in 0 until array.length()) out += fromSummary(array.getJSONObject(i))
            if (array.length() < 100) break
            page++
        }
        out
    }

    /** Full-resolution route and heart rate for one activity (time-stamped points). */
    suspend fun detail(session: CardioSession): CardioSession = withContext(Dispatchers.IO) {
        val id = session.id.removePrefix("strava:")
        val json = JSONObject(get("https://www.strava.com/api/v3/activities/$id/streams?keys=time,latlng,altitude,heartrate&key_by_type=true"))
        val time = json.optJSONObject("time")?.optJSONArray("data")
        val latlng = json.optJSONObject("latlng")?.optJSONArray("data")
        val alt = json.optJSONObject("altitude")?.optJSONArray("data")
        val hr = json.optJSONObject("heartrate")?.optJSONArray("data")
        if (time == null) return@withContext session
        val route = if (latlng != null) {
            (0 until latlng.length()).map { i ->
                val p = latlng.getJSONArray(i)
                RoutePoint(session.start.plusSeconds(time.optLong(i)), p.getDouble(0), p.getDouble(1), alt?.optDouble(i)?.takeIf { !it.isNaN() })
            }
        } else {
            session.route
        }
        val heart = if (hr != null) (0 until hr.length()).map { i -> HrPoint(session.start.plusSeconds(time.optLong(i)), hr.optInt(i)) } else session.heartRate
        session.copy(route = route, heartRate = heart)
    }

    private fun fromSummary(a: JSONObject): CardioSession {
        val start = Instant.parse(a.getString("start_date"))
        val end = start.plusSeconds(a.optLong("elapsed_time"))
        val polyline = a.optJSONObject("map")?.optString("summary_polyline").orEmpty()
        val points = if (polyline.isBlank()) emptyList() else Polyline.decode(polyline)
        // The summary polyline has no timestamps; spread points evenly until the full streams load.
        val span = Duration.between(start, end).toMillis()
        val route = points.mapIndexed { i, (lat, lon) ->
            RoutePoint(start.plusMillis(if (points.size > 1) span * i / (points.size - 1) else 0), lat, lon, null)
        }
        val type = typeOf(a.optString("sport_type").ifBlank { a.optString("type") })
        return CardioSession(
            id = "strava:${a.getLong("id")}",
            source = CardioSource.STRAVA,
            type = type,
            title = a.optString("name").ifBlank { type.label },
            start = start,
            end = end,
            distanceM = a.optDouble("distance").takeIf { !it.isNaN() && it > 0 },
            elevationGainM = a.optDouble("total_elevation_gain").takeIf { !it.isNaN() },
            route = route,
            heartRate = emptyList(),
            calories = a.optDouble("calories").takeIf { !it.isNaN() },
        )
    }

    private suspend fun get(url: String): String {
        val token = accessToken()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
        }
        return read(conn)
    }

    private fun post(url: String, form: Map<String, String>): JSONObject {
        val body = form.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            outputStream.use { it.write(body.toByteArray()) }
        }
        return JSONObject(read(conn))
    }

    private fun read(conn: HttpURLConnection): String {
        val code = conn.responseCode
        if (code in 200..299) return conn.inputStream.bufferedReader().readText()
        val message = runCatching { JSONObject(conn.errorStream.bufferedReader().readText()).optString("message") }.getOrNull()
        if (code == 401) vault.put(KEY_ACCESS, null)
        throw StravaException(
            when (code) {
                401 -> "Strava sign-in expired. Connect again."
                429 -> "Strava rate limit reached. Try again later."
                else -> message?.takeIf { it.isNotBlank() } ?: "Strava error ($code)."
            },
        )
    }

    companion object {
        /** Must match the Authorization Callback Domain "localhost" in the Strava API settings. */
        const val REDIRECT_URI = "openwatch://localhost/strava"

        private const val KEY_ACCESS = "access"
        private const val KEY_REFRESH = "refresh"
        private const val KEY_EXPIRES = "expires"
        private const val KEY_ATHLETE = "athlete"

        fun typeOf(sport: String): CardioType = when {
            sport.contains("Run", ignoreCase = true) -> CardioType.RUN
            sport.contains("Walk", ignoreCase = true) -> CardioType.WALK
            sport.contains("Hike", ignoreCase = true) -> CardioType.HIKE
            sport.contains("Ride", ignoreCase = true) || sport.contains("Cycl", ignoreCase = true) -> CardioType.RIDE
            sport.contains("Swim", ignoreCase = true) -> CardioType.SWIM
            sport.contains("Row", ignoreCase = true) -> CardioType.ROW
            else -> CardioType.OTHER
        }
    }
}
