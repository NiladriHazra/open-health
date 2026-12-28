package dev.watchtracker.data.cloud

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID

/** Opt-in smoke test for a deployed Worker. It sends no real credentials or health records. */
class CloudLiveTest {
    @Test
    fun workerRejectsUnknownSessionsAndInvalidLogin() {
        assumeTrue(System.getenv("OPENWATCH_LIVE") == "1")
        val sessions = object : SessionStore { override var session: String? = null }
        val cloud = Cloud(sessions)
        val loginError = assertThrows(CloudException::class.java) {
            runBlocking { cloud.signInWorker("invalid-token") }
        }
        assertEquals(401, loginError.status)
        assertNull(sessions.session)
        fun expectUnauthorized(block: suspend () -> Unit) {
            sessions.session = "ow_" + UUID.randomUUID().toString().replace("-", "").repeat(2)
            val error = assertThrows(CloudException::class.java) { runBlocking { block() } }
            assertEquals(401, error.status)
            assertNull(sessions.session)
        }
        expectUnauthorized { cloud.account() }
        expectUnauthorized { cloud.execute("social", JSONObject()) }
        expectUnauthorized { cloud.execute(Cloud.ATOM_CHAT, JSONObject()) }
        expectUnauthorized { cloud.upsertRow("profiles", "invalid", emptyMap()) }
    }
}
