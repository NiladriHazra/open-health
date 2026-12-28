package dev.watchtracker.data.watch

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import dev.watchtracker.data.workout.StrengthRepository
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.Routine
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A user-initiated replacement of the selected watch's offline library. No session data or notes. */
internal object TemplateTransfer {
    const val ACK = "/openwatch/templates/ack/v1"
    internal enum class Receipt { SAVED, INVALID, STORAGE }
    private val pending = ConcurrentHashMap<Pair<String, String>, CompletableDeferred<Receipt>>()

    suspend fun watches(context: Context): List<Node> =
        Wearable.getCapabilityClient(context)
            .getCapability("openwatch_templates_v1", CapabilityClient.FILTER_REACHABLE)
            .await().nodes.sortedBy { it.displayName }

    private fun receipts(context: Context) = context.getSharedPreferences("watch_template_receipts", Context.MODE_PRIVATE)
    suspend fun lastConfirmed(context: Context, node: String) = withContext(Dispatchers.IO) {
        receipts(context).getLong(node, 0L)
    }

    internal data class TransferResult(val message: String, val checkConnection: Boolean = false)

    internal suspend fun transfer(context: Context, node: String, expected: List<Routine>): TransferResult = withContext(Dispatchers.IO) {
        withTimeoutOrNull(15_000L) {
            if (watches(context).none { it.id == node }) return@withTimeoutOrNull TransferResult("Watch disconnected. Refresh and try again.", checkConnection = true)
            val saved = StrengthRepository(context).routines.first()
            if (saved != expected) return@withTimeoutOrNull TransferResult("Your routines changed. Reopen sync and review them.")
            val id = UUID.randomUUID()
            val bytes = try {
                encode(id, saved)
            } catch (e: IllegalArgumentException) {
                return@withTimeoutOrNull TransferResult(e.message ?: "Check the sets in your routines.")
            }
            val receipt = confirmedTransfer(node, id, saved.size) {
                Wearable.getMessageClient(context).sendMessage(node, "/openwatch/templates/v1", bytes).await()
            }
            when (receipt) {
                Receipt.INVALID -> return@withTimeoutOrNull TransferResult("Watch rejected these routines. Check for app updates and retry.")
                Receipt.STORAGE -> return@withTimeoutOrNull TransferResult("Watch couldn’t save the templates. Check watch storage and retry.")
                Receipt.SAVED -> Unit
            }
            receipts(context).edit().putLong(node, System.currentTimeMillis()).apply()
            TransferResult(if (saved.isEmpty()) "Watch library cleared." else "Saved on your watch. Open Templates to browse offline.")
        } ?: TransferResult("Watch did not confirm saving. Check Templates on the watch before retrying.", checkConnection = true)
    }

    internal suspend fun confirmedTransfer(node: String, id: UUID, count: Int, send: suspend () -> Unit): Receipt {
        val key = node to "$id:$count"
        val receipt = CompletableDeferred<Receipt>()
        check(pending.putIfAbsent(key, receipt) == null)
        try {
            send()
            return receipt.await()
        } finally {
            pending.remove(key)
        }
    }

    fun acknowledge(node: String, data: ByteArray): Boolean {
        // Successful v1 receipts stay byte-identical for watches already in use.
        if (data.size !in 38..48) return false
        val wire = data.toString(Charsets.UTF_8)
        val result = when {
            wire.endsWith(":invalid") -> Receipt.INVALID
            wire.endsWith(":storage") -> Receipt.STORAGE
            else -> Receipt.SAVED
        }
        val key = if (result == Receipt.SAVED) wire else wire.substringBeforeLast(':')
        return pending[node to key]?.complete(result) == true
    }

    /** Use v1 unless individual rest intervals require v2. Keep in sync with Wear WatchTemplates.decode and both golden tests. */
    fun encode(id: UUID, routines: List<Routine>): ByteArray {
        val bytes = ByteArrayOutputStream()
        fun DataOutputStream.name(value: String) {
            require(value.isNotBlank() && value.length <= 128 && value.none { it.isISOControl() }) {
                "Use a single line of 1–128 characters for each name."
            }
            writeUTF(value)
        }
        require(routines.size <= 100) { "A watch can hold up to 100 routines." }
        DataOutputStream(bytes).use { out ->
            val bySet = routines.any { routine ->
                routine.exercises.any { ex -> ex.restSec > 0 && ex.targets.any { it.restSec != null } }
            }
            out.writeUTF(if (bySet) "OWT2" else "OWT1")
            out.writeUTF(id.toString())
            out.writeInt(routines.size)
            for (routine in routines) {
                out.name(routine.name)
                require(routine.exercises.size in 1..100) { "Include 1–100 exercises in each routine." }
                out.writeInt(routine.exercises.size)
                for (item in routine.exercises) {
                    val exercise = requireNotNull(ExerciseLibrary.find(item.exerciseId)) {
                        "Replace the missing exercise in ${routine.name} before syncing."
                    }
                    out.name(exercise.name)
                    out.writeBoolean(exercise.measure == Measure.SECONDS)
                    require(item.restSec in 0..86400 && (item.supersetId ?: 0) >= 0 && item.sets in 1..100) {
                        "Check the rest time and set count for ${exercise.name}."
                    }
                    out.writeInt(item.restSec)
                    out.writeInt(item.supersetId ?: 0)
                    out.writeInt(item.sets)
                    repeat(item.sets) { index ->
                        val target = item.target(index)
                        require(target.reps in 1..86400 && target.weightKg in 0.0..9999.0) {
                            "Check the targets for ${exercise.name}."
                        }
                        out.writeInt(target.reps)
                        out.writeDouble(target.weightKg)
                        out.writeUTF(target.type.label)
                        if (bySet) {
                            val rest = item.restAfter(index)
                            require(rest in 0..86400) { "Check the rest time for ${exercise.name}." }
                            out.writeInt(rest)
                        }
                    }
                    require(bytes.size() <= 80 * 1024) { "The routines exceed the 80 KB watch limit." }
                }
            }
        }
        return bytes.toByteArray()
    }
}
