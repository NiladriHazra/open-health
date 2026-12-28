package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.ProductBarcode
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

internal suspend fun readProductBarcode(context: Context): String? =
    GmsBarcodeScanning.getClient(context).startScan().await().rawValue

/** Both food logging and ingredient selection offer the same manual fallback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BarcodeEntrySheet(
    initial: String,
    scannerUnavailable: Boolean = false,
    onClose: () -> Unit,
    onScan: (() -> Unit)? = null,
    onLookup: (String) -> Unit,
    camera: suspend (Context) -> String? = ::readProductBarcode,
    pending: Boolean = false,
    failure: String? = null,
    embedded: Boolean = false,
) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    var checked by rememberSaveable(initial) { mutableStateOf(initial.isNotEmpty()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(scannerUnavailable) }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = pending || scanning
    val digits = ProductBarcode.digits(text)
    val valid = ProductBarcode.valid(digits)
    val error = when {
        valid && digits == submitted && !busy && !unavailable -> failure
        valid || text.isEmpty() -> null
        digits.any { it !in '0'..'9' } -> "Enter only the numbers below the bars."
        !checked && digits.length < 14 -> null
        digits.length !in setOf(8, 12, 13, 14) -> "Use an 8, 12, 13 or 14 digit barcode."
        else -> "Check the number against the package."
    }
    OpenHealthBottomSheet(
        onDismissRequest = onClose,
        containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        val focus = LocalFocusManager.current
        val field = remember { FocusRequester() }
        LaunchedEffect(Unit) { field.requestFocus() }
        fun submit() {
            checked = true
            if (valid && !busy) {
                focus.clearFocus()
                submitted = digits
                unavailable = false
                onLookup(digits)
            }
        }
        fun scan() {
            if (busy) return
            focus.clearFocus()
            if (onScan != null) return onScan()
            scope.launch {
                scanning = true
                unavailable = false
                try {
                    val code = ProductBarcode.digits(camera(context).orEmpty())
                    if (code.length in 1..14 && code.all { it in '0'..'9' }) {
                        text = code
                        checked = true
                        if (ProductBarcode.valid(code)) {
                            submitted = code
                            onLookup(code)
                        }
                    } else unavailable = true
                } catch (cancelled: CancellationException) {
                    // Camera dismissal keeps the current digits. Leaving the sheet cancels the job.
                    currentCoroutineContext().ensureActive()
                } catch (_: Exception) {
                    unavailable = true
                } finally {
                    scanning = false
                }
            }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                GlassTextButton(onClose) { Text("Cancel") }
                Text("Enter barcode", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                TextButton(onClick = { submit() }, enabled = valid && !busy) {
                    if (busy) ActivityIndicator(Modifier.size(20.dp), color = Palette.accent)
                    else Text(if (failure != null && submitted == digits) "Retry" else if (embedded) "Add" else "Look up",
                        color = if (valid) Palette.accent else Palette.textMuted)
                }
            }
            if (unavailable) Text("Scanner unavailable. Type the number instead.",
                Modifier.padding(bottom = 8.dp), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            TextField(text, {
                text = it
                unavailable = false
                checked = false
            }, Modifier.fillMaxWidth().focusRequester(field), singleLine = true, readOnly = busy,
                label = { Text("Barcode number") },
                placeholder = { Text("0000000000000") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                isError = error != null,
                supportingText = {
                    Text(error ?: if (text.isNotEmpty() && !valid) "Enter 8, 12, 13 or 14 digits, including the check digit."
                        else "Look up this number on Open Food Facts.")
                })
            if (!embedded) TextButton({ scan() }, Modifier.fillMaxWidth(), enabled = !busy) {
                Icon(Icons.Outlined.QrCodeScanner, null, tint = Palette.textPrimary)
                Spacer(Modifier.width(8.dp))
                Text(if (unavailable) "Retry scanner" else "Scan with camera", color = Palette.textPrimary)
            }
        }
    }
}
