package dev.watchtracker.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The signed-in Google account's photo, or null while it loads, when offline on first use, or when
 * signed out. The first load keeps a copy in app storage, so later launches show it straight away.
 */
@Composable
fun rememberAccountPhoto(url: String?): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    return produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) { runCatching { AccountPhoto.load(context, url) }.getOrNull() }
    }
}

internal object AccountPhoto {
    private const val PREFIX = "account_photo_"

    /** Cached copy of [url], downloading it the first time; clears old copies. Null for no URL. */
    fun load(context: Context, url: String?): ImageBitmap? {
        val dir = context.filesDir
        val name = url?.let { PREFIX + Integer.toHexString(it.hashCode()) }
        dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name != name }?.forEach { it.delete() }
        if (url == null || name == null) return null
        val file = File(dir, name)
        if (!file.exists()) {
            val conn = URL(sized(url)).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            try {
                if (conn.responseCode != 200) return null
                val tmp = File(dir, "$name.part")
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(file)
            } finally {
                conn.disconnect()
            }
        }
        return BitmapFactory.decodeFile(file.path)?.apply { prepareToDraw() }?.asImageBitmap()
    }

    /** Google serves profile photos at 96px by default ("=s96-c"); ask for a sharper one. */
    internal fun sized(url: String): String = url.replace(Regex("=s\\d+(-c)?$"), "=s256-c")
}
