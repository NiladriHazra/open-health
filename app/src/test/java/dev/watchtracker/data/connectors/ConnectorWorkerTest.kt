package dev.watchtracker.data.connectors

import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.CloudException
import dev.watchtracker.data.cloud.SessionStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset

/** No live credentials, providers or network. */
class ConnectorWorkerTest {
    private val token = "ow_" + "a".repeat(64)
    private val sessions = object : SessionStore { override var session: String? = token }
    private val calls = mutableListOf<Stub>()
    private var status = 200
    private var reply = """{"items":[]}"""

    private class Stub(url: URL, private val code: Int, private val reply: String) : HttpURLConnection(url) {
        private val payload = ByteArrayOutputStream()
        val body get() = JSONObject(payload.toString("UTF-8"))
        override fun getOutputStream() = payload
        override fun getInputStream() = ByteArrayInputStream(reply.toByteArray())
        override fun getErrorStream() = inputStream
        override fun getResponseCode() = code
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }

    private fun worker() = Cloud(sessions) { url -> Stub(url, status, reply).also(calls::add) }

    @Test fun requestsAreScopedByBearerAndNeverSendAnIdentityOrTool() = runBlocking {
        val client = ComposioClient(worker())
        reply = """{"items":[{"name":"Strava","slug":"strava","configured":true,"meta":{"tools_count":0}}]}"""
        assertTrue(client.healthToolkits().single().ready)
        reply = """{"items":[{"id":"ca_1","toolkit":{"slug":"strava"},"status":"ACTIVE"}]}"""
        assertEquals("ca_1", client.accounts().single().id)
        reply = """{"redirect_url":"https://connect.composio.dev/link/ln_mock","connected_account_id":"ca_1"}"""
        assertEquals("ca_1", client.link("strava").connectedAccountId)
        reply = """{"id":"ca_2"}"""
        assertEquals("ca_2", client.connectWithKey("mindbody",
            mapOf("generic_id" to "9", "generic_api_key" to "test", "user_id" to "ignored")))
        reply = """{"tool":{"slug":"STRAVA_LIST_ATHLETE_ACTIVITIES","name":"Recent activities"},"data":{"activities":[]}}"""
        assertEquals("Recent activities", client.fetchLatest("strava", "ca_1").first.name)
        reply = """{"ok":true}"""
        client.disconnect("ca_1")
        assertEquals(listOf("catalog", "accounts", "link", "connectKey", "latest", "disconnect"),
            calls.map { it.body.getString("action") })
        calls.forEach {
            assertEquals("/connectors", it.url.path)
            assertEquals("https", it.url.protocol)
            assertEquals("POST", it.requestMethod)
            assertFalse(it.instanceFollowRedirects)
            assertEquals("Bearer $token", it.getRequestProperty("Authorization"))
            assertNull(it.getRequestProperty("x-api-key"))
            assertNull(it.url.query)
            assertFalse(it.body.toString().contains("user_id"))
            assertFalse(it.body.has("tool"))
        }
        assertEquals(2, calls[3].body.getJSONObject("values").length())
        assertEquals(2, calls.last().body.length())
    }

    @Test fun signOutOrReplacementInvalidatesTheOldClient() = runBlocking {
        val cloud = worker()
        val old = ComposioClient(cloud)
        reply = JSONObject().put("token", "ow_" + "b".repeat(64)).put("user", JSONObject().put("\$id", "other")).toString()
        cloud.signInWorker("synthetic")
        assertFalse(old.current)
        assertTrue(runCatching { old.disconnect("ca_1") }.exceptionOrNull() is CloudException)
        val next = ComposioClient(cloud)
        assertNotEquals(old.scope.partition, next.scope.partition)
        reply = "{}"
        cloud.signOut()
        assertFalse(next.current)
        assertFalse(ComposioClient(cloud).signedIn)
        assertTrue(runCatching { ComposioClient(cloud).accounts() }.isFailure)
        assertTrue(calls.none { it.url.path == "/connectors" })
    }

    @Test fun untrustedRedirectsMissingConfirmationsAndDisabledWorkersFailClosed() = runBlocking {
        val client = ComposioClient(worker())
        reply = """{"redirect_url":"https://connect.composio.dev.example.org/link/ln_mock"}"""
        assertTrue(runCatching { client.link("strava") }.isFailure)
        reply = """{"ok":false}"""
        assertTrue(runCatching { client.disconnect("ca_1") }.isFailure)
        status = 503
        reply = """{"type":"connectors_unavailable","message":"private error"}"""
        val error = runCatching { client.accounts() }.exceptionOrNull()!!
        assertFalse(ComposioClient.message(error).contains("private"))
        assertTrue(client.current)
        status = 401
        assertTrue(runCatching { client.accounts() }.isFailure)
        assertNull(sessions.session)
        assertFalse(client.current)
    }

    @Test fun previewRejectsUnsupportedUnitsAndNeverPrintsSentinelsOrRawRecords() {
        val json = """{"records":[{"systemTime":"2026-01-02T12:00:00Z","unit":"mg/dL","value":401},
            {"systemTime":"2026-01-02T13:00:00Z","unit":"unknown","value":888,"secret":"hidden"}]}"""
        val text = connectorPreview("dexcom", json, emptyList(), ZoneOffset.UTC, Instant.parse("2026-01-02T14:00:00Z"))
        assertTrue(text.startsWith("High"))
        assertFalse("401" in text || "888" in text || "hidden" in text)
        val health = """{"activities":[{"startTime":"2026-01-02T12:00:00Z","elapsed_time":1800,"activityName":"Run"}]}"""
        val workouts = ActivityNormalizer.normalize("google_health", health, ZoneOffset.UTC)
        assertTrue(connectorPreview("google_health", health, workouts, ZoneOffset.UTC).contains("Run · 30 min"))
        val exist = """{"results":[{"name":"steps","values":[{"date":"2026-01-02","value":904}]}]}"""
        assertTrue(connectorPreview("exist", exist, emptyList(), ZoneOffset.UTC).contains("904"))
    }

    @Test fun dexcomPreviewUsesTheLatestReadingWithinTheRequestedUtcDay() {
        val now = Instant.parse("2026-01-02T14:00:00Z")
        fun reading(time: String, value: Int) = """{"systemTime":"$time","unit":"mg/dL","value":$value}"""
        fun preview(vararg rows: String) = connectorPreview("dexcom",
            """{"records":[${rows.joinToString()}]}""", emptyList(), ZoneOffset.ofHours(-7), now)
        val stale = reading("2026-01-01T13:59:59Z", 120)
        val future = reading("2026-01-02T14:00:01Z", 130)
        val first = reading("2026-01-01T14:00:00", 95)
        val last = reading("2026-01-02T14:00:00Z", 98)
        assertTrue(preview(stale, future, reading("unknown", 101)).startsWith("No readings"))
        assertTrue(preview(stale, first, future).startsWith("95 mg/dL"))
        assertTrue(preview(future, last, first).startsWith("98 mg/dL"))
    }
}
