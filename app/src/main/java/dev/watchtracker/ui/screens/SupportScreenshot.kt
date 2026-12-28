package dev.watchtracker.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.core.content.FileProvider
import dev.watchtracker.data.cloud.MAX_SUPPORT_IMAGE_BYTES
import dev.watchtracker.data.cloud.MAX_SUPPORT_IMAGE_SIDE
import dev.watchtracker.data.cloud.cleanSupportJpeg
import java.io.ByteArrayOutputStream
import java.io.File

/** The preview is decoded from the final JPEG. Never retain the original picker URI or image. */
internal class SupportScreenshot private constructor(val file: File, val jpeg: ByteArray, val preview: Bitmap) {
    companion object {
        private fun directory(context: Context) = File(context.cacheDir, "support-reviews")

        fun prepare(context: Context, uri: Uri): SupportScreenshot {
            val input = ImageDecoder.createSource(context.contentResolver, uri)
            val source = ImageDecoder.decodeBitmap(input) { decoder, info, _ ->
                val size = info.size
                val side = maxOf(size.width, size.height)
                if (side > MAX_SUPPORT_IMAGE_SIDE) {
                    val ratio = MAX_SUPPORT_IMAGE_SIDE.toDouble() / side
                    decoder.setTargetSize((size.width * ratio).toInt().coerceAtLeast(1),
                        (size.height * ratio).toInt().coerceAtLeast(1))
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
            val jpeg = try { encode(source) } finally { source.recycle() }
            val folder = directory(context).apply { mkdirs() }
            val expiration = System.currentTimeMillis() - 86_400_000L
            folder.listFiles()?.filter { it.name.startsWith("review-") && it.lastModified() < expiration }
                ?.forEach { it.delete() }
            val file = File.createTempFile("review-", ".jpg", folder)
            return try {
                file.writeBytes(jpeg)
                decode(file, jpeg)
            } catch (failure: Exception) {
                file.delete()
                throw failure
            }
        }

        fun restore(context: Context, name: String): SupportScreenshot {
            val file = File(directory(context), name)
            require(file.name == name && name.startsWith("review-") && name.endsWith(".jpg"))
            require(file.length() in 1L..MAX_SUPPORT_IMAGE_BYTES.toLong())
            val jpeg = file.readBytes()
            require(cleanSupportJpeg(jpeg).contentEquals(jpeg))
            return decode(file, jpeg)
        }

        private fun decode(file: File, jpeg: ByteArray) = SupportScreenshot(file, jpeg,
            requireNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)))

        private fun encode(source: Bitmap): ByteArray {
            // A fresh opaque sRGB bitmap also flattens transparency and drops HDR gain maps.
            var bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(source, null, Rect(0, 0, bitmap.width, bitmap.height), null)
                }
                val buffer = ByteArrayOutputStream()
                for (quality in intArrayOf(90, 78, 64, 54)) {
                    buffer.reset()
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, buffer))
                    if (buffer.size() <= MAX_SUPPORT_IMAGE_BYTES) return cleanSupportJpeg(buffer.toByteArray())
                    if (quality == 78) {
                        val previous = bitmap
                        bitmap = Bitmap.createScaledBitmap(previous, maxOf(1, previous.width * 2 / 3),
                            maxOf(1, previous.height * 2 / 3), true)
                        if (bitmap !== previous) previous.recycle()
                    }
                }
                error("Image too large")
            } finally { bitmap.recycle() }
        }
    }

    /** A share grant is created only for the explicit external-app path. */
    fun shareUri(context: Context): Uri {
        val folder = File(context.cacheDir, "workout-shares").apply { mkdirs() }
        val expiration = System.currentTimeMillis() - 86_400_000L
        folder.listFiles()?.filter { it.name.startsWith("report-") && it.lastModified() < expiration }
            ?.forEach { it.delete() }
        val copy = File.createTempFile("report-share-", ".jpg", folder)
        copy.writeBytes(jpeg)
        return FileProvider.getUriForFile(context, "${context.packageName}.workout", copy)
    }
}
