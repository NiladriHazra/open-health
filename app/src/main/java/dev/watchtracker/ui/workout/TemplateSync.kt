package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.CheckCircle
import dev.watchtracker.ui.components.ChartNote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.wearable.Node
import dev.watchtracker.data.watch.TemplateTransfer
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Own the pending receipt above the lazy row and the sheet. Rotation must not
// cancel the wait after a library replacement has already left the phone.
internal class TemplateSyncModel : ViewModel() {
    var open by mutableStateOf(false)
    var watches by mutableStateOf(emptyList<Node>())
        private set
    var selected by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var needsRefresh by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun select(node: String) {
        if (busy || loading || selected == node || watches.none { it.id == node }) return
        selected = node
        message = null
    }

    fun refresh(context: Context) {
        if (busy || loading) return
        loading = true
        needsRefresh = false
        message = null
        val previous = selected
        selected = null
        watches = emptyList()
        viewModelScope.launch {
            try {
                val found = withTimeoutOrNull(8000L) { TemplateTransfer.watches(context) }
                if (found == null) {
                    message = "Watch search timed out. Check the connection and try again."
                } else {
                    watches = found
                    selected = found.firstOrNull { it.id == previous }?.id ?: found.singleOrNull()?.id
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Couldn’t reach Wear OS. Check the connection and try again."
            } finally {
                loading = false
            }
        }
    }

    fun send(context: Context, routines: List<Routine>) {
        val node = selected ?: return
        if (busy || loading || needsRefresh || watches.none { it.id == node }) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                val result = TemplateTransfer.transfer(context, node, routines)
                message = result.message
                needsRefresh = result.checkConnection
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                needsRefresh = true
                message = "Sync wasn’t confirmed. Check your watch and try again."
            } finally {
                busy = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemplateSync(routines: List<Routine>, preview: Boolean, entry: @Composable (() -> Unit) -> Unit) {
    val context = LocalContext.current.applicationContext
    val model: TemplateSyncModel = viewModel(key = if (preview) "preview-templates" else "watch-templates")
    val busy = model.busy
    entry {
        if (!preview) model.refresh(context)
        model.open = true
    }
    if (!model.open) return
    val selected = model.selected
    val receipt by produceState<Pair<String, Long>?>(null, selected, busy) {
        if (selected == null || preview) value = null
        else if (!busy) value = selected to TemplateTransfer.lastConfirmed(context, selected)
    }
    val last = receipt?.takeIf { it.first == selected }?.second ?: 0L
    TransferSheet(
        watches = model.watches.map { TransferWatch(it.id, it.displayName) },
        selected = selected, routineCount = routines.size, last = last, loading = model.loading, busy = busy,
        needsRefresh = model.needsRefresh, message = model.message, sample = preview,
        close = { model.open = false }, choose = model::select,
        refresh = { if (!preview) model.refresh(context) },
        send = { if (!preview) model.send(context, routines) },
    )
}

internal data class TransferWatch(val id: String, val displayName: String)

internal enum class TransferStatus(val label: String) {
    SEARCHING("Looking for watches…"), SENDING("Syncing…"), RETRY("Check connection"),
    DISCONNECTED("Disconnected"), CHOOSE("Choose a watch"), CONNECTED("Connected"),
}

internal fun transferStatus(
    watches: List<TransferWatch>, selected: String?, loading: Boolean, busy: Boolean,
    needsRefresh: Boolean, message: String?,
): TransferStatus = when {
    loading -> TransferStatus.SEARCHING
    busy -> TransferStatus.SENDING
    needsRefresh || (watches.isEmpty() && message != null) -> TransferStatus.RETRY
    watches.isEmpty() -> TransferStatus.DISCONNECTED
    watches.none { it.id == selected } -> TransferStatus.CHOOSE
    else -> TransferStatus.CONNECTED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferSheet(
    watches: List<TransferWatch>, selected: String?, routineCount: Int, last: Long,
    loading: Boolean, busy: Boolean, needsRefresh: Boolean, message: String?, sample: Boolean,
    close: () -> Unit, choose: (String) -> Unit, refresh: () -> Unit, send: () -> Unit,
) {
    var confirmClear by remember(selected, routineCount) { mutableStateOf(false) }
    val pending by rememberUpdatedState(busy)
    val status = transferStatus(watches, selected, loading, busy, needsRefresh, message)
    val connected = status == TransferStatus.CONNECTED
    val reachable = connected || status == TransferStatus.CHOOSE
    OpenHealthBottomSheet(
        onDismissRequest = { if (!busy) close() },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true, confirmValueChange = { !pending || it != SheetValue.Hidden }),
        containerColor = Palette.surface,
        contentColor = Palette.textPrimary,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (sample) {
                Text("Preview · No transfer", Modifier.fillMaxWidth().background(Palette.surfaceHigh,
                    RoundedCornerShape(14.dp)).padding(12.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            }
            Text("Last sync", style = MaterialTheme.typography.titleMedium)
            Text(if (last > 0L) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last)) else "—",
                style = MaterialTheme.typography.headlineSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading || busy) ActivityIndicator(Modifier.size(20.dp), Palette.textSecondary)
                else Icon(if (connected) Icons.Default.CheckCircle else Icons.Default.Watch, null,
                    Modifier.size(20.dp), tint = if (connected) Palette.good else Palette.textSecondary)
                Text(status.label, style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Palette.divider)
            when {
                loading -> Unit
                watches.isEmpty() -> if (message == null) {
                    Text("How to connect", style = MaterialTheme.typography.titleMedium)
                    Text(if (sample) "No watch in this preview"
                        else "Open Health must be on your paired watch.",
                        color = Palette.textSecondary)
                }
                else -> {
                    if (watches.size == 1) {
                        Text(watches.first().displayName, style = MaterialTheme.typography.titleMedium)
                    } else Column(Modifier.selectableGroup()) {
                        watches.forEach { watch ->
                            val chosen = selected == watch.id
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(chosen, enabled = !busy && reachable, role = Role.RadioButton) {
                                    choose(watch.id)
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = chosen, onClick = null, enabled = !busy && reachable)
                                Text(watch.displayName, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                    if (routineCount == 0) {
                        Text("Clearing removes all watch routines.", color = Palette.textSecondary)
                    } else ChartNote("Sync replaces watch routines",
                        "Keep Open Health open on both devices. Only routines transfer. Notes and history stay on this phone.")
                }
            }
            message?.let { Text(it, color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium) }
            if (!loading && !busy && !sample) {
                TextButton(onClick = refresh) { Text("Refresh watches") }
            }
            Button(
                onClick = { if (routineCount == 0) confirmClear = true else send() },
                enabled = !busy && !loading && connected, busy = busy,
                modifier = Modifier.ownRow().heightIn(min = 42.dp), ink = Palette.surface) {
                StatusText(when {
                    busy -> "Waiting for watch…"
                    !connected -> "Sync to watch"
                    sample -> "Simulate sync"
                    routineCount == 0 -> "Clear watch templates"
                    routineCount == 1 -> "Sync 1 routine"
                    else -> "Sync $routineCount routines"
                })
            }
        }
    }
    if (confirmClear && routineCount == 0 && connected && !busy) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear watch templates?") },
        text = { Text("Remove all saved templates from ${watches.find { it.id == selected }?.displayName}.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; send() }, destructive = true) { Text("Clear templates") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}
