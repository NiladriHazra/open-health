package dev.watchtracker.data.cloud

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Base64
import java.util.UUID

internal const val MAX_SUPPORT_IMAGE_BYTES = 512 * 1024
internal const val MAX_SUPPORT_IMAGE_SIDE = 1600

internal class SupportReceipt(val reportId: String, val receivedAt: Instant)

/** Only reviewed content and the idempotency key. Session identity stays in the authorization header. */
internal class SupportRequest(
    val reportId: String,
    private val type: String,
    private val description: String,
    private val appVersion: String?,
    private val screenshot: ByteArray?,
) {
    init {
        val key = UUID.fromString(reportId)
        require(key.version() == 4 && key.variant() == 2 && key.toString() == reportId)
        require(type == "bug" || type == "template" || type == "feature")
        require(description.isNotBlank() && description.trim() == description &&
            description.length <= 2000 && '\u0000' !in description)
        if (appVersion != null) require(appVersion.length in 1..64 && appVersion.all { it in ' '..'~' })
        if (screenshot != null) require(screenshot.size in 1..MAX_SUPPORT_IMAGE_BYTES)
    }

    fun payload(): JSONObject = JSONObject()
        .put("reportId", reportId)
        .put("type", type)
        .put("description", description)
        .apply {
            if (appVersion != null) put("appVersion", appVersion)
            if (screenshot != null) {
                // Fail closed if a caller passed an original file instead of the reviewed bytes.
                require(cleanSupportJpeg(screenshot).contentEquals(screenshot))
                put("screenshotJpegBase64", Base64.getEncoder().encodeToString(screenshot))
            }
        }

    fun receipt(response: JSONObject): SupportReceipt? {
        if (response.opt("status") != "received" || response.opt("reportId") != reportId) return null
        val value = response.opt("receivedAt") as? String ?: return null
        if (!value.endsWith("Z")) return null
        val timestamp = runCatching { Instant.parse(value) }.getOrNull() ?: return null
        return SupportReceipt(reportId, timestamp)
    }
}

/** Android's baseline encoder can add JFIF and color profiles. Strip every APPn and comment,
 * reject additional scans or trailing payloads, and leave the compressed image data untouched. */
internal fun cleanSupportJpeg(bytes: ByteArray): ByteArray {
    fun read(i: Int) = bytes[i].toInt() and 0xff
    fun word(i: Int) = (read(i) shl 8) or read(i + 1)
    require(bytes.size in 4..MAX_SUPPORT_IMAGE_BYTES && word(0) == 0xffd8)
    val result = ByteArrayOutputStream(bytes.size)
    result.write(bytes, 0, 2)
    var at = 2
    var frame = false
    while (at + 4 <= bytes.size) {
        require(read(at) == 0xff)
        val marker = read(at + 1)
        val length = word(at + 2)
        val end = at + 2 + length
        require(length >= 2 && end <= bytes.size)
        when (marker) {
            in 0xe0..0xef, 0xfe -> { at = end; continue }
            0xc0 -> {
                require(!frame && length >= 11 && read(at + 4) == 8)
                require(word(at + 5) in 1..MAX_SUPPORT_IMAGE_SIDE && word(at + 7) in 1..MAX_SUPPORT_IMAGE_SIDE)
                frame = true
            }
            0xc4, 0xdb, 0xdd -> Unit
            0xda -> {
                require(frame && length >= 8)
                var pos = end
                while (pos + 1 < bytes.size) {
                    if (read(pos++) != 0xff) continue
                    when (read(pos++)) {
                        0x00, in 0xd0..0xd7 -> Unit
                        0xd9 -> {
                            require(pos == bytes.size)
                            result.write(bytes, at, bytes.size - at)
                            return result.toByteArray()
                        }
                        else -> error("Unexpected JPEG segment")
                    }
                }
                error("Incomplete JPEG")
            }
            else -> error("Unsupported JPEG")
        }
        result.write(bytes, at, end - at)
        at = end
    }
    error("Missing JPEG scan")
}
