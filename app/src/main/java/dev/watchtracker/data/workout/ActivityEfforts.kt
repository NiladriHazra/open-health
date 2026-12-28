package dev.watchtracker.data.workout

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Private annotations for imported activities. Call on an IO dispatcher with noBackupFilesDir. */
internal class ActivityEfforts(
    root: File, private val subject: String, private val currentSubject: () -> String?,
) {
    private val folder = directory(root, subject)

    private fun record(key: String): File {
        check(subject == currentSubject())
        require(key.length == 64 && key.all { it in 'a'..'f' || it in '0'..'9' })
        return File(folder, key)
    }

    fun read(key: String): Int? = synchronized(lock) {
        val file = record(key)
        if (!file.isFile) null else file.readText().toIntOrNull()?.takeIf { it in 1..10 }
    }

    fun save(key: String, rating: Int?) = synchronized(lock) {
        val file = record(key)
        if (rating == null) {
            Files.deleteIfExists(file.toPath())
        } else {
            require(rating in 1..10)
            check(folder.isDirectory || folder.mkdirs())
            val tmp = File.createTempFile("rating", null, folder)
            try {
                tmp.writeText(rating.toString())
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                tmp.delete()
            }
        }
        Unit
    }

    companion object {
        private val lock = Any()
        private fun directory(root: File, subject: String): File {
            require(subject.isNotBlank())
            val id = MessageDigest.getInstance("SHA-256").digest(subject.toByteArray()).joinToString("") { "%02x".format(it) }
            return File(File(root, "activity_effort"), id)
        }

        /** Only the account whose deletion was confirmed. */
        fun clear(root: File, subject: String) = synchronized(lock) {
            directory(root, subject).deleteRecursively()
        }
    }
}
