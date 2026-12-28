package dev.watchtracker.data.social

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads the phone's contacts for matching. Only the raw emails and numbers are returned, and only
 * to be hashed on the phone (SocialRepository.matchContacts); names never leave this class.
 */
object ContactReader {
    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** (emails, phone numbers), each capped so a huge address book stays quick. */
    suspend fun read(context: Context, cap: Int = 3000): Pair<List<String>, List<String>> = withContext(Dispatchers.IO) {
        if (!granted(context)) return@withContext emptyList<String>() to emptyList()
        val resolver = context.contentResolver
        fun column(uri: android.net.Uri, col: String): List<String> = runCatching {
            resolver.query(uri, arrayOf(col), null, null, null)?.use { c ->
                val i = c.getColumnIndexOrThrow(col)
                buildList { while (c.moveToNext() && size < cap) c.getString(i)?.takeIf { it.isNotBlank() }?.let(::add) }
            }.orEmpty()
        }.getOrDefault(emptyList())
        column(ContactsContract.CommonDataKinds.Email.CONTENT_URI, ContactsContract.CommonDataKinds.Email.ADDRESS).distinct() to
            column(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, ContactsContract.CommonDataKinds.Phone.NUMBER).distinct()
    }
}
