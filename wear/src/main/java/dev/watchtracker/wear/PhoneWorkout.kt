package dev.watchtracker.wear

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

private const val PATH = "/openwatch/strength/v1"
private const val CLOSE_PATH = "/openwatch/strength/close/v2"

@Composable
internal fun PhoneWorkout(close: () -> Unit) {
    BackHandler(onBack = close)
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val lifecycle by activity.lifecycle.currentStateFlow.collectAsState()
    // Never poll, retain an action or display exercise details on a background watch face.
    if (lifecycle != Lifecycle.State.RESUMED) return
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf(emptyList<Node>()) }
    var phone by remember { mutableStateOf<Node?>(null) }
    var current by remember { mutableStateOf<PhoneWorkoutStatus?>(null) }
    var notice by remember { mutableStateOf<WorkoutNotice?>(null) }
    var busy by remember { mutableStateOf(false) }
    var received by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    val screen = remember { UUID.randomUUID().toString() }
    val receiver = remember { WatchCloseReceiver() }
    DisposableEffect(activity, receiver) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                receiver.revoke()
                current = null
                phone = null
                candidates = emptyList()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            receiver.revoke()
            activity.lifecycle.removeObserver(observer)
        }
    }
    var savedOnPhone by remember { mutableStateOf(false) }
    val sourceId = phone?.id
    val token = current?.closeToken
    // Session-scoped foreground RPC only. No DataItem, listener service or background delivery.
    LaunchedEffect(sourceId, token) {
        if (sourceId == null || token == null) return@LaunchedEffect
        val owner = this
        val service = MessageClient.RpcService { source, path, bytes ->
            val result = TaskCompletionSource<ByteArray>()
            launch {
                if (path != CLOSE_PATH || !owner.isActive || current?.closeToken != token || phone?.id != sourceId) return@launch
                val ack = receiver.accept(source, sourceId, token, bytes, SystemClock.elapsedRealtime() - received,
                    activity.lifecycle.currentState == Lifecycle.State.RESUMED) ?: return@launch
                current = null
                candidates = emptyList()
                phone = null
                savedOnPhone = true
                notice = WorkoutNotice.SAVED
                result.trySetResult(ack)
            }.invokeOnCompletion { result.trySetResult("OFF".toByteArray()) }
            result.task
        }
        try {
            val messages = Wearable.getMessageClient(context)
            try {
                messages.addRpcService(service, CLOSE_PATH, sourceId).addOnSuccessListener {
                    if (!owner.isActive) runCatching { messages.removeRpcService(service) }
                }.await()
                awaitCancellation()
            } finally {
                runCatching { messages.removeRpcService(service) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // An unavailable receipt channel must not disable the existing phone controls.
        }
    }

    fun request(action: String? = null, offered: PhoneWorkoutStatus? = null) {
        if (busy || receiver.closed || activity.lifecycle.currentState != Lifecycle.State.RESUMED) return
        // A tap on an old button must never use a freshly refreshed set's ticket.
        if (action != null && offered !== current) return
        var message = if (action == null) "READ:$screen" else offered?.command(action) ?: return
        val selected = phone
        busy = true
        notice = null
        scope.launch {
            try {
                val response = withTimeoutOrNull(6_000L) {
                    val nearby = Wearable.getCapabilityClient(context)
                        .getCapability("openwatch_strength_phone_v1", CapabilityClient.FILTER_REACHABLE)
                        .await().nodes.filter { it.isNearby }
                    if (receiver.closed || activity.lifecycle.currentState != Lifecycle.State.RESUMED) return@withTimeoutOrNull null
                    val node = if (selected == null) nearby.singleOrNull() else nearby.find { it.id == selected.id }
                    if (node == null) {
                        candidates = nearby
                        phone = null
                        return@withTimeoutOrNull null
                    }
                    phone = node
                    candidates = emptyList()
                    val client = Wearable.getMessageClient(context)
                    val reply = client.sendRequest(node.id, PATH, message.toByteArray()).await()
                    // A v1 phone rejects an extended read as STALE. Only a read may fall back.
                    if (action == null && reply.contentEquals("STALE".toByteArray()) &&
                        !receiver.closed && activity.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        message = "READ"
                        client.sendRequest(node.id, PATH, message.toByteArray()).await()
                    } else reply
                }
                if (receiver.closed || activity.lifecycle.currentState != Lifecycle.State.RESUMED) return@launch
                val parsed = response?.let { PhoneWorkoutStatus.parse(it, message) }
                current = if (action == null) parsed else parsed?.copy(closeToken = offered?.closeToken)
                received = SystemClock.elapsedRealtime()
                now = received
                if (current == null) notice = when {
                    response?.decodeToString() == "REVOKED" -> WorkoutNotice.REVOKED
                    response?.decodeToString() == "STALE" -> WorkoutNotice.CHANGED
                    action != null -> WorkoutNotice.UNCERTAIN
                    candidates.size > 1 -> WorkoutNotice.MULTIPLE
                    phone == null -> WorkoutNotice.OFFLINE
                    else -> WorkoutNotice.ALLOW
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (receiver.closed) return@launch
                current = null
                notice = if (action != null) WorkoutNotice.UNCERTAIN
                    else WorkoutNotice.OFFLINE
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { request() }
    // Refresh only while the user is viewing this screen. Never retry a mutation.
    LaunchedEffect(received, busy) {
        val status = current ?: return@LaunchedEffect
        if (busy) return@LaunchedEffect
        val interval = if (status.mode == "REST") minOf(8_000L, status.restMs) else 8_000L
        while (SystemClock.elapsedRealtime() - received < interval) {
            delay(if (status.mode == "REST") 500L else interval)
            now = SystemClock.elapsedRealtime()
        }
        request()
    }
    val list = rememberScalingLazyListState(initialCenterItemScrollOffset = with(LocalDensity.current) { 6.dp.roundToPx() })
    val info = current
    ScreenScaffold(scrollState = list) { padding ->
        ScalingLazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                if (info == null) {
                    Text("Phone workout", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                } else ListHeader {
                    Text(info.exercise.ifBlank { "Phone workout" }, textAlign = TextAlign.Center)
                }
            }
            if (info != null) {
                info.receipt?.let { confirmation ->
                    item { Text(confirmation, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center) }
                }
                if (info.target.isNotEmpty()) item { Text(info.target, textAlign = TextAlign.Center) }
                val rest = ((info.restMs - (now - received)).coerceAtLeast(0L) + 999) / 1_000
                val action = when (info.mode) {
                    "START" -> "Start set"
                    "DONE" -> "Complete set"
                    "LOG" -> "Log set"
                    "REST" -> "Skip rest"
                    else -> null
                }
                if (action != null) {
                    item {
                        Button(
                            onClick = { request(if (info.mode == "REST") "SKIP" else info.mode, info) },
                            enabled = !busy && (info.mode != "REST" || rest > 0),
                            label = { Text(if (info.mode == "REST") "$action · ${rest}s" else action) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (info.mode == "REST" && rest > 0) item {
                        FilledTonalButton(onClick = { request("MORE", info) }, enabled = !busy,
                            label = { Text("Add 15 seconds") }, modifier = Modifier.fillMaxWidth())
                    }
                } else item {
                    Text(when (info.mode) {
                        "WAIT" -> "Reviewing on phone. Controls paused."
                        "FINISH" -> "All sets done. Save on your phone."
                        "EMPTY" -> "Add exercises on your phone."
                        "PAUSED" -> "Paused. Resume on your phone."
                        else -> "Check this set on your phone."
                    }, textAlign = TextAlign.Center)
                }
                if (info.sets.isNotEmpty()) item {
                    Text("${info.sets} sets logged", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            } else item {
                val state = notice ?: WorkoutNotice.SEARCH
                WatchMessage(if (savedOnPhone) WristMark.SAVED else WristMark.PHONE, state.title, state.hint)
            }
            if (candidates.size > 1) candidates.forEach { node ->
                item {
                    FilledTonalButton(onClick = { phone = node; request() }, enabled = !busy,
                        label = { Text(node.displayName) }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (!savedOnPhone) item {
                WatchAction(if (busy) "Checking…" else "Refresh", enabled = !busy, primary = info == null) {
                    request()
                }
            }
            item { WatchAction(if (savedOnPhone) "Done" else "Back", primary = savedOnPhone, click = close) }
        }
    }
}

private enum class WorkoutNotice(val title: String, val hint: String?) {
    SEARCH("Finding phone…", null),
    OFFLINE("No phone nearby", "Start on your phone."),
    ALLOW("Allow access", "On your phone, tap More → Watch controls."),
    MULTIPLE("Choose your phone", null),
    SAVED("Saved on phone", "Watch controls ended."),
    REVOKED("Access ended", "Allow controls again on your phone."),
    CHANGED("Workout changed", "Refresh before retrying."),
    UNCERTAIN("No confirmation", "Check your phone before retrying."),
}
