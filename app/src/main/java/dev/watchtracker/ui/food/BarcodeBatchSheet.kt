package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.BarcodeResult
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.ProductBarcode
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject

private val scanSaver = listSaver<List<FoodEntry>, String>(
    save = { items -> items.map { FoodStore.encode(it).toString() } },
    restore = { items -> items.map { FoodStore.decode(JSONObject(it)) } },
)

/** Camera and manual entry share one lookup. Only confirmed rows leave this sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BarcodeBatchSheet(
    source: IngredientBarcodes,
    existing: List<String>,
    close: () -> Unit,
    initialBatch: List<FoodEntry>? = null, initialManual: Boolean = false,
    initialDigits: String = "",
    // The main food log already handles missing products and full label details for a single code.
    onSingleCode: ((String) -> Unit)? = null,
    lookupNote: String = "Product lookup by Open Food Facts.",
    accept: (List<FoodEntry>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var batch by rememberSaveable(stateSaver = scanSaver) { mutableStateOf(initialBatch.orEmpty()) }
    var multi by rememberSaveable { mutableStateOf(initialBatch != null) }
    var manual by rememberSaveable { mutableStateOf(initialManual) }
    var scanning by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by rememberSaveable { mutableStateOf<String?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var switchMode by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(initialDigits) }
    val busy = scanning || pending != null
    fun dismiss() {
        if (batch.isEmpty()) close() else discard = true
    }
    fun submit(code: String) {
        if (pending != null) return
        error = null
        retry = null
        val digits = ProductBarcode.digits(code)
        when {
            !ProductBarcode.valid(digits) -> error = "No product barcode found. Try manual entry."
            (existing + batch.mapNotNull { it.barcode }).any { barcodeKey(it) == barcodeKey(digits) } ->
                error = "Already selected. Adjust the portion in review."
            !multi && onSingleCode != null -> onSingleCode(digits)
            else -> pending = digits
        }
    }
    fun scan() {
        if (scanning || pending != null) return
        scanning = true
        retry = null
        error = null
        scope.launch {
            try {
                val result = source.camera(context)
                if (result.isNullOrBlank()) error = "Scanner unavailable. Enter the barcode manually."
                else submit(result)
            } catch (cancelled: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (_: Exception) {
                error = "Scanner unavailable. Enter the barcode manually."
            } finally {
                scanning = false
            }
        }
    }
    LaunchedEffect(pending) {
        val code = pending ?: return@LaunchedEffect
        val result = try {
            source.lookup(code)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            BarcodeResult.Offline(code)
        }
        currentCoroutineContext().ensureActive()
        if (pending != code) return@LaunchedEffect
        pending = null
        val entry = (result as? BarcodeResult.Found)?.product?.ingredientEntry()
        when {
            entry == null -> {
                error = result.problem()
                if (result is BarcodeResult.Offline) retry = code
            }
            entry.barcode?.let(::barcodeKey) != barcodeKey(code) -> error = "The returned product code didn’t match."
            else -> {
                manual = false
                draft = ""
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                if (multi) batch = batch + entry else accept(listOf(entry))
            }
        }
    }

    if (discard || switchMode) AlertDialog(
        onDismissRequest = { discard = false; switchMode = false },
        title = { Text("Discard scanned items?") },
        text = { Text(if (switchMode) "Switching to single scan clears this batch." else "These items haven’t been added yet.") },
        confirmButton = { TextButton(onClick = {
            if (switchMode) {
                batch = emptyList()
                switchMode = false
                multi = false
                error = null
                retry = null
            } else close()
        }, destructive = true) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false; switchMode = false }) { Text("Keep scanning") } })
    OpenHealthBottomSheet(onDismissRequest = ::dismiss, containerColor = Color.Black,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { target ->
                if (target == SheetValue.Hidden && batch.isNotEmpty()) { discard = true; false } else true
            })) {
        DarkGlass(Color.Black) {
        BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(.96f).navigationBarsPadding()) {
            // Keep all actions reachable on short displays and when large fonts need another line.
            val compact = maxHeight < 580.dp || LocalDensity.current.fontScale > 1.35f
            Column(Modifier.fillMaxSize().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                GlassIconButton(onClick = ::dismiss, modifier = Modifier.align(Alignment.Start)) {
                    Icon(Icons.Outlined.Close, "Close scanner", tint = Color.White)
                }
                Column(Modifier.fillMaxWidth().then(if (compact) Modifier.padding(vertical = 14.dp)
                    else Modifier.weight(1f).verticalScroll(rememberScrollState())),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Scan barcode", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text("Use your camera or enter the number below the bars.",
                        Modifier.widthIn(max = 300.dp), color = Color(0xFFE3E3E6),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(if (compact) 16.dp else 30.dp))
                    ScanTarget(scanning, pending != null, batch.isNotEmpty(), ::scan)
                    Spacer(Modifier.height(12.dp))
                    Text(lookupNote, color = Color(0xFFB4B4BD),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    error?.takeUnless { manual }?.let { message ->
                        Text(message, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            color = Color(0xFFFFB5A8), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                        retry?.let { code -> TextButton(onClick = { submit(code) }, enabled = !busy) {
                            Text("Retry lookup", color = Color.White)
                        } }
                    }
                }
                if (multi) {
                    ScanTray(batch, busy) { item ->
                        batch = batch - item
                        error = null
                        retry = null
                    }
                    Spacer(Modifier.height(18.dp))
                    Button({ accept(batch) }, Modifier.ownRow().heightIn(min = 42.dp),
                        enabled = !busy && batch.isNotEmpty(), tint = Color.White, ink = Color.Black) {
                        Text(if (batch.isEmpty()) "Continue" else "Continue · ${batch.size}", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val button = Modifier.weight(1f).heightIn(min = 46.dp)
                    val padding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                    GlassButton({
                        if (batch.isNotEmpty()) switchMode = true
                        else { multi = !multi; error = null; retry = null }
                    }, button, enabled = !busy, contentPadding = padding) {
                        Icon(if (multi) Icons.Outlined.QrCodeScanner else Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (multi) "Single scan" else "Multi-scan", textAlign = TextAlign.Center)
                    }
                    GlassButton({ error = null; retry = null; manual = true }, button,
                        enabled = !busy, contentPadding = padding) {
                        Icon(Icons.Outlined.Dialpad, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Manual")
                    }
                }
            }
        }
        }
    }
    if (manual) BarcodeEntrySheet(
        initial = draft, onClose = { manual = false; pending = null; error = null; retry = null },
        onLookup = ::submit, camera = source.camera, pending = pending != null, failure = error,
        embedded = true,
    )
}

/** Launches the system scanner on tap. No camera permission, preview stream or photos in the app. */
@Composable
private fun ScanTarget(scanning: Boolean, pending: Boolean, more: Boolean, scan: () -> Unit) {
    val busy = scanning || pending
    Box(Modifier.widthIn(max = 390.dp).fillMaxWidth().aspectRatio(2f).clip(RoundedCornerShape(22.dp))
        .clickable(enabled = !busy, role = Role.Button, onClick = scan), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().padding(2.dp)) {
            val radius = 21.dp.toPx()
            val diameter = 2 * radius
            val tail = 16.dp.toPx()
            val width = 3.dp.toPx()
            val w = size.width
            val h = size.height
            drawRoundRect(Color.White.copy(alpha = .35f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius),
                style = Stroke(1.dp.toPx()))
            repeat(4) { corner ->
                val right = corner == 0 || corner == 3
                val bottom = corner < 2
                val x = if (right) w else 0f
                val y = if (bottom) h else 0f
                val dx = if (right) -1f else 1f
                val dy = if (bottom) -1f else 1f
                drawArc(Color.White, 90f * corner, 90f, false,
                    Offset(if (right) w - diameter else 0f, if (bottom) h - diameter else 0f),
                    Size(diameter, diameter), style = Stroke(width))
                drawLine(Color.White, Offset(x, y + dy * radius), Offset(x, y + dy * (radius + tail)), width, StrokeCap.Round)
                drawLine(Color.White, Offset(x + dx * radius, y), Offset(x + dx * (radius + tail), y), width, StrokeCap.Round)
            }
        }
        Row(Modifier.background(Color(0xFF202023), CircleShape).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!busy) Icon(Icons.Outlined.CameraAlt, null, Modifier.size(19.dp), tint = Color.White)
            StatusText(when {
                pending -> "Looking up…"
                scanning -> "Opening camera…"
                more -> "Scan next"
                else -> "Open camera"
            }, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ScanTray(batch: List<FoodEntry>, busy: Boolean, remove: (FoodEntry) -> Unit) {
    val tray = rememberLazyListState()
    LaunchedEffect(batch.lastOrNull()?.id) { if (batch.isNotEmpty()) tray.animateScrollToItem(batch.lastIndex) }
    LazyRow(Modifier.fillMaxWidth(), state = tray, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (batch.isEmpty()) item {
            Box(Modifier.size(78.dp).background(Color(0xFF222225), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.QrCodeScanner, null, tint = Color(0xFFB4B4BD))
            }
        }
        items(batch, key = { it.id }) { item ->
            Box(Modifier.width(148.dp).background(Color(0xFF222225), RoundedCornerShape(18.dp))) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FoodThumb(item, null, compact = true)
                    Text(item.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge)
                    Text("${item.portion} · ${kcalText(item.kcal)} kcal", color = Color(0xFFCDCDD5),
                        style = MaterialTheme.typography.bodySmall)
                }
                IconButton(enabled = !busy, onClick = { remove(item) }, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Outlined.Close, "Remove ${item.name}", Modifier.size(18.dp), tint = Color.White)
                }
            }
        }
    }
}
