package dev.watchtracker.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Talks to the phone app over the Wearable Data Layer. The phone app advertises [CAPABILITY]
 * (app/src/main/res/values/wear.xml) and listens on everything under /openwatch:
 * - [PATH] window summaries (see [VitalsBuffer.encode]),
 * - [STATUS_PATH] what this watch can measure and how tracking is going (see [WatchStatus]),
 * - [MEASURE_PATH] one on-demand measurement (ECG, body composition, blood oxygen).
 * The phone answers a status message with [PROFILE_PATH] (height, weight, sex, age for BIA).
 */
object PhoneLink {
    const val PATH = "/openwatch/vitals"
    const val STATUS_PATH = "/openwatch/status"
    const val MEASURE_PATH = "/openwatch/measure"
    const val PROFILE_PATH = "/openwatch/profile"
    private const val CAPABILITY = "openwatch_phone"
    /** Messages are capped near 100 KB; a summary is under 160 bytes. */
    private const val CHUNK = 400

    sealed interface Result {
        data class Sent(val count: Int) : Result
        data object NoPhone : Result
        data class Failed(val message: String?) : Result
    }

    private suspend fun phone(context: Context): Node? {
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
        return nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
    }

    /** Sends everything waiting in [VitalsBuffer] and [MeasureBuffer], dropping each part once delivered. */
    suspend fun flush(context: Context): Result {
        val pending = VitalsBuffer.load(context)
        val measures = MeasureBuffer.load(context)
        if (pending.isEmpty() && measures.isEmpty()) {
            WearState.markSynced(context)
            return Result.Sent(0)
        }
        return try {
            val phone = phone(context) ?: return Result.NoPhone
            val messages = Wearable.getMessageClient(context)
            var sent = 0
            for (chunk in pending.chunked(CHUNK)) {
                messages.sendMessage(phone.id, PATH, VitalsBuffer.encode(chunk).toByteArray()).await()
                VitalsBuffer.remove(context, chunk)
                sent += chunk.size
            }
            for (m in measures) {
                messages.sendMessage(phone.id, MEASURE_PATH, m.toByteArray()).await()
                MeasureBuffer.remove(context, m)
                sent++
            }
            WearState.markSynced(context)
            Result.Sent(sent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("OpenWatch", "send failed", e)
            Result.Failed(e.message)
        }
    }

    /** Sends the watch's status; the phone replies with the profile. False when no phone is reachable. */
    suspend fun sendStatus(context: Context): Boolean = try {
        val phone = phone(context)
        if (phone == null) {
            false
        } else {
            Wearable.getMessageClient(context)
                .sendMessage(phone.id, STATUS_PATH, WatchStatus.build(context).toByteArray()).await()
            WatchStatus.markSent(context)
            true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("OpenWatch", "status failed", e)
        false
    }
}
