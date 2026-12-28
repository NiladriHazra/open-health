package dev.watchtracker.data.auth

import org.json.JSONObject
import java.time.Instant
import java.util.Base64

/** Who is signed in. Kept on the phone; the ID token itself is never stored. */
data class GoogleAccount(
    /** Google's stable user ID (the token's `sub`); emails can change, this can't. */
    val sub: String,
    val email: String,
    val displayName: String? = null,
    val givenName: String? = null,
    val photoUrl: String? = null,
    val signedInAt: Instant = Instant.now(),
) {
    /** First name for greetings: given name, else the first word of the display name. */
    val firstName: String?
        get() = givenName?.trim()?.takeIf { it.isNotEmpty() }
            ?: displayName?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
}

/** A finished sign-in: the account plus the short-lived ID token for the server exchange. */
class GoogleSignIn(val account: GoogleAccount, val idToken: String)

/**
 * The readable part of a Google ID token. This only decodes the payload; it does not check the
 * signature, so it is for display and sanity checks. The server verifies the token for real.
 */
data class IdTokenClaims(
    val sub: String,
    val email: String?,
    val emailVerified: Boolean,
    val name: String?,
    val givenName: String?,
    val picture: String?,
    val audience: String?,
    val nonce: String?,
    val expiresAt: Instant?,
) {
    companion object {
        /** Null when [token] isn't a three-part JWT with a JSON payload and a subject. */
        fun parse(token: String): IdTokenClaims? = runCatching {
            val parts = token.split('.')
            if (parts.size != 3) return null
            val json = JSONObject(String(Base64.getUrlDecoder().decode(parts[1].padBase64()), Charsets.UTF_8))
            val sub = json.optString("sub").takeIf { it.isNotBlank() } ?: return null
            IdTokenClaims(
                sub = sub,
                email = json.text("email"),
                emailVerified = json.optBoolean("email_verified", false),
                name = json.text("name"),
                givenName = json.text("given_name"),
                picture = json.text("picture"),
                // `aud` may be a string or an array; the first entry is ours.
                audience = json.optJSONArray("aud")?.optString(0) ?: json.text("aud"),
                nonce = json.text("nonce"),
                expiresAt = json.optLong("exp", 0L).takeIf { it > 0 }?.let(Instant::ofEpochSecond),
            )
        }.getOrNull()

        private fun String.padBase64(): String = trimEnd('=').let { it + "=".repeat((4 - it.length % 4) % 4) }

        private fun JSONObject.text(key: String): String? =
            if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
    }
}
