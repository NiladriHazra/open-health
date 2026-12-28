package dev.watchtracker.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Base64

class AuthTest {

    private fun jwt(payload: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        return listOf("""{"alg":"RS256"}""", payload, "sig").joinToString(".") { enc.encodeToString(it.toByteArray()) }
    }

    @Test
    fun parsesGoogleClaims() {
        val token = jwt(
            """{"sub":"1234","email":"a@b.com","email_verified":true,"name":"Ada Lovelace","given_name":"Ada",""" +
                """"picture":"https://x/p.png","aud":"client.apps.googleusercontent.com","nonce":"n1","exp":1800000000}""",
        )
        val c = IdTokenClaims.parse(token)!!
        assertEquals("1234", c.sub)
        assertEquals("a@b.com", c.email)
        assertTrue(c.emailVerified)
        assertEquals("Ada", c.givenName)
        assertEquals("client.apps.googleusercontent.com", c.audience)
        assertEquals("n1", c.nonce)
        assertEquals(Instant.ofEpochSecond(1_800_000_000), c.expiresAt)
    }

    @Test
    fun audienceArrayTakesFirst() {
        val c = IdTokenClaims.parse(jwt("""{"sub":"1","aud":["first","second"]}"""))!!
        assertEquals("first", c.audience)
        assertNull(c.email)
        assertFalse(c.emailVerified)
    }

    @Test
    fun rejectsBrokenTokens() {
        assertNull(IdTokenClaims.parse("not-a-token"))
        assertNull(IdTokenClaims.parse("a.b"))
        assertNull(IdTokenClaims.parse(jwt("""{"email":"no-sub@x.com"}""")))
        assertNull(IdTokenClaims.parse("x.%%%.y"))
    }

    @Test
    fun accountRoundTrips() {
        val a = GoogleAccount("42", "a@b.com", "Ada Lovelace", "Ada", "https://x/p.png", Instant.ofEpochMilli(1_700_000_000_000))
        assertEquals(a, AccountCodec.decode(AccountCodec.encode(a)))
        val bare = GoogleAccount("7", "c@d.com", signedInAt = Instant.ofEpochMilli(5))
        assertEquals(bare, AccountCodec.decode(AccountCodec.encode(bare)))
    }

    @Test
    fun brokenAccountJsonIsNull() {
        assertNull(AccountCodec.decode("{"))
        assertNull(AccountCodec.decode("""{"email":"a@b.com"}"""))
    }

    @Test
    fun firstNameFallsBackToDisplayName() {
        assertEquals("Ada", GoogleAccount("1", "e", displayName = "Ada Lovelace").firstName)
        assertEquals("Grace", GoogleAccount("1", "e", displayName = "Ada Lovelace", givenName = "Grace").firstName)
        assertNull(GoogleAccount("1", "e", displayName = "  ").firstName)
    }

    @Test
    fun classifiesPlayServicesMessages() {
        assertTrue(GoogleAuth.classify("[28444] Developer console is not set up correctly.", null) is GoogleAuthError.Misconfigured)
        assertTrue(GoogleAuth.classify("10: ", null) is GoogleAuthError.Misconfigured)
        assertTrue(GoogleAuth.classify("7: Network error", null) is GoogleAuthError.Network)
        assertTrue(GoogleAuth.classify("16: Cancelled by user.", null) is GoogleAuthError.Cancelled)
        assertTrue(GoogleAuth.classify("something else", null) is GoogleAuthError.Unknown)
    }

    @Test
    fun unconfiguredWhenClientIdBlank() {
        assertFalse(GoogleAuth("").isConfigured)
        assertTrue(GoogleAuth("id.apps.googleusercontent.com").isConfigured)
    }
}
