package dev.watchtracker.wear

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

internal data class Library(val id: String, val routines: List<Template>)
internal data class Template(val name: String, val exercises: List<ExercisePlan>)
internal data class ExercisePlan(val name: String, val timed: Boolean, val rest: Int, val group: Int, val sets: List<TargetSet>)
internal data class TargetSet(val reps: Int, val kg: Double, val type: String, val rest: Int? = null)

internal object WatchTemplates {
    const val PATH = "/openwatch/templates/v1"
    private const val LIMIT = 80 * 1024
    val library = MutableStateFlow<Library?>(null)

    // Return an error only when the sender and phone can correlate the request exactly.
    private fun DataInputStream.header(): Triple<String, Int, Boolean> {
        val version = readUTF()
        require(version == "OWT1" || version == "OWT2")
        val id = readUTF()
        require(id.length == 36 && UUID.fromString(id).toString() == id)
        val count = readInt()
        require(count in 0..100)
        return Triple(id, count, version == "OWT2")
    }

    // Keep in sync with the phone's TemplateTransfer.encode. Reject the entire transfer on any error.
    fun decode(bytes: ByteArray): Library {
        require(bytes.size in 1..LIMIT)
        val input = DataInputStream(bytes.inputStream())
        fun number(range: IntRange) = input.readInt().also { require(it in range) }
        fun name() = input.readUTF().also {
            require(it.isNotBlank() && it.length <= 128 && it.none { ch -> ch.isISOControl() })
        }
        val (id, count, bySet) = input.header()
        val routines = List(count) {
            val title = name()
            val exercises = List(number(1..100)) {
                val exercise = name()
                val timed = input.readUnsignedByte().also { require(it <= 1) } == 1
                val rest = number(0..86400)
                val group = number(0..Int.MAX_VALUE)
                val sets = List(number(1..100)) {
                    val reps = number(1..86400)
                    val kg = input.readDouble().also { require(it in 0.0..9999.0) }
                    val type = input.readUTF()
                    require(type in setOf("Normal", "Warm-up", "Cool-down", "Failure", "Dropset"))
                    TargetSet(reps, kg, type, if (bySet) number(0..86400) else null)
                }
                ExercisePlan(exercise, timed, rest, group, sets)
            }
            Template(title, exercises)
        }
        require(input.read() == -1)
        return Library(id, routines)
    }

    private fun stored(dir: File) = File(dir, "openwatch_templates.bin")

    fun read(dir: File): Library {
        val file = stored(dir)
        if (!file.exists()) return Library("", emptyList())
        require(file.length() in 1L..LIMIT.toLong())
        return decode(file.readBytes())
    }

    fun replace(dir: File, data: ByteArray): Library {
        val parsed = decode(data)
        persist(dir, data)
        return parsed
    }

    private fun persist(dir: File, data: ByteArray) {
        val temp = File.createTempFile("templates", ".tmp", dir)
        try {
            temp.outputStream().use { it.write(data); it.fd.sync() }
            check(temp.readBytes().contentEquals(data))
            Files.move(temp.toPath(), stored(dir).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    @Synchronized fun load(context: Context) {
        library.value = runCatching { read(context.noBackupFilesDir) }.getOrElse { Library("error", emptyList()) }
    }

    // Invalid bodies and failed writes leave the existing offline library intact. Old
    // phone builds ignore failure suffixes and still require a plain success receipt.
    @Synchronized internal fun accept(dir: File, data: ByteArray, publish: (Library) -> Unit): String? {
        if (data.size !in 48..LIMIT) return null
        val saved = try {
            decode(data)
        } catch (_: Exception) {
            val (id, count) = runCatching { DataInputStream(data.inputStream()).header() }.getOrNull() ?: return null
            return "$id:$count:invalid"
        }
        val key = "${saved.id}:${saved.routines.size}"
        try {
            persist(dir, data)
        } catch (_: Exception) {
            return "$key:storage"
        }
        publish(saved)
        return key
    }

    // The listener runs on a background thread. Keep it alive long enough for
    // Play services to dispatch the receipt. A lost reply stays unconfirmed.
    fun receive(context: Context, event: MessageEvent) {
        val receipt = accept(context.noBackupFilesDir, event.data) { library.value = it } ?: return
        runCatching {
            val reply = Wearable.getMessageClient(context)
                .sendMessage(event.sourceNodeId, "/openwatch/templates/ack/v1", receipt.toByteArray())
            Tasks.await(reply, 3, TimeUnit.SECONDS)
        }
    }
}
