package dev.watchtracker.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import dev.watchtracker.BuildConfig
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException

/** Why sign-in didn't finish, with a line that can be shown as is. */
sealed class GoogleAuthError(val userMessage: String, cause: Throwable? = null) : Exception(userMessage, cause) {
    /** The user closed the sheet. Not an error to show. */
    class Cancelled : GoogleAuthError("Sign-in cancelled.")
    class NoAccount : GoogleAuthError("Add a Google account to this phone, then try again.")
    class NotConfigured : GoogleAuthError("Google sign-in isn't set up in this build.")

    /** Usually a client ID or SHA-1 mismatch in Google Cloud Console. */
    class Misconfigured(cause: Throwable?) : GoogleAuthError("Google sign-in isn't set up correctly yet.", cause)
    class Network(cause: Throwable?) : GoogleAuthError("No connection. Check your internet and try again.", cause)
    class Unknown(cause: Throwable?) : GoogleAuthError("Couldn't sign in with Google. Try again.", cause)
}

/**
 * "Continue with Google" through Credential Manager: the system account sheet, no browser.
 * Needs the OAuth Web client ID in local.properties as GOOGLE_WEB_CLIENT_ID, plus an Android
 * OAuth client for this package and signing SHA-1 in the same Google Cloud project.
 */
class GoogleAuth(private val webClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID) {

    val isConfigured: Boolean get() = webClientId.isNotBlank()

    /** Shows the Google account sheet. [context] must be an Activity. */
    suspend fun signIn(context: Context): Result<GoogleSignIn> {
        if (!isConfigured) return Result.failure(GoogleAuthError.NotConfigured())
        val nonce = newNonce()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).setNonce(nonce).build())
            .build()
        return try {
            val credential = CredentialManager.create(context).getCredential(context, request).credential
            if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Result.failure(GoogleAuthError.Unknown(IllegalStateException("Unexpected credential ${credential.type}")))
            }
            toSignIn(GoogleIdTokenCredential.createFrom(credential.data), nonce)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialException) {
            Result.failure(map(e))
        } catch (e: GoogleIdTokenParsingException) {
            Result.failure(GoogleAuthError.Unknown(e))
        }
    }

    /** Forgets the account choice so the next sign-in shows the picker again. */
    suspend fun signOut(context: Context) {
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing to clear is fine.
        }
    }

    private fun toSignIn(google: GoogleIdTokenCredential, nonce: String): Result<GoogleSignIn> {
        val claims = IdTokenClaims.parse(google.idToken)
        if (claims?.nonce != null && claims.nonce != nonce) {
            return Result.failure(GoogleAuthError.Unknown(IllegalStateException("Nonce mismatch")))
        }
        val account = GoogleAccount(
            sub = claims?.sub ?: google.id,
            email = claims?.email ?: google.id,
            displayName = google.displayName ?: claims?.name,
            givenName = google.givenName ?: claims?.givenName,
            photoUrl = google.profilePictureUri?.toString() ?: claims?.picture,
            signedInAt = Instant.now(),
        )
        return Result.success(GoogleSignIn(account, google.idToken))
    }

    private fun map(e: GetCredentialException): GoogleAuthError = when (e) {
        is GetCredentialCancellationException -> GoogleAuthError.Cancelled()
        is NoCredentialException -> GoogleAuthError.NoAccount()
        is GetCredentialProviderConfigurationException -> GoogleAuthError.Misconfigured(e)
        is GetCredentialInterruptedException -> GoogleAuthError.Network(e)
        else -> classify(e.errorMessage?.toString().orEmpty(), e)
    }

    private fun newNonce(): String = ByteArray(24)
        .also(SecureRandom()::nextBytes)
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    internal companion object {
        /** Play services reports setup and network problems only as text inside an unknown error. */
        fun classify(message: String, cause: Throwable?): GoogleAuthError {
            val m = message.lowercase()
            return when {
                "28444" in m || "developer console" in m || "not set up correctly" in m || m.startsWith("10:") ->
                    GoogleAuthError.Misconfigured(cause)
                "network" in m || m.startsWith("7:") || "timeout" in m -> GoogleAuthError.Network(cause)
                "cancel" in m || m.startsWith("16:") -> GoogleAuthError.Cancelled()
                else -> GoogleAuthError.Unknown(cause)
            }
        }
    }
}
