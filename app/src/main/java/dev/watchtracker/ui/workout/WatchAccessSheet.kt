package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.LoadingRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.google.android.gms.wearable.Node
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun WatchAccessLine(access: WatchAccess, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.Watch, null, Modifier.size(20.dp), tint = Palette.textSecondary)
        Text(access.issue ?: if (access.ready) "Watch controls allowed · ${access.node?.displayName.orEmpty()}"
            else "Enabling watch controls…", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = Palette.textSecondary)
        if (access.node == null) TextButton(open) { Text("Review") }
        else TextButton({ access.select(null) }) { Text("Stop") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchAccessSheet(access: WatchAccess, preview: Boolean, close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var refresh by remember { mutableIntStateOf(0) }
    var nodes by remember { mutableStateOf<List<Node>?>(null) }
    var choice by remember { mutableStateOf<Node?>(null) }
    var failed by remember { mutableStateOf(false) }
    val active = access.node
    LaunchedEffect(refresh, active, preview) {
        if (active != null) return@LaunchedEffect
        choice = null
        nodes = null
        failed = false
        if (preview) nodes = emptyList() else {
            val available = try { withTimeoutOrNull(6_000) { nearbyStrengthWatches(context) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
            failed = available == null
            nodes = available.orEmpty()
            choice = available?.singleOrNull()
        }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Watch controls", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text("This phone records your workout. An allowed watch can see the next exercise, targets and set count, log sets and adjust rest.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            if (active != null) {
                WatchAccessLine(access) {}
            } else {
                access.issue?.let { Text(it, color = Palette.critical) }
                when {
                    nodes == null -> LoadingRow("Looking for watches…")
                    nodes.isNullOrEmpty() -> {
                        Text(when {
                            preview -> "Preview · Watch search is off"
                            failed -> "Couldn’t check for watches."
                            else -> "No compatible watch nearby"
                        },
                            color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                        Text("Install the latest Open Health on your paired Wear OS watch and keep it near this phone.",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    else -> nodes.orEmpty().forEach { watch ->
                        Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) { choice = watch },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(choice?.id == watch.id, onClick = null)
                            Text(watch.displayName, Modifier.padding(12.dp), color = Palette.textPrimary)
                        }
                    }
                }
                if (!preview && nodes != null) TextButton({ refresh++ }) { Text("Check again") }
            }
            Text("Open Phone workout on the watch. Access ends when you leave the workout, lock the phone or disconnect.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            if (active == null) Button(
                onClick = { choice?.let { access.select(it); close() } }, enabled = !preview && choice != null,
                modifier = Modifier.ownRow().heightIn(min = 42.dp)) { Text("Allow for this workout") }
            TextButton(close, Modifier.fillMaxWidth()) { Text(if (active == null) "Keep using phone" else "Done") }
        }
    }
}
