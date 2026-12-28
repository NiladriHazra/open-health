package dev.watchtracker.data.cloud

import android.content.Context

/** The cloud account verified by the Worker. */
data class CloudUser(val id: String, val name: String, val email: String)

/** Exchanges the Google ID token only with this deployment's identity service. */
class CloudAccountBackend internal constructor(private val cloud: Cloud) : dev.watchtracker.data.auth.AccountBackend {
    constructor(context: Context) : this(Cloud.get(context))

    override suspend fun exchange(idToken: String): Result<Unit> = signInWithGoogle(idToken).map { }

    suspend fun signInWithGoogle(idToken: String): Result<CloudUser> = runCatching {
        val user = cloud.signInWorker(idToken)
        CloudUser(user.getString("\$id"), user.optString("name"), user.optString("email"))
    }

    /** Ends the Worker's session. */
    suspend fun signOut() = cloud.signOut()
}
