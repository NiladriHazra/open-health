package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.watchtracker.BuildConfig
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.CloudException
import dev.watchtracker.data.cloud.SupportRequest
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.components.rememberCameraAction
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.Base64
import java.util.UUID

internal enum class ReportType(val label: String, val category: String) {
    BUG("Report a bug", "Bug report"),
    TEMPLATE("Report a template issue", "Template issue"),
    FEATURE("Request a feature", "Feature request");

    val wire = name.lowercase(Locale.ROOT)
}

/** Only the signed-out external sharing path uses this formatted text. */
internal fun reportText(type: ReportType, text: String, version: String?): String? {
    if (text.isBlank() || text.length > 2000 || '\u0000' in text) return null
    return buildString {
        append("Open Health · ").append(type.label).append("\n\n").append(text.trim())
        if (!version.isNullOrBlank()) append("\n\nApp version ").append(version)
    }
}

/** A repeated review of unchanged content keeps the same server idempotency key. */
internal fun reportRevision(type: ReportType, text: String, version: String?, photo: String?): String {
    val content = listOf(type.wire, text.trim(), version.orEmpty(), photo.orEmpty()).joinToString("\u0000")
    return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(content.toByteArray()))
}

private fun failureMessage(error: Exception) = when ((error as? CloudException)?.status) {
    400, 413 -> "Check your description or replace the photo, then review again."
    401, 403 -> "Sign in again to send a report."
    409 -> "This reference is already in use. Edit your report before sending."
    429 -> "Too many reports. Please wait a little and retry."
    else -> "Receipt unconfirmed. Retry this report to check again."
}

@Composable
internal fun TemplateReportLink(preview: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton({ open = true }, Modifier.fillMaxWidth()) {
        Text("Report a template issue", color = Palette.textSecondary)
    }
    if (open) SupportReport(ReportType.TEMPLATE, preview, close = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupportReport(
    type: ReportType, preview: Boolean, initial: String = "", pick: Boolean = false,
    sample: Boolean = false, review: Boolean = false, previewSelected: Boolean = false,
    previewReceipt: Boolean = false, previewGuest: Boolean = false, previewRetry: Boolean = false, close: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val cloud = remember(preview, app) { if (preview) null else Cloud.get(app) }
    val session = cloud?.connectorScope?.collectAsState()?.value
    val partition = rememberSaveable { session?.partition.orEmpty() }
    val direct = if (preview) !previewGuest && !previewSelected else session?.signedIn == true
    var text by rememberSaveable { mutableStateOf(initial) }
    var includeVersion by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(review) }
    var selected by rememberSaveable { mutableStateOf(preview && review && previewSelected) }
    val chooser = remember(app, preview, direct) {
        if (preview || direct) null else ReportChooser(app) { selected = true }
    }
    DisposableEffect(chooser) { onDispose { chooser?.cancel() } }
    var menu by remember { mutableStateOf(pick) }
    var error by remember { mutableStateOf(if (preview && previewRetry) "Sample retry · Receipt unconfirmed." else null) }
    // Keep a reference only to the private, flattened JPEG across recreation, never the picker URI.
    var photoName by rememberSaveable { mutableStateOf<String?>(null) }
    var image by remember { mutableStateOf<SupportScreenshot?>(null) }
    var fixture by rememberSaveable { mutableStateOf(preview && sample) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var operation by remember { mutableStateOf(if (!preview && photoName != null) "Preparing photo…" else null) }
    var attempted by rememberSaveable { mutableStateOf<String?>(null) }
    var reportId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var receivedAt by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = operation != null
    val version = BuildConfig.VERSION_NAME.takeIf { includeVersion }
    val body = reportText(type, text, version)
    val revision = remember(confirming, type, text, version, photoName) {
        if (confirming) reportRevision(type, text, version, photoName) else null
    }
    val retry = attempted != null && attempted == revision || (preview && previewRetry)
    val sampleReceipt = preview && previewReceipt
    val complete = receivedAt != null || sampleReceipt

    fun discardPhoto() {
        image?.file?.delete()
        image = null
        photoName = null
        fixture = false
    }
    fun dismiss() {
        if (operation != null) return
        discardPhoto()
        close()
    }
    if (!preview && partition != session?.partition) {
        // A different account must never see, confirm or retry this draft.
        LaunchedEffect(Unit) {
            discardPhoto()
            android.widget.Toast.makeText(app, "Your session changed. Open a new report to continue.",
                android.widget.Toast.LENGTH_LONG).show()
            close()
        }
        return
    }

    fun readImage(uri: Uri, temporary: File? = null) {
        error = null
        operation = "Preparing photo…"
        scope.launch {
            try {
                val photo = withContext(Dispatchers.IO) { SupportScreenshot.prepare(app, uri) }
                discardPhoto()
                image = photo
                photoName = photo.file.name
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                error = "Couldn’t prepare this photo. Choose a different image."
            } finally {
                temporary?.delete()
                operation = null
            }
        }
    }
    LaunchedEffect(Unit) {
        val name = photoName ?: return@LaunchedEffect
        if (preview || complete) return@LaunchedEffect
        try {
            image = withContext(Dispatchers.IO) { SupportScreenshot.restore(app, name) }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            photoName = null
            selected = false
            confirming = false
            error = "This photo is no longer available. Attach it again or review without it."
        } finally { operation = null }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null && !preview && !confirming && !complete) readImage(it)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraPath?.let(::File)
        cameraPath = null
        if (file != null && ok && !preview && !confirming && !complete) readImage(Uri.fromFile(file), file)
        else file?.delete()
    }
    fun choosePhoto(take: Boolean) {
        menu = false
        if (preview) { fixture = true; return }
        if (operation != null || confirming || complete) return
        try {
            if (take) {
                val dir = File(context.cacheDir, "workout-shares").apply { mkdirs() }
                val file = File.createTempFile("report-camera-", ".jpg", dir)
                cameraPath = file.absolutePath
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.workout", file))
            } else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: Exception) {
            cameraPath?.let { File(it).delete() }
            cameraPath = null
            error = "Couldn’t open the camera or photo picker."
        }
    }
    val takePhoto = rememberCameraAction(
        enabled = !preview && !busy && !confirming && !complete && cameraPath == null,
        owner = type, onDenied = { error = it },
    ) { choosePhoto(true) }

    fun shareCopy(message: String) {
        if (chooser == null || direct || preview || operation != null || !confirming) return
        chooser.cancel()
        error = null
        operation = "Preparing copy…"
        val attachment = image
        scope.launch {
            try {
                val uri = attachment?.let { withContext(Dispatchers.IO) { it.shareUri(app) } }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    this.type = if (uri == null) "text/plain" else "image/jpeg"
                    putExtra(Intent.EXTRA_TEXT, message)
                    if (uri != null) {
                        clipData = ClipData.newUri(context.contentResolver, "Report photo", uri)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                context.startActivity(chooser.prepare(intent))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                chooser.cancel()
                error = "Couldn’t open sharing. You can select and copy the text."
            } finally { operation = null }
        }
    }

    fun submit() {
        if (preview || cloud == null || session == null || !session.signedIn || !confirming ||
            operation != null || receivedAt != null || body == null || photoName != image?.file?.name ||
            revision == null || revision != reportRevision(type, text, version, photoName)) return
        // Capture immutable reviewed values before launching. A lost response is retried with the same ID.
        val description = text.trim()
        val attachment = image
        if (attempted != null && attempted != revision) reportId = UUID.randomUUID().toString()
        attempted = revision
        val id = reportId
        operation = "Sending…"
        error = null
        scope.launch {
            try {
                val receipt = cloud.submitSupportReport(session,
                    SupportRequest(id, type.wire, description, version, attachment?.jpeg))
                receivedAt = receipt.receivedAt.toString()
                discardPhoto()
                attempted = null
                text = ""
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = failureMessage(e) }
            finally { operation = null }
        }
    }

    fun editReport() {
        if (operation != null) return
        chooser?.cancel()
        error = null
        confirming = false
    }
    val canClose = rememberUpdatedState(!busy)
    OpenHealthBottomSheet(onDismissRequest = ::dismiss,
        containerColor = Palette.background, contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || canClose.value })) {
        BackHandler(enabled = busy || confirming && !selected && !complete) { if (!busy) editReport() }
        if (complete) {
            ReceiptPanel(if (sampleReceipt) "SAMPLE" else reportId, receivedAt, sampleReceipt, ::dismiss)
            return@OpenHealthBottomSheet
        }
        ReportPage(confirming) { reviewing ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (reviewing) "Review report" else type.label, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                GlassIconButton(::dismiss, enabled = !busy) { Icon(Icons.Outlined.Close, "Close report") }
            }
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (reviewing) {
                    Text(if (direct) "Open Health support stores this report with your account for 30 days."
                        else "Sign in to submit to Open Health, or share a copy with an app you choose.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp))
                            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (direct) {
                                Text(type.category, color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                                Text(text.trim(), style = MaterialTheme.typography.bodyLarge)
                                if (version != null) Text("App version $version", color = Palette.textSecondary,
                                    style = MaterialTheme.typography.bodyMedium)
                            } else Text(body.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                } else {
                    val feature = type == ReportType.FEATURE
                    val prompt = if (feature) "What would you like to do?" else "What happened?"
                    TextField(text, { next ->
                        if (next.length <= 2000 && '\u0000' !in next) text = next
                    }, Modifier.fillMaxWidth(), enabled = !busy, minLines = 4, maxLines = 8,
                        label = { Text(prompt) },
                        supportingText = { Text("${text.length} / 2000") },
                        placeholder = { Text(if (feature) "Describe what would help you." else "Describe the issue and how to reproduce it.") })
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Include app version ${BuildConfig.VERSION_NAME}", Modifier.weight(1f))
                        Switch(includeVersion, { includeVersion = it }, enabled = !busy)
                    }
                    Text("Leave out personal details. Check photos for private information.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                val attached = image != null || fixture
                if (!reviewing || attached) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (reviewing) "Attachment" else "Photo (optional)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (attached) IconButton({ discardPhoto(); error = null }, enabled = !busy) {
                        Icon(Icons.Outlined.Delete, "Remove photo")
                    }
                    if (!reviewing) Box {
                        TextButton({ menu = true }, enabled = !busy) { Text(if (attached) "Replace" else "Add photo") }
                        GlassMenu(menu, { menu = false }) {
                            GlassMenuItem("Camera", {
                                menu = false
                                if (preview) fixture = true else takePhoto()
                            }, icon = Icons.Outlined.PhotoCamera)
                            GlassMenuItem("Photos", { choosePhoto(false) }, icon = Icons.Outlined.PhotoLibrary)
                        }
                    }
                }
                image?.let { shot ->
                    Image(shot.preview.asImageBitmap(), "Attached photo", Modifier.fillMaxWidth().heightIn(max = 320.dp))
                    Text("JPEG · ${(shot.jpeg.size + 1023) / 1024} KB · Metadata removed",
                        style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
                if (fixture) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    dev.watchtracker.ui.workout.ExerciseThumb(
                        dev.watchtracker.domain.workout.ExerciseLibrary.builtIns.first(), 132.dp)
                }
            }
            error?.let {
                Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
            }
            if (reviewing) {
                if (preview) Text("Preview only · Nothing will be sent.", Modifier.fillMaxWidth(),
                    color = Palette.textSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                GlassTextButton(::editReport, Modifier.ownRow(), enabled = !busy) { Text("Edit report") }
                val action = when {
                    !direct -> "Share a copy"
                    retry -> "Retry report"
                    else -> "Send report"
                }
                BigButton(operation ?: action, { if (direct) submit() else body?.let(::shareCopy) },
                    enabled = body != null && !busy && !preview && photoName == image?.file?.name)
            } else {
                BigButton(operation ?: "Review report", { if (operation == null) confirming = true },
                    enabled = body != null && !busy)
            }
            Spacer(Modifier.height(6.dp))
        }
        if (selected && confirming && !direct) AlertDialog(
            onDismissRequest = { selected = false },
            title = { Text("Finish sharing") },
            text = { Text("Finish sending in the app you chose. Open Health can’t confirm delivery.") },
            confirmButton = { TextButton(onClick = ::dismiss) { Text("Done") } },
            dismissButton = { TextButton(onClick = { selected = false }) { Text("Back to report") } })
    }
}

/** Swap a single layout child. The editor and review have different text, attachment and footer
 * nodes. Keying just the scroll state lets those nodes be removed from the same changing column. */
@Composable
private fun ReportPage(reviewing: Boolean, content: @Composable ColumnScope.(Boolean) -> Unit) {
    key(reviewing) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding()
            .padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content(reviewing)
        }
    }
}

@Composable
private fun ReceiptPanel(reference: String, receivedAt: String?, sample: Boolean, close: () -> Unit) {
    val timestamp = remember(receivedAt) {
        receivedAt?.let { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault()).format(Instant.parse(it)) }
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 22.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(if (sample) Icons.Outlined.ReceiptLong else Icons.Outlined.CheckCircle, null,
            Modifier.size(48.dp), tint = Palette.accent)
        Text(if (sample) "Sample receipt" else "Report received", Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        }, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(if (sample) "Preview only. No report was sent." else "Open Health support · $timestamp",
            color = Palette.textSecondary, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Report reference", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            SelectionContainer { Text(reference, style = MaterialTheme.typography.bodyMedium) }
        }
        BigButton("Done", close)
    }
}
