package dev.watchtracker.data.cloud

import dev.watchtracker.BuildConfig
import dev.watchtracker.data.social.SocialApi
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class WorkerRoutingTest {
    private val origin = BuildConfig.OPENWATCH_WORKER_URL
    private val sessions = object : SessionStore { override var session: String? = "first" }
    private val requests = mutableListOf<Stub>()
    private var expired = false
    private val execution = """{"responseStatusCode":201,"responseBody":"done"}"""
    private val row = JSONObject().put("\$id", "row").toString()

    private class Stub(url: URL, val code: Int, val reply: String, val cookie: String?) : HttpURLConnection(url) {
        val payload = ByteArrayOutputStream()
        override fun getOutputStream() = payload
        override fun getInputStream() = ByteArrayInputStream(reply.toByteArray())
        override fun getErrorStream() = inputStream
        override fun getResponseCode() = code
        override fun getHeaderFields() = cookie?.let { mapOf("Set-Cookie" to listOf("a_session_test=$it; Secure")) }.orEmpty()
        override fun getHeaderField(name: String?) = null
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }

    private fun client(response: (URL) -> Stub) =
        Cloud(sessions, onSessionExpired = { expired = true }) { url -> response(url).also { requests.add(it) } }

    private suspend fun Cloud.writeRow() =
        upsertRow("days", "row", mapOf("steps" to 12, "absent" to null))

    @Test fun staleAiExpiryCannotSignOutAnotherSession() = runBlocking {
        val cloud = client { error("no network") }
        val current = "ow_" + "a".repeat(64)
        sessions.session = current
        cloud.expireBearer("ow_" + "b".repeat(64))
        assertFalse(expired)
        assertEquals(current, cloud.workerBearer())
        cloud.expireBearer(current)
        assertEquals(true, expired)
        assertNull(cloud.workerBearer())
    }

    @Test fun apiAndInvitesUseThePinnedWorkerOrigin() {
        assertEquals("https", URL(origin).protocol)
        assertEquals("$origin/?u=", SocialApi.INVITE_BASE)
    }

    @Test fun invalidGoogleCredentialsDoNotPublishASession() = runBlocking {
        sessions.session = null
        val cloud = client { Stub(it, 401, """{"type":"invalid_token"}""", null) }
        val error = CloudAccountBackend(cloud).exchange("bad").exceptionOrNull() as CloudException
        assertEquals("invalid_token", error.type)
        assertEquals(401, error.status)
        assertNull(cloud.workerBearer())
        assertEquals("$origin/session/google", requests.single().url.toString())
    }

    private val token = "ow_" + "a".repeat(64)
    private val user = JSONObject().put("\$id", "worker-user").put("email", "test@example.invalid").put("name", "Sample")

    @Test fun sessionCheckReadsTheWorkerEvenWithACachedUserAndSendsNoBody() = runBlocking {
        sessions.session = token
        val cloud = client { Stub(it, 200, user.toString(), null) }
        assertEquals("worker-user", cloud.ensureUser())
        assertEquals(SessionCheck.Verified, cloud.checkSession(cloud.connectorScope.value))
        assertEquals(2, requests.size)
        val check = requests.last()
        assertEquals("GET", check.requestMethod)
        assertEquals("$origin/account", check.url.toString())
        assertEquals("Bearer $token", check.getRequestProperty("Authorization"))
        assertEquals(0, check.payload.size())
    }

    @Test fun supportRetriesExactlyTheReviewedPayloadUnderOneAccount() = runBlocking {
        sessions.session = token
        val id = "5d20b6a6-0f08-41e3-af6c-56100e97a333"
        val receipt = """{"status":"received","receivedAt":"2026-12-21T11:02:03.000Z","reportId":"$id"}"""
        val cloud = client { Stub(it, if (requests.isEmpty()) 503 else 200, receipt, null) }
        val scope = cloud.connectorScope.value
        val report = SupportRequest(id, "template", "A row was repeated.\nThe editor is open.", null, null)
        assertEquals(503, (runCatching { cloud.submitSupportReport(scope, report) }.exceptionOrNull() as CloudException).status)
        val saved = cloud.submitSupportReport(scope, report)
        assertEquals(id, saved.reportId)
        assertEquals("2026-12-21T11:02:03Z", saved.receivedAt.toString())
        assertEquals(2, requests.size)
        assertEquals(requests[0].payload.toString(), requests[1].payload.toString())
        val request = requests.last()
        assertEquals("POST", request.requestMethod)
        assertEquals("$origin/support/reports", request.url.toString())
        assertEquals("Bearer $token", request.getRequestProperty("Authorization"))
        assertEquals("application/json", request.getRequestProperty("Content-Type"))
        assertFalse(request.instanceFollowRedirects)
        val payload = JSONObject(request.payload.toString())
        assertEquals(setOf("type", "description", "reportId"), payload.keys().asSequence().toSet())
        assertEquals("template", payload.getString("type"))
        assertEquals("A row was repeated.\nThe editor is open.", payload.getString("description"))
    }

    @Test fun supportNeedsHttp200AndAMatchingReceipt() = runBlocking {
        sessions.session = token
        val id = "5d20b6a6-0f08-41e3-af6c-56100e97a333"
        val reply = """{"status":"received","receivedAt":"2026-12-21T11:02:03Z","reportId":"$id"}"""
        val report = SupportRequest(id, "bug", "Text wraps", null, null)
        for ((code, message) in listOf(
            202 to reply, 200 to "{}", 200 to reply.replace("received\"", "pending\""),
            200 to reply.replace(id, "another-id"), 200 to reply.replace("11:02:03Z", "invalid"),
        )) {
            val cloud = client { Stub(it, code, message, null) }
            val failure = runCatching { cloud.submitSupportReport(cloud.connectorScope.value, report) }.exceptionOrNull()
            assertEquals(502, (failure as CloudException).status)
        }
        assertFalse(expired)
    }

    @Test fun supportNeverSubmitsFromAGuestOrAReplacedSession() = runBlocking {
        val report = SupportRequest("5d20b6a6-0f08-41e3-af6c-56100e97a333", "feature", "Large type", null, null)
        sessions.session = null
        val guest = client { error("Cannot write anonymously") }
        val denied = runCatching { guest.submitSupportReport(guest.connectorScope.value, report) }.exceptionOrNull()
        assertEquals(401, (denied as CloudException).status)
        sessions.session = token
        val cloud = client { error("Cannot write under a new account") }
        val scope = cloud.connectorScope.value
        cloud.expireBearer(token)
        val stale = runCatching { cloud.submitSupportReport(scope, report) }.exceptionOrNull()
        assertEquals(401, (stale as CloudException).status)
        assertEquals(0, requests.size)
    }

    @Test fun offlineOrInvalidChecksNeverConfirmOrExpireASession() = runBlocking {
        sessions.session = token
        val offline = client { throw java.net.UnknownHostException() }
        assertEquals(SessionCheck.NetworkError, offline.checkSession(offline.connectorScope.value))
        for (status in listOf(200, 403, 503)) {
            val cloud = client { Stub(it, status, "{}", null) }
            assertEquals(SessionCheck.Unavailable, cloud.checkSession(cloud.connectorScope.value))
        }
        assertFalse(expired)
        assertEquals(token, sessions.session)
    }

    @Test fun unauthorizedCheckExpiresOnlyItsOwnSession() = runBlocking {
        sessions.session = token
        val cloud = client { Stub(it, 401, "{}", null) }
        val scope = cloud.connectorScope.value
        assertEquals(SessionCheck.SignInRequired, cloud.checkSession(scope))
        assertEquals(true, expired)
        assertNull(sessions.session)
        assertEquals(SessionCheck.SignInRequired, cloud.checkSession(scope))
        assertEquals(1, requests.size)
    }

    @Test fun lateCheckCannotVerifyOrClearAReplacementSession() = runBlocking {
        val replacement = "ow_" + "b".repeat(64)
        for (status in listOf(200, 401)) {
            sessions.session = token
            val cloud = client {
                sessions.session = replacement
                Stub(it, status, user.toString(), null)
            }
            assertEquals(SessionCheck.SignInRequired, cloud.checkSession(cloud.connectorScope.value))
            assertEquals(replacement, sessions.session)
            assertFalse(expired)
        }
    }

    @Test fun deleteRequiresServerAcknowledgement() = runBlocking {
        sessions.session = token
        for ((code, response) in listOf(403 to """{"type":"verification_failed"}""", 200 to """{"deleted":false}""")) {
            val cloud = client { Stub(it, code, response, null) }
            val failure = runCatching { cloud.deleteAccount("fresh") }.exceptionOrNull() as CloudException
            assertEquals(if (code == 403) 403 else 502, failure.status)
            assertEquals(token, cloud.workerBearer())
        }
        val cloud = client { Stub(it, 200, """{"deleted":true}""", null) }
        cloud.deleteAccount("fresh")
        assertNull(cloud.workerBearer())
        val sent = requests.last()
        assertEquals("$origin/account/delete", sent.url.toString())
        val body = JSONObject(sent.payload.toString("UTF-8"))
        assertEquals("delete", body.getString("confirm"))
        assertEquals("fresh", body.getString("idToken"))
    }

    @Test fun originScopedSessionsDoNotShareTheLegacyStore() {
        assertEquals("cloud_${URL(origin).host}", cloudPrefsName("cloud"))
        assertEquals("account_${URL(origin).host}", cloudPrefsName("account"))
    }

    @Test fun nativeLoginAccountDataAndLogoutNeverUseAppwrite() = runBlocking {
        val cloud = client { url ->
            val reply = when (url.path) {
                "/session/google" -> JSONObject().put("token", token).put("user", user).toString()
                "/account" -> user.toString()
                "/session" -> "{}"
                "/tablesdb/openwatch/tables/days/rows/row" -> row
                "/functions/social/executions", "/functions/atom-chat/executions" -> execution
                else -> error("Unexpected route")
            }
            Stub(url, 200, reply, "untrusted")
        }
        val account = CloudAccountBackend(cloud).signInWithGoogle("fixture").getOrThrow()
        assertEquals("worker-user", account.id)
        assertEquals("Sample", account.name)
        assertEquals(token, sessions.session)
        assertEquals(token, cloud.workerBearer())
        assertEquals("worker-user", cloud.ensureUser())
        assertEquals("worker-user", cloud.account().getString("\$id"))
        cloud.writeRow()
        for (function in listOf("social", "atom-chat")) {
            assertEquals(Execution(201, "done"), cloud.execute(function, JSONObject().put("n", 1)))
        }
        cloud.signOut()
        assertNull(sessions.session)
        assertEquals(listOf(
            "$origin/session/google", "$origin/account", "$origin/tablesdb/openwatch/tables/days/rows/row",
            "$origin/functions/social/executions", "$origin/functions/atom-chat/executions", "$origin/session",
        ), requests.map { it.url.toString() })
        assertEquals(listOf("POST", "GET", "PUT", "POST", "POST", "DELETE"), requests.map { it.requestMethod })
        requests.forEach {
            assertFalse(it.instanceFollowRedirects)
            assertNull(it.getRequestProperty("Cookie"))
            assertNull(it.getRequestProperty("X-Appwrite-Project"))
        }
        assertNull(requests.first().getRequestProperty("Authorization"))
        assertEquals("fixture", JSONObject(requests.first().payload.toString("UTF-8")).getString("idToken"))
        requests.drop(1).forEach { assertEquals("Bearer $token", it.getRequestProperty("Authorization")) }
        val write = JSONObject(requests[2].payload.toString("UTF-8"))
        assertEquals(12, write.getJSONObject("data").getInt("steps"))
        assertFalse(write.getJSONObject("data").has("absent"))
        assertFalse(write.has("permissions"))
        val function = JSONObject(requests[3].payload.toString("UTF-8"))
        assertFalse(function.getBoolean("async"))
        assertEquals(1, JSONObject(function.getString("body")).getInt("n"))
    }

    @Test fun guestsAndLegacyCookiesCannotStartAnonymousSessionsOrWrite() {
        val cloud = client { error("Unexpected network call") }
        for (value in listOf(null, "appwrite-cookie", "ow_short", "ow_" + "z".repeat(64))) {
            sessions.session = value
            assertNull(cloud.workerBearer())
            val e = assertThrows(CloudException::class.java) { runBlocking { cloud.ensureUser() } }
            assertEquals("Sign in with Google to sync.", e.message)
            assertThrows(CloudException::class.java) { runBlocking { cloud.writeRow() } }
            assertThrows(CloudException::class.java) { runBlocking { cloud.execute("social", JSONObject()) } }
            assertThrows(CloudException::class.java) { runBlocking { cloud.execute("google-auth", JSONObject()) } }
        }
    }

    @Test fun malformedLoginDoesNotStoreACredential() = runBlocking {
        sessions.session = null
        val cloud = client { Stub(it, 200, JSONObject().put("user", user).put("token", "bad").toString(), "poison") }
        assertFalse(CloudAccountBackend(cloud).exchange("fixture").isSuccess)
        assertEquals(1, requests.size)
        assertNull(sessions.session)
    }

    @Test fun deniedOrUnconfirmedWritesNeverFallBackAndOnlyUnauthorizedClearsSession() {
        for ((status, expected) in listOf(307 to 307, 401 to 401, 403 to 403, 200 to 502)) {
            sessions.session = token
            requests.clear()
            expired = false
            val cloud = client { Stub(it, status, "{}", "untrusted") }
            val failure = assertThrows(CloudException::class.java) { runBlocking { cloud.writeRow() } }
            assertEquals(expected, failure.status)
            assertEquals(if (status == 401) null else token, sessions.session)
            assertEquals(status == 401, expired)
            assertEquals("$origin/tablesdb/openwatch/tables/days/rows/row", requests.single().url.toString())
        }
    }

    @Test fun restoredSessionChecksAccountAndLogoutClearsEvenIfServerUnavailable() {
        sessions.session = token
        val cloud = client { url ->
            if (url.path == "/account") Stub(url, 200, user.toString(), null)
            else Stub(url, 503, "{}", null)
        }
        assertEquals("worker-user", runBlocking { cloud.ensureUser() })
        assertThrows(CloudException::class.java) { runBlocking { cloud.signOut() } }
        assertNull(sessions.session)
        assertThrows(CloudException::class.java) { runBlocking { cloud.ensureUser() } }
        assertEquals(2, requests.size)
    }
}
