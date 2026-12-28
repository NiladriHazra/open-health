package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.watchtracker.data.records.*
import dev.watchtracker.ui.components.rememberCameraAction
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.io.File
import java.time.LocalDate

internal const val RECORD_BATCH_LIMIT = 4

@Composable
internal fun AddRecordPanel(
    nav: RecordNavigation, consent: Boolean, preview: Boolean,
    read: (List<Uri>, File?) -> Unit, issue: (String) -> Unit,
) {
    val context = LocalContext.current
    val cameraFile = remember { mutableStateOf<File?>(null) }
    var shot by cameraFile
    DisposableEffect(Unit) { onDispose { cameraFile.value?.delete() } }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(RECORD_BATCH_LIMIT)) {
        if (it.isNotEmpty()) read(it, null)
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) read(it, null)
    }
    fun uri(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.workout", file)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = shot
        shot = null
        if (file != null) {
            if (ok) read(listOf(uri(file)), file) else file.delete()
        }
    }
    fun launch(pick: () -> Unit) {
        nav.importMenu = false
        if (!consent || preview) return
        try { pick() } catch (_: Exception) {
            shot?.delete()
            shot = null
            issue("Couldn’t open that app. Choose another source.")
        }
    }
    val takePhoto = rememberCameraAction(enabled = consent && !preview && shot == null, onDenied = issue) {
        launch {
            val folder = File(context.cacheDir, "workout-shares/record-camera").apply { mkdirs() }
            folder.listFiles()?.filter { it.name.startsWith("scan-") && System.currentTimeMillis() - it.lastModified() > 86_400_000 }
                ?.forEach { it.delete() }
            val file = File.createTempFile("scan-", ".jpg", folder)
            shot = file
            camera.launch(uri(file))
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(RecordKind.LAB, RecordKind.IMAGING).forEach { kind ->
                Column(Modifier.weight(1f).background(Palette.surface, RoundedCornerShape(22.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(kind.symbol(), null, tint = Palette.accent)
                    Text(kind.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    repeat(3) { i -> Box(Modifier.fillMaxWidth(1f - i * .15f).height(6.dp)
                        .background(Palette.textMuted.copy(.16f), CircleShape)) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Add health records", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
        Text(when {
            preview -> "Offline preview · no files are sent"
            !consent -> "Turn on Atom to read documents. Manual entries stay on your phone."
            else -> "Selected files go to Atom for extraction. Check each record before saving it on your phone."
        }, textAlign = TextAlign.Center, color = Palette.textSecondary)
        Box {
            Button({ nav.importMenu = true }, Modifier.ownRow().heightIn(min = 42.dp), enabled = consent || preview) {
                Text("Add records")
            }
            GlassMenu(nav.importMenu, { nav.importMenu = false }) {
                GlassMenuItem("Take photo", {
                    nav.importMenu = false
                    takePhoto()
                }, icon = Icons.Outlined.CameraAlt)
                GlassMenuItem("Choose photos", { launch {
                    photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } }, icon = Icons.Outlined.PhotoLibrary)
                GlassMenuItem("Choose PDFs", { launch { files.launch(arrayOf("application/pdf")) } }, icon = Icons.Outlined.Description)
            }
        }
        GlassButton({ nav.edit(null) }, Modifier.ownRow().heightIn(min = 42.dp)) { Text("Add biomarker manually") }
        Text("Up to 4 separate records · 20 MB and 10 pages each", style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center, color = Palette.textSecondary)
    }
}

private fun RecordKind.symbol() = when (this) {
    RecordKind.LAB -> Icons.Outlined.Science
    RecordKind.IMAGING -> Icons.Outlined.Image
    RecordKind.MEDICATION -> Icons.Outlined.Medication
    RecordKind.OTHER -> Icons.Outlined.Description
}

@Composable
internal fun RecordTypeLabel(kind: RecordKind, count: Int) {
    val accent = when (kind) {
        RecordKind.IMAGING -> Color(0xFF8B6CCC)
        RecordKind.MEDICATION -> Color(0xFF529DEC)
        else -> Palette.accent
    }
    Text(kind.label + if (count > 0) " · $count results" else "",
        Modifier.background(accent.copy(alpha = .13f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = Palette.textPrimary)
}

@Composable
internal fun DocumentRow(title: String, kind: RecordKind, date: LocalDate?, count: Int, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)
        .clickable(onClick = open).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(kind.symbol(), null, Modifier.size(42.dp).background(Palette.background, RoundedCornerShape(12.dp))
            .padding(10.dp), tint = Palette.textSecondary)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RecordTypeLabel(kind, count)
            Text(title.ifBlank { kind.label }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(date?.let(recDate::format) ?: "Add a date", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
    }
}

@Composable
internal fun ColumnScope.DraftReview(
    draft: RecordDraft, previews: List<ByteArray>, busy: Boolean,
    change: (RecordDraft) -> Unit, save: (LabReport) -> Unit, discard: () -> Unit,
) {
    var editing by remember { mutableIntStateOf(-1) }
    var fields by remember { mutableStateOf<ResultFields?>(null) }
    var remove by remember { mutableStateOf(false) }
    val pickDate = dev.watchtracker.ui.components.datePickerAction(draft.date ?: LocalDate.now()) {
        change(draft.copy(date = it))
    }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            RecordTypeLabel(draft.kind, draft.markers.size)
            Text(draft.title, Modifier.padding(vertical = 8.dp), color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
            Text("Check this draft against the original. Only the details you save will be kept.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        item {
            RecordSource(draft.pages, draft.importedAt, previews, pickDate.takeUnless { busy }, draft.date)
        }
        item {
            TextButton(pickDate, enabled = !busy, modifier = Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp))) {
                Text(draft.date?.let { "Report date · ${recDate.format(it)}" } ?: "Add missing report date",
                    color = Palette.textPrimary)
            }
        }
        item {
            TextField(draft.title, { change(draft.copy(title = it)) }, Modifier.fillMaxWidth(),
                label = { Text("Title") }, enabled = !busy, singleLine = true)
        }
        item {
            TextField(draft.summary, { change(draft.copy(summary = it)) }, Modifier.fillMaxWidth(),
                label = { Text("Summary") }, enabled = !busy)
        }
        items(draft.markers.size) { i ->
            val marker = draft.markers[i]
            val result = fields
            if (editing == i && result != null) {
                Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(marker.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabField("Value", result.value, Modifier.weight(1f), true) { fields = result.copy(value = it) }
                        LabField("Unit", result.unit, Modifier.weight(1f)) { fields = result.copy(unit = it) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabField("Lower", result.low, Modifier.weight(1f), true) { fields = result.copy(low = it) }
                        LabField("Upper", result.high, Modifier.weight(1f), true) { fields = result.copy(high = it) }
                    }
                    val value = result.parsed(marker)
                    Row {
                        GlassTextButton({ editing = -1 }) { Text("Cancel") }
                        Spacer(Modifier.weight(1f))
                        GlassTextButton({
                            change(draft.copy(markers = draft.markers.toMutableList().apply { set(i, requireNotNull(value)) }))
                            editing = -1
                        }, enabled = value != null, prominent = true) { Text("Apply") }
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.surface)
                    .clickable(enabled = !busy && editing < 0) { fields = ResultFields(marker); editing = i }.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(marker.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Icon(Icons.Outlined.Edit, "Edit ${marker.name}", tint = Palette.textSecondary)
                    }
                    Text("${labNumber(marker.value)} ${marker.unit}", color = Palette.textPrimary)
                    if (marker.low != null || marker.high != null) {
                        Text("Range  ${marker.low?.let(::labNumber) ?: "—"} – ${marker.high?.let(::labNumber) ?: "—"}",
                            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    if (ResultFields(marker).parsed(marker) == null) Text("Check the range", color = Palette.critical)
                }
            }
        }
    }
    val confirmed = remember(draft) { runCatching { draft.confirm() }.getOrNull() }
    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton({ remove = true }, enabled = !busy, destructive = true) { Text("Discard") }
        Button({ save(requireNotNull(confirmed)) }, Modifier.weight(1f).heightIn(min = 42.dp),
            enabled = !busy && confirmed != null && editing < 0) {
            Text(if (draft.date == null) "Date required" else "Save record")
        }
    }
    if (remove) AlertDialog({ remove = false }, title = { Text("Discard this draft?") },
        confirmButton = { TextButton(discard, destructive = true) { Text("Discard") } },
        dismissButton = { TextButton({ remove = false }) { Text("Cancel") } })
}
