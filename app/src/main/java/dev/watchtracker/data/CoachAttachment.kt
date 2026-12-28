package dev.watchtracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

data class CoachAttachment(val name: String, val pages: List<ByteArray>, val pdf: Boolean) {
    fun withoutPhoto(index: Int): CoachAttachment? {
        require(!pdf && index in pages.indices)
        val remaining = pages.filterIndexed { i, _ -> i != index }
        return if (remaining.isEmpty()) null else copy(
            name = if (remaining.size == 1) "Photo" else "${remaining.size} photos", pages = remaining)
    }

    val label: String get() = when {
        pdf -> "PDF · ${pages.size} " + if (pages.size == 1) "page" else "pages"
        pages.size > 1 -> "${pages.size} images"
        else -> "Image"
    }
}

private const val MAX_SOURCE = 20 * 1024 * 1024
private const val MAX_JPEGS = 8 * 1024 * 1024
private class AttachmentError(message: String) : IllegalArgumentException(message)

internal fun checkCoachFileSize(bytes: Long) {
    if (bytes > MAX_SOURCE) throw AttachmentError("Choose a file smaller than 20 MB.")
    if (bytes == 0L) throw AttachmentError("This file is empty. Choose another file.")
}

internal fun checkCoachPages(count: Int) {
    if (count > 10) throw AttachmentError("Choose a PDF with 10 pages or fewer.")
    if (count < 1) throw AttachmentError("This PDF has no pages.")
}

internal fun coachDimensions(width: Int, height: Int, pdf: Boolean): Pair<Int, Int> {
    val edge = maxOf(width, height)
    if (minOf(width, height) <= 0 || edge > 32_768 || (!pdf && width.toLong() * height > 64_000_000L)) {
        throw AttachmentError("Choose a smaller image or page.")
    }
    val scale = (1280.0 / edge).let { if (pdf) it else it.coerceAtMost(1.0) }
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}

private fun Bitmap.jpeg(remaining: Int): ByteArray {
    val output = ByteArrayOutputStream()
    if (!compress(Bitmap.CompressFormat.JPEG, 85, output)) throw AttachmentError("Couldn’t prepare this image.")
    if (output.size() > remaining) throw AttachmentError("These pages are too large. Choose a smaller document.")
    return output.toByteArray()
}

// A provider may return a pipe with no stat size. Bound the actual stream before decoding.
private fun readPhoto(fd: ParcelFileDescriptor): ByteArray {
    val input = ParcelFileDescriptor.AutoCloseInputStream(fd)
    val bytes = input.use {
        var data = ByteArray(fd.statSize.takeIf { it in 1L..MAX_SOURCE.toLong() }?.toInt() ?: 64 * 1024)
        var used = 0
        while (true) {
            if (used == data.size) {
                val next = it.read()
                if (next == -1) break
                checkCoachFileSize(used + 1L)
                data = data.copyOf(minOf(MAX_SOURCE, data.size * 2))
                data[used++] = next.toByte()
            }
            val count = it.read(data, used, data.size - used)
            if (count < 0) break
            used += count
        }
        checkCoachFileSize(used.toLong())
        ByteBuffer.wrap(data, 0, used)
    }
    // ImageDecoder applies EXIF rotation and mirroring during decode on API 28+.
    val photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(bytes)) { decoder, info, _ ->
        val (w, h) = coachDimensions(info.size.width, info.size.height, pdf = false)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(w, h)
    }
    try {
        if (!photo.hasAlpha()) return photo.jpeg(MAX_JPEGS)
        val flat = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ARGB_8888)
        try {
            flat.eraseColor(Color.WHITE)
            Canvas(flat).drawBitmap(photo, 0f, 0f, null)
            return flat.jpeg(MAX_JPEGS)
        } finally {
            flat.recycle()
        }
    } finally {
        photo.recycle()
    }
}

suspend fun prepareCoachAttachment(context: Context, uri: Uri): CoachAttachment = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    try {
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: android.database.SQLException) { null }
        val pdf = resolver.getType(uri).equals("application/pdf", true) || name?.endsWith(".pdf", true) == true
        val pages = mutableListOf<ByteArray>()
        val descriptor = resolver.openFileDescriptor(uri, "r") ?: throw AttachmentError("Couldn’t open this file.")
        descriptor.use { fd ->
            checkCoachFileSize(fd.statSize)
            if (pdf) {
                if (fd.statSize < 0) throw AttachmentError("Save this PDF to your device first, then select it again.")
                PdfRenderer(fd).use { renderer ->
                    checkCoachPages(renderer.pageCount)
                    var remaining = MAX_JPEGS
                    repeat(renderer.pageCount) { index ->
                        ensureActive()
                        renderer.openPage(index).use { page ->
                            val (w, h) = coachDimensions(page.width, page.height, pdf = true)
                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val jpeg = bitmap.jpeg(remaining)
                                remaining -= jpeg.size
                                pages.add(jpeg)
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                }
            } else {
                pages.add(readPhoto(fd))
            }
        }
        CoachAttachment(name?.takeIf { it.isNotBlank() } ?: if (pdf) "Document.pdf" else "Photo", pages, pdf)
    } catch (e: CancellationException) {
        throw e
    } catch (e: AttachmentError) {
        throw e
    } catch (_: OutOfMemoryError) {
        throw AttachmentError("Not enough memory. Try a smaller file.")
    } catch (_: Exception) {
        throw AttachmentError("Couldn’t read this file. Choose a photo or an unlocked PDF.")
    }
}

internal const val MAX_COACH_PHOTOS = 10

internal fun combinePhotos(photos: List<CoachAttachment>): CoachAttachment {
    if (photos.isEmpty() || photos.any { it.pdf || it.pages.size != 1 }) {
        throw AttachmentError("Choose up to 10 photos or a single PDF.")
    }
    return appendCoachPhotos(null, photos.flatMap { it.pages })
}

/** Validate the whole addition before changing the draft. A rejected pick never trims a previous one. */
internal fun appendCoachPhotos(existing: CoachAttachment?, added: List<ByteArray>): CoachAttachment {
    if (existing?.pdf == true) throw AttachmentError("Remove the PDF before adding images.")
    val pages = existing?.pages.orEmpty() + added
    if (added.isEmpty() || pages.size > MAX_COACH_PHOTOS || pages.any { it.isEmpty() }) {
        throw AttachmentError("Choose up to 10 photos in total.")
    }
    if (pages.sumOf { it.size.toLong() } > MAX_JPEGS) {
        throw AttachmentError("These photos are too large together. Choose fewer photos.")
    }
    return CoachAttachment(if (pages.size == 1) "Photo" else "${pages.size} photos", pages, false)
}

/** A retake replaces one slot only after validating the entire resulting selection. */
internal fun CoachAttachment.replacePhoto(index: Int, replacement: ByteArray): CoachAttachment {
    require(!pdf && index in pages.indices)
    return appendCoachPhotos(null, pages.mapIndexed { i, page -> if (i == index) replacement else page })
}

suspend fun prepareCoachPhotos(
    context: Context, uris: List<Uri>, existing: CoachAttachment? = null,
): CoachAttachment = withContext(Dispatchers.IO) {
    val remaining = MAX_COACH_PHOTOS - (existing?.pages?.size ?: 0)
    if (uris.size !in 1..remaining) throw AttachmentError("Choose up to $remaining more photos.")
    val ready = mutableListOf<ByteArray>()
    var total = existing?.pages.orEmpty().sumOf { it.size.toLong() }
    for (uri in uris) {
        ensureActive()
        val photo = prepareCoachAttachment(context, uri)
        if (photo.pdf) throw AttachmentError("Use Upload PDF to send a document.")
        val jpeg = photo.pages.single()
        total += jpeg.size
        if (total > MAX_JPEGS) throw AttachmentError("These photos are too large together. Choose fewer photos.")
        ready += jpeg
    }
    appendCoachPhotos(existing, ready)
}

/** Never store image bytes in a message or a saved-state bundle. Keep only a bounded in-memory history. */
internal class SentPhotoPreviews(private val byteLimit: Int = 8 * 1024 * 1024) {
    private data class Turn(val thread: String, val ordinal: Int)
    private data class Preview(val text: String, val photos: List<ByteArray>)
    private val sent = linkedMapOf<Turn, Preview>()
    private val revision = androidx.compose.runtime.mutableIntStateOf(0)

    fun save(thread: String, ordinal: Int, visibleText: String, photos: List<ByteArray>) {
        if (photos.isEmpty() || photos.sumOf { it.size.toLong() } > byteLimit) return
        val turn = Turn(thread, ordinal)
        sent.remove(turn)
        sent[turn] = Preview(visibleText, photos)
        while (sent.size > 48 || sent.values.sumOf { p -> p.photos.sumOf { it.size.toLong() } } > byteLimit) {
            sent.remove(sent.keys.first())
        }
        revision.intValue++
    }

    fun lookup(thread: String, ordinal: Int, text: String): List<ByteArray> {
        revision.intValue // Invalidate visible tiles on attachment completion, eviction and clearing.
        return sent[Turn(thread, ordinal)]?.takeIf { it.text == text }?.photos.orEmpty()
    }

    fun forget(thread: String) {
        if (sent.keys.removeAll { it.thread == thread }) revision.intValue++
    }
}
