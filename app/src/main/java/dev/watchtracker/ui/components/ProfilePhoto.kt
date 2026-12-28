package dev.watchtracker.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.data.auth.GoogleAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** The local photo wins over the Google fallback. The caller never receives a user-picked URI. */
@Composable
internal fun rememberProfilePhoto(account: GoogleAccount?, preview: Boolean = false): State<ImageBitmap?> {
    val context = LocalContext.current.applicationContext
    val revision by ProfilePhoto.revision.collectAsState()
    // A change of identity must clear the previous account's image before the first frame.
    return key(account?.sub, preview) {
        produceState<ImageBitmap?>(null, revision, account?.photoUrl) {
            value = if (account == null || preview) null else withContext(Dispatchers.IO) {
                val custom = ProfilePhoto.read(context, account)
                custom ?: runCatching {
                    synchronized(AccountPhoto) { AccountPhoto.load(context, account.photoUrl) }
                }.getOrNull()
            }
        }
    }
}

internal object ProfilePhoto {
    val revision = MutableStateFlow(0L)

    private fun file(context: Context, account: GoogleAccount): AtomicFile {
        val hash = MessageDigest.getInstance("SHA-256").digest(account.sub.toByteArray(Charsets.UTF_8))
        val key = hash.joinToString("") { "%02x".format(it) }
        return AtomicFile(File(context.noBackupFilesDir, "avatar_$key.jpg"))
    }

    @Synchronized
    fun read(context: Context, account: GoogleAccount): ImageBitmap? = runCatching {
        val source = file(context, account)
        source.openRead().use { BitmapFactory.decodeStream(it)?.apply { prepareToDraw() }?.asImageBitmap() }
    }.getOrNull()

    /** Decode with the provider's orientation, limit memory, then center crop. No original metadata is saved. */
    fun decode(context: Context, uri: Uri): Bitmap {
        require(uri.scheme == "content")
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val ratio = 768.0 / maxOf(width, height)
            if (ratio < 1) decoder.setTargetSize(maxOf(1, (width * ratio).toInt()), maxOf(1, (height * ratio).toInt()))
        }
        val side = minOf(bitmap.width, bitmap.height)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        return if (side <= 384) square else Bitmap.createScaledBitmap(square, 384, 384, true)
    }

    /** Null restores the account's Google photo or initial. Only an explicit Save calls this. */
    @Synchronized
    fun save(context: Context, account: GoogleAccount, image: Bitmap?) {
        val destination = file(context, account)
        if (image == null) {
            destination.delete()
            check(!destination.baseFile.exists())
        } else {
            val stream = destination.startWrite()
            try {
                check(image.compress(Bitmap.CompressFormat.JPEG, 94, stream))
                destination.finishWrite(stream)
            } catch (error: Exception) {
                destination.failWrite(stream)
                throw error
            }
        }
        revision.update { it + 1 }
    }
}
