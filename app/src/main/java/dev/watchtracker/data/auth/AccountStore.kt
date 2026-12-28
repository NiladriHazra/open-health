package dev.watchtracker.data.auth

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.data.cloud.cloudPrefsName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.Instant

/** The signed-in Google account in its own SharedPreferences. Never holds the ID token. */
class AccountStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(cloudPrefsName("account"), Context.MODE_PRIVATE)

    init {
        if (current.value == null) current.value = load()
    }

    fun load(): GoogleAccount? = prefs.getString(KEY, null)?.let(AccountCodec::decode)

    fun save(account: GoogleAccount) {
        prefs.edit { putString(KEY, AccountCodec.encode(account)) }
        current.value = account
    }

    fun clear() {
        prefs.edit { remove(KEY) }
        current.value = null
    }

    /** The account across every [AccountStore] in this process. */
    val account: StateFlow<GoogleAccount?> get() = current.asStateFlow()

    private companion object {
        const val KEY = "google_account"
        val current = MutableStateFlow<GoogleAccount?>(null)
    }
}

/** JSON form of [GoogleAccount]; anything unreadable decodes to null. */
internal object AccountCodec {
    fun encode(a: GoogleAccount): String = JSONObject()
        .put("v", 1)
        .put("sub", a.sub)
        .put("email", a.email)
        .put("displayName", a.displayName ?: JSONObject.NULL)
        .put("givenName", a.givenName ?: JSONObject.NULL)
        .put("photoUrl", a.photoUrl ?: JSONObject.NULL)
        .put("signedInAt", a.signedInAt.toEpochMilli())
        .toString()

    fun decode(json: String): GoogleAccount? = runCatching {
        val o = JSONObject(json)
        val sub = o.optString("sub").takeIf { it.isNotBlank() } ?: return null
        GoogleAccount(
            sub = sub,
            email = o.optString("email"),
            displayName = o.text("displayName"),
            givenName = o.text("givenName"),
            photoUrl = o.text("photoUrl"),
            signedInAt = Instant.ofEpochMilli(o.optLong("signedInAt", 0L)),
        )
    }.getOrNull()

    private fun JSONObject.text(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}

/** Exchanges a Google ID token for a verified Worker session. [NoopBackend] is for tests. */
interface AccountBackend {
    suspend fun exchange(idToken: String): Result<Unit>
}

object NoopBackend : AccountBackend {
    override suspend fun exchange(idToken: String): Result<Unit> = Result.success(Unit)
}
