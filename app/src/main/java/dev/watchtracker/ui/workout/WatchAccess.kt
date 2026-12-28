package dev.watchtracker.ui.workout

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import dev.watchtracker.data.auth.AccountStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val WATCH = "openwatch_strength_watch_v1"
private const val PATH = "/openwatch/strength/v1"
private const val CLOSE_PATH = "/openwatch/strength/close/v2"

internal suspend fun nearbyStrengthWatches(context: Context): List<Node> =
    Wearable.getCapabilityClient(context).getCapability(WATCH, CapabilityClient.FILTER_REACHABLE)
        .await().nodes.filter { it.isNearby }.sortedBy { it.displayName }

/** Deliberately not saved across activity recreation. Authorization is for one live screen. */
internal class WatchAccess {
    var node by mutableStateOf<Node?>(null)
        private set
    var ready by mutableStateOf(false)
    var issue by mutableStateOf<String?>(null)
        private set
    var notifySaved: (suspend (LiveSession) -> Boolean)? = null

    fun select(watch: Node?) {
        notifySaved = null
        issue = null
        ready = false
        node = watch
    }

    fun disconnected() {
        select(null)
        issue = "Watch controls stopped. Check the connection."
    }
}

@Composable
internal fun rememberWatchAccess(vm: WorkoutViewModel, live: LiveSession, preview: Boolean): WatchAccess {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val accounts = remember(context, preview) { if (preview) null else AccountStore(context).account }
    val account = accounts?.collectAsState()?.value
    val access = remember(live.start, account, preview) { WatchAccess() }
    val watch = access.node ?: return access
    if (accounts == null) return access

    // Review is receipt-only. Cancelling it must never reactivate the previous grant.
    if (live.reviewAtMs != null) DisposableEffect(access, live.reviewAtMs) {
        onDispose { access.select(null) }
    }

    DisposableEffect(access, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) access.select(null)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            access.select(null)
        }
    }
    LaunchedEffect(access, watch) {
        val control = WatchSetControl(watch.id, live.start)
        val off = "OFF".toByteArray()
        val owner = this
        fun allowed() = owner.isActive && access.node === watch && accounts.value === account &&
            lifecycle.currentState == Lifecycle.State.RESUMED &&
            vm.live.value?.start == live.start
        val listener = CapabilityClient.OnCapabilityChangedListener { info ->
            if (isActive && access.node === watch && info.nodes.none { it.id == watch.id && it.isNearby }) {
                access.disconnected()
            }
        }
        val service = MessageClient.RpcService { source, path, bytes ->
            val response = TaskCompletionSource<ByteArray>()
            // Mutate on the recorder's main thread only. Never enqueue writes for later delivery.
            launch {
                if (!allowed() || !access.ready || source != watch.id || path != PATH || bytes.size !in 1..48) return@launch
                val nearby = withTimeoutOrNull(2_000) {
                    try { nearbyStrengthWatches(context).any { it.id == source } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { false }
                }
                if (!allowed()) return@launch
                if (nearby != true) {
                    access.disconnected()
                    return@launch
                }
                val answer = control.reply(source, bytes.decodeToString(), vm.live.value, vm.controls.value,
                    System.currentTimeMillis(), SystemClock.elapsedRealtime(), vm::applyWatchSet)
                if (answer == "REVOKED") access.disconnected()
                response.trySetResult(answer.toByteArray())
            }.invokeOnCompletion { response.trySetResult(off) }
            response.task
        }
        try {
            val capabilities = Wearable.getCapabilityClient(context)
            val messages = Wearable.getMessageClient(context)
            try {
                val registered = withTimeoutOrNull(8_000) {
                    // Awaiting a Play Services Task is cancellable, registration itself isn't.
                    capabilities.addListener(listener, WATCH).addOnSuccessListener {
                        if (!allowed()) runCatching { capabilities.removeListener(listener, WATCH) }
                    }.await()
                    if (!allowed() || nearbyStrengthWatches(context).none { it.id == watch.id }) return@withTimeoutOrNull false
                    messages.addRpcService(service, PATH, watch.id).addOnSuccessListener {
                        if (!allowed()) runCatching { messages.removeRpcService(service) }
                    }.await()
                    true
                }
                if (registered != true || !allowed()) {
                    if (access.node === watch) access.disconnected()
                } else {
                    access.ready = true
                    access.notifySaved = notify@{ saved ->
                        fun current() = allowed() && access.ready && vm.live.value === saved
                        if (!current() || !control.canClose(SystemClock.elapsedRealtime()) ||
                            nearbyStrengthWatches(context).none { it.id == watch.id } || !current()) {
                            return@notify false
                        }
                        val token = control.takeClose(watch.id, saved, SystemClock.elapsedRealtime()) ?: return@notify false
                        val reply = messages.sendRequest(watch.id, CLOSE_PATH, "CLOSE:$token".toByteArray()).await()
                        current() && control.acknowledge(reply, SystemClock.elapsedRealtime())
                    }
                    awaitCancellation()
                }
            } finally {
                // Also dispose registrations when a screen is removed during setup.
                runCatching { messages.removeRpcService(service) }
                runCatching { capabilities.removeListener(listener, WATCH) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (access.node === watch) access.disconnected()
        }
    }
    return access
}
