package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private class CopyPanel(val store: NutritionCopyStore?, sampleEnabled: Boolean) {
    var options by mutableStateOf(store?.options() ?: CopyOptions(enabled = sampleEnabled, micros = sampleEnabled))
    var access by mutableStateOf(if (store == null) CopyAccess.GRANTED else CopyAccess.CHECKING)
    var notice by mutableStateOf<String?>(null)
    var refresh by mutableIntStateOf(0)
    var asking by mutableStateOf(false)
    var busy by mutableStateOf(false)
    val enabled get() = options.enabled && access == CopyAccess.GRANTED

    fun change(next: CopyOptions) {
        if (store?.current() == false) return
        notice = null
        store?.set(next)
        options = next
    }
}

@Composable
private fun rememberCopyPanel(preview: Boolean, sampleEnabled: Boolean): CopyPanel {
    val app = LocalContext.current.applicationContext
    val accounts = remember(preview, app) { if (preview) null else AccountStore(app) }
    val account = accounts?.account?.collectAsState()?.value
    val panel = remember(accounts, account, sampleEnabled) {
        CopyPanel(accounts?.let { NutritionCopyStore(app, it, account) }, sampleEnabled)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = panel.store ?: return panel
    LaunchedEffect(panel, lifecycle, panel.refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val access = store.access()
            if (store.current()) {
                panel.access = access
                if (access == CopyAccess.DENIED && panel.options.enabled) {
                    panel.change(panel.options.copy(enabled = false))
                    panel.notice = "Write access is off. Your saved foods haven’t changed."
                }
            }
        }
    }
    return panel
}

/** A permission result can enable the controls. Only a later, separate tap can write a record. */
@Composable
private fun rememberEnableCopies(panel: CopyPanel): () -> Unit {
    val store = panel.store ?: return { panel.change(panel.options.copy(enabled = true)) }
    val permission = NutritionCopyStore.permission
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (panel.asking && store.current()) {
            panel.asking = false
            if (permission in granted) panel.change(panel.options.copy(enabled = true))
            else panel.notice = "Write access wasn’t granted. You can manage access in Health Connect."
            panel.refresh++
        }
    }
    return {
        if (store.current()) {
            if (panel.access == CopyAccess.GRANTED) panel.change(panel.options.copy(enabled = true))
            else {
                panel.asking = true
                runCatching { request.launch(setOf(permission)) }.onFailure {
                    panel.asking = false
                    panel.notice = "Couldn’t open Health Connect."
                }
            }
        }
    }
}

@Composable
internal fun FoodCopyControls(preview: Boolean, sampleEnabled: Boolean) {
    val panel = rememberCopyPanel(preview, sampleEnabled)
    key(panel) { CopySettings(panel) }
}

@Composable
private fun CopySettings(panel: CopyPanel) {
    val context = LocalContext.current
    val enable = rememberEnableCopies(panel)
    val unavailable = panel.access == CopyAccess.UNAVAILABLE
    DisplaySwitch("Allow food copies", "Review each food before copying.",
        checked = panel.enabled, enabled = !panel.asking && !unavailable && panel.access != CopyAccess.CHECKING) {
        if (it) enable() else panel.change(panel.options.copy(enabled = false))
    }
    if (panel.enabled) NutrientChoices(panel)
    CopyNote(when {
        panel.store == null -> "Sample settings only. No data is shared."
        panel.notice != null -> panel.notice.orEmpty()
        unavailable -> "Health Connect isn’t available on this device."
        else -> "Reads are separate. Existing copies and permissions stay in place."
    })
    if (panel.store != null) {
        TextButton(onClick = {
            val intents = if (unavailable) listOf(HealthConnectSource.installIntent())
                else HealthConnectSource.manageAppIntents(context, context.packageName)
            if (!intents.any { runCatching { context.startActivity(it) }.isSuccess }) {
                panel.notice = "Couldn’t open Health Connect settings."
            }
        }) { Text(if (unavailable) "Get Health Connect" else "Manage access", color = Palette.accent) }
    }
}

@Composable
private fun NutrientChoices(panel: CopyPanel) {
    DisplaySwitch("Calories and macros", "Calories, protein, carbs and fat", panel.options.macros) {
        panel.change(panel.options.copy(macros = it))
    }
    DisplaySwitch("Micronutrients", "Vitamins, minerals and sodium", panel.options.micros) {
        panel.change(panel.options.copy(micros = it))
    }
    if (!panel.options.macros && !panel.options.micros) CopyNote("Choose at least one group to copy.")
}

@Composable
private fun CopyNote(text: String) {
    Text(text, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodCopySheet(entry: FoodEntry, zone: ZoneId, preview: Boolean, close: () -> Unit) {
    val panel = rememberCopyPanel(preview, sampleEnabled = true)
    val original = remember { panel }
    if (original !== panel) {
        LaunchedEffect(Unit) { close() }
        return
    }
    var receipt by remember(panel, entry) { mutableStateOf(panel.store?.receipt(entry) ?: CopyReceipt()) }
    OpenHealthBottomSheet(onDismissRequest = { if (!panel.busy) close() }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !panel.busy })) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(close, enabled = !panel.busy) { Icon(Icons.Outlined.Close, "Close copy review", tint = Palette.textPrimary) }
            Text("Health Connect", Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Spacer(Modifier.width(48.dp))
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val clock = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
            val time = entry.time.atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, yyyy · $clock"))
            Text(entry.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
            CopyNote("${entry.meal.label} · $time")
            when {
                receipt.blocked -> CopyNote("This food can’t be copied from this profile.")
                panel.access == CopyAccess.CHECKING -> StatusText("Checking write access…", color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                !panel.enabled -> {
                    CopySettings(panel)
                    if (receipt.canRemove) CopyNote("To remove this copy, allow food copies or use Health Connect.")
                }
                else -> ReviewFoodCopy(panel, entry, zone, receipt, close) {
                    receipt = panel.store?.receipt(entry) ?: CopyReceipt()
                }
            }
        }
    }
}

@Composable
private fun ReviewFoodCopy(
    panel: CopyPanel, entry: FoodEntry, zone: ZoneId, receipt: CopyReceipt,
    close: () -> Unit, reload: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var result by remember(panel.options) { mutableStateOf<CopyResult?>(null) }
    val store = panel.store
    val options = panel.options
    val copy = remember(entry, options) { entry.nutritionCopy(options) }
    fun submit(remove: Boolean) {
        if (panel.busy || store == null || !store.current()) return
        panel.busy = true
        result = null
        scope.launch {
            try {
                val outcome = store.confirm(entry, zone, options, receipt, remove) {
                    lifecycle.currentState == Lifecycle.State.RESUMED
                }
                if (store.current()) {
                    reload()
                    result = outcome
                    if (outcome == CopyResult.NO_PERMISSION) panel.refresh++
                }
            } finally {
                panel.busy = false
            }
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Values to copy", Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        GlassTextButton({ editing = !editing }, enabled = !panel.busy, prominent = true) { Text(if (editing) "Done" else "Choose nutrients") }
    }
    if (editing) {
        NutrientChoices(panel)
        CopyNote("Saved for future reviews.")
    }
    if (copy == null) CopyNote("No amounts above zero for the selected nutrients.")
    else Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        copy.amounts.forEach { amount ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(amount.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Text("${amountText(amount.value)} ${amount.unit}", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            }
        }
    }
    CopyNote("Apps with nutrition access can read the meal type, time and values. Names and photos stay private.")
    CopyNote("Later edits and deletions won’t change this copy.")
    if (receipt.canRemove) CopyNote(if (receipt.pending) "A previous copy wasn’t confirmed. Check Health Connect before retrying."
        else "Replacing includes only the values above. A copy removed in Health Connect will be created again.")
    if (store == null) CopyNote("Preview only. Nothing will be copied.")
    val future = store != null && entry.time >= Instant.now()
    if (future) CopyNote("You can copy this item after its logged time.")
    result?.let { outcome ->
        val message = when (outcome) {
            CopyResult.SAVED -> "Saved to Health Connect."
            CopyResult.REMOVED -> "Copy removed. Your food log hasn’t changed."
            CopyResult.CHANGED -> "The item or settings changed. Reopen this food to review it."
            CopyResult.NO_PERMISSION -> "Couldn’t confirm write access. Check Health Connect."
            CopyResult.UNCONFIRMED -> "Couldn’t confirm the change. Check Health Connect before retrying."
        }
        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Palette.textPrimary,
            style = MaterialTheme.typography.bodyMedium)
    }
    val complete = result == CopyResult.SAVED || result == CopyResult.REMOVED
    Button({ if (complete) close() else submit(false) }, modifier = Modifier.ownRow().heightIn(min = 42.dp),
        busy = panel.busy, enabled = !panel.busy && !editing && (complete || (!future && copy != null && store != null))) {
        StatusText(when {
            panel.busy -> "Working…"
            complete -> "Done"
            receipt.canRemove -> "Replace copy"
            else -> "Copy to Health Connect"
        })
    }
    if (receipt.canRemove) TextButton({ removing = true }, Modifier.fillMaxWidth(), enabled = !panel.busy, destructive = true) {
        Text("Remove copy")
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text("Remove this copy?") },
        text = { Text("Only this item’s Health Connect copy will be removed. Your food log stays as it is.") },
        dismissButton = { TextButton({ removing = false }) { Text("Cancel") } },
        confirmButton = { TextButton({ removing = false; submit(true) }, destructive = true) { Text("Remove copy") } })
}
