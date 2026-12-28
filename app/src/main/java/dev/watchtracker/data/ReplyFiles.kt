package dev.watchtracker.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID

internal data class ReplyFile(val id: String, val title: String, val savedAt: Long, val text: String)

/** Only explicit saves go here. No original attachments, account names or bearer credentials. */
internal class ReplyFiles(base: File, subject: String?) {
    private val folder = File(base, subject?.let { key ->
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
    } ?: "offline")

    private fun file(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(folder, "$id.md")
    }

    fun save(text: String, title: String): ReplyFile {
        val clean = title.lineSequence().first().trim().take(72)
        require(clean.isNotBlank() && text.isNotBlank())
        check(folder.isDirectory || folder.mkdirs() || folder.isDirectory)
        val id = UUID.randomUUID().toString()
        val dest = file(id)
        val tmp = File.createTempFile("draft", ".tmp", folder)
        try {
            tmp.writeText(clean + "\n" + text)
            Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            tmp.delete()
        }
        return ReplyFile(id, clean, dest.lastModified(), text)
    }

    // Restrict both listing and bulk removal to files we created for this account.
    private fun entries(): List<File> {
        if (!folder.exists()) return emptyList()
        return checkNotNull(folder.listFiles()).filter { path ->
            path.extension == "md" && Files.isRegularFile(path.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                runCatching { file(path.nameWithoutExtension) }.getOrNull() == path
        }
    }

    fun clear() {
        entries().forEach { Files.deleteIfExists(it.toPath()) }
    }

    fun list(): List<ReplyFile> {
        return entries().map { path ->
            val id = path.nameWithoutExtension
            val saved = path.readText()
            ReplyFile(id, saved.substringBefore('\n'), path.lastModified(), saved.substringAfter('\n'))
        }.sortedByDescending { it.savedAt }
    }

    fun delete(id: String) { check(file(id).delete()) }
}

internal fun List<ReplyFile>.matching(query: String, byName: Boolean): List<ReplyFile> {
    val term = query.trim()
    val results = filter { it.title.contains(term, true) || it.text.contains(term, true) }
    return if (byName) results.sortedBy { it.title.lowercase() } else results
}
