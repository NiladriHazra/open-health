package dev.watchtracker.data.cloud

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.BuildConfig
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.social.SocialRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import java.util.UUID
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.CookieHandler
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Private, per-backend session storage. Google ID tokens are never persisted. */
interface SessionStore {
    var session: String?
    // Local cache partition only. Never sent to the Worker or used as an identity.
    val connectorPartition: String? get() = null
}

internal class ConnectorScope internal constructor(val partition: String, val signedIn: Boolean)

internal enum class SessionCheck { Verified, SignInRequired, NetworkError, Unavailable }

internal const val WEATHER_PREFERENCE = "weather_selection_v1"

private class PrefsSessionStore(context: Context) : SessionStore {
    private val prefs = context.applicationContext.getSharedPreferences(cloudPrefsName("cloud"), Context.MODE_PRIVATE)
    override var session: String?
        get() = prefs.getString("session", null)
        set(value) = prefs.edit {
            if (value == null) remove("session") else putString("session", value)
            putString("connector_partition", UUID.randomUUID().toString())
            // Changing or revoking the grant removes the optional forecast and its coarse place atomically.
            remove(WEATHER_PREFERENCE)
        }
    override val connectorPartition: String
        get() = prefs.getString("connector_partition", null) ?: UUID.randomUUID().toString().also {
            prefs.edit { putString("connector_partition", it) }
        }
}

class CloudException(val status: Int, val type: String, message: String) : Exception(message)

/** Status and payload from a Worker handler. */
data class Execution(val status: Int, val body: String)

/** Never reuse a previous backend's account or session on upgrade. */
internal fun cloudPrefsName(name: String): String = "${name}_${URL(BuildConfig.OPENWATCH_WORKER_URL).host}"

private val workerToken = Regex("ow_[a-f0-9]{64}")

/** Only the pinned OpenWatch Worker receives Google credentials or session tokens. */
class Cloud internal constructor(
    private val sessions: SessionStore,
    private val onSessionExpired: () -> Unit = {},
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val sessionLock = Mutex()
    @Volatile private var userId: String? = null

    private fun newConnectorScope() = ConnectorScope(
        sessions.connectorPartition ?: UUID.randomUUID().toString(), workerBearer() != null,
    )
    private val _connectorScope = MutableStateFlow(newConnectorScope())
    internal val connectorScope = _connectorScope.asStateFlow()

    private fun replaceSession(token: String?) {
        sessions.session = token
        _connectorScope.value = newConnectorScope()
    }

    internal suspend fun connectorRequest(scope: ConnectorScope, body: JSONObject): JSONObject =
        scopedRequest(scope, "POST", "/connectors", body)

    internal suspend fun submitSupportReport(scope: ConnectorScope, report: SupportRequest): SupportReceipt {
        val body = withContext(Dispatchers.Default) { report.payload() }
        val response = scopedRequest(scope, "POST", "/support/reports", body, expectedStatus = 200)
        return report.receipt(response) ?: throw CloudException(502, "missing_receipt", "Report not confirmed.")
    }

    internal suspend fun weatherRequest(scope: ConnectorScope, place: dev.watchtracker.data.weather.WeatherPlace): JSONObject =
        scopedRequest(scope, "POST", "/weather", place.request(), expectedStatus = 200)

    /** Serialize the local preference edit with sign-out. Never hold this lock during a weather lookup. */
    internal suspend fun updateWeatherPreference(scope: ConnectorScope, update: () -> Unit) = sessionLock.withLock {
        if (scope !== connectorScope.value || !scope.signedIn) throw signInRequired()
        update()
    }

    /** A user-initiated check must reach the Worker, even if ensureUser has a cached ID. */
    internal suspend fun checkSession(scope: ConnectorScope): SessionCheck = try {
        requireUserId(scopedRequest(scope, "GET", "/account", null))
        SessionCheck.Verified
    } catch (e: CloudException) {
        if (e.status == 401) SessionCheck.SignInRequired else SessionCheck.Unavailable
    } catch (_: IOException) {
        SessionCheck.NetworkError
    }

    /** Do not hold the session lock while a request runs. Never retry under a different account. */
    private suspend fun scopedRequest(
        scope: ConnectorScope, method: String, path: String, body: JSONObject?, expectedStatus: Int? = null,
    ): JSONObject {
        val token = sessionLock.withLock {
            if (scope !== connectorScope.value || !scope.signedIn) throw signInRequired()
            requireWorkerToken()
        }
        val result = try {
            send(method, path, body, token, expectedStatus)
        } catch (e: CloudException) {
            if (e.status != 401) throw e
            expireBearer(token)
            throw signInRequired()
        }
        if (scope !== connectorScope.value || workerBearer() != token) throw signInRequired()
        return result
    }

    suspend fun ensureUser(): String = sessionLock.withLock {
        requireWorkerToken()
        userId ?: workerAccountLocked().getString("\$id")
    }

    suspend fun account(): JSONObject = sessionLock.withLock { workerAccountLocked() }

    private fun signInRequired() = CloudException(401, "sign_in", "Sign in with Google to sync.")

    internal fun workerBearer(): String? = sessions.session?.takeIf(workerToken::matches)

    // A delayed AI response must never sign out the next account.
    internal suspend fun expireBearer(token: String) = sessionLock.withLock {
        if (workerBearer() == token) clearSession()
    }

    private fun clearSession() {
        replaceSession(null)
        userId = null
        onSessionExpired()
    }

    private fun requireWorkerToken(): String = workerBearer() ?: throw signInRequired()

    private fun requireUserId(user: JSONObject): String =
        (user.opt("\$id") as? String)?.takeIf { it.isNotBlank() }
            ?: throw CloudException(502, "invalid_response", "Missing account details.")

    private suspend fun workerAccountLocked(): JSONObject {
        val user = authenticatedWorkerRequest("GET", "/account")
        userId = requireUserId(user)
        return user
    }

    internal suspend fun signInWorker(idToken: String): JSONObject = sessionLock.withLock {
        if (idToken.isBlank()) throw signInRequired()
        val result = send("POST", "/session/google", JSONObject().put("idToken", idToken), null)
        val token = (result.opt("token") as? String)?.takeIf(workerToken::matches)
            ?: throw CloudException(502, "invalid_response", "Invalid sign-in response.")
        val user = result.optJSONObject("user")
            ?: throw CloudException(502, "invalid_response", "Missing account details.")
        val id = requireUserId(user)
        replaceSession(token)
        userId = id
        user
    }

    suspend fun deleteAccount(idToken: String) = sessionLock.withLock {
        if (idToken.isBlank()) throw signInRequired()
        val reply = authenticatedWorkerRequest("POST", "/account/delete",
            JSONObject().put("confirm", "delete").put("idToken", idToken))
        if (reply.opt("deleted") != true) {
            throw CloudException(502, "invalid_response", "Deletion wasn’t confirmed.")
        }
        clearSession()
    }

    suspend fun signOut() {
        val token = sessionLock.withLock {
            val current = workerBearer()
            replaceSession(null)
            userId = null
            current
        }
        // A slow or failed revocation must never restore this token or clear a newer session.
        if (token != null) send("DELETE", "/session", null, token)
    }

    suspend fun upsertRow(table: String, rowId: String, data: Map<String, Any?>): JSONObject {
        val result = dataRequest(
            "PUT",
            "/tablesdb/$DATABASE/tables/${enc(table)}/rows/${enc(rowId)}",
            JSONObject().put("data", JSONObject(data.filterValues { it != null }.mapValues { (_, v) -> if (v is Collection<*>) JSONArray(v) else v })),
        )
        if (result.opt("\$id") != rowId) {
            throw CloudException(502, "invalid_response", "The server did not confirm the row.")
        }
        return result
    }

    /** Runs a function synchronously as the current user. */
    suspend fun execute(functionId: String, body: JSONObject): Execution {
        if (functionId != "social" && functionId != ATOM_CHAT) {
            throw CloudException(400, "unsupported", "Unknown cloud service.")
        }
        val path = "/functions/${enc(functionId)}/executions"
        val payload = JSONObject()
            .put("body", body.toString())
            .put("async", false)
        val res = dataRequest("POST", path, payload)
        if (res.optInt("responseStatusCode") !in 100..599 || res.opt("responseBody") !is String) {
            throw CloudException(502, "invalid_response", "Invalid function response.")
        }
        return Execution(res.optInt("responseStatusCode"), res.optString("responseBody"))
    }

    private suspend fun dataRequest(method: String, path: String, body: JSONObject): JSONObject =
        sessionLock.withLock { authenticatedWorkerRequest(method, path, body) }

    /** Caller holds sessionLock, so a late 401 cannot clear a newer account's token. */
    private suspend fun authenticatedWorkerRequest(method: String, path: String, body: JSONObject? = null): JSONObject {
        val token = requireWorkerToken()
        try {
            return send(method, path, body, token)
        } catch (e: CloudException) {
            if (e.status != 401) throw e
            clearSession()
            throw signInRequired()
        }
    }

    private suspend fun send(
        method: String, path: String, body: JSONObject?, bearer: String?, expectedStatus: Int? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        // HttpURLConnection can attach ambient cookies via a process-wide cookie handler.
        if (CookieHandler.getDefault() != null) {
            throw CloudException(0, "cookie_handler", "Cannot safely send this request.")
        }
        val conn = open(URL(BuildConfig.OPENWATCH_WORKER_URL + path))
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "application/json")
            if (bearer != null) {
                conn.setRequestProperty("Authorization", "Bearer $bearer")
            }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val status = conn.responseCode
            if (status in 200..299 && expectedStatus != null && status != expectedStatus) {
                throw CloudException(502, "unexpected_status", "Unexpected response.")
            }
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val error = runCatching { JSONObject(text) }.getOrNull()
                throw CloudException(status, error?.optString("type").orEmpty(), error?.optString("message", "HTTP $status") ?: "HTTP $status")
            }
            runCatching { JSONObject(text) }.getOrElse {
                throw CloudException(502, "invalid_response", "Invalid cloud response.")
            }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DATABASE = "openwatch"
        const val ATOM_CHAT = "atom-chat"

        @Volatile private var instance: Cloud? = null

        fun get(context: Context): Cloud = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: Cloud(PrefsSessionStore(app), onSessionExpired = {
                dev.watchtracker.data.SettingsStore(app).atomServerMemory = false
                AccountStore(app).clear()
                SocialRepository.get(app).forget()
            }).also { instance = it }
        }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}
