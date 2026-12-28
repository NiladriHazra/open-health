package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.ReplyFile
import dev.watchtracker.data.ReplyFiles
import dev.watchtracker.data.matching
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
private fun rememberFiles(): ReplyFiles {
    val context = LocalContext.current
    val subject = remember(context) { dev.watchtracker.data.auth.AccountStore(context).load()?.sub }
    return remember(subject) { ReplyFiles(File(context.noBackupFilesDir, "reply_files"), subject) }
}

/** Offline previews share the local save action but never read or write the account’s files. */
internal val LocalPreviewFiles = staticCompositionLocalOf<MutableList<ReplyFile>?> { null }

@Composable
internal fun rememberReplyWriter(): suspend (String, String) -> Unit {
    val sample = isAtomPreview()
    val samples = LocalPreviewFiles.current
    val files = if (sample) null else rememberFiles()
    return replyWriter(sample, samples, files)
}

internal fun replyWriter(
    sample: Boolean, samples: MutableList<ReplyFile>?, files: ReplyFiles?,
): suspend (String, String) -> Unit = { text, title ->
    if (sample) {
        checkNotNull(samples).add(0, ReplyFile(java.util.UUID.randomUUID().toString(), title, System.currentTimeMillis(), text))
    } else {
        withContext(Dispatchers.IO) { checkNotNull(files).save(text, title) }
    }
}

@Composable
internal fun SaveReply(text: String, close: () -> Unit) {
    val save = rememberReplyWriter()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var title by remember(text) {
        mutableStateOf(copyReply(text).trim().lineSequence().first().take(60).ifBlank { "Atom reply" })
    }
    AlertDialog(onDismissRequest = { if (!saving) close() }, title = { Text("Save to Files") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            TextField(title, { title = it.take(72) }, singleLine = true, label = { Text("File name") })
            Text(if (isAtomPreview()) "This copy is only available in the current preview."
                else "This copy stays on this phone, even if you delete the chat. Find it in Atom’s sidebar.")
            if (error) Text("Couldn’t save this reply. Check your storage and try again.", color = Palette.critical)
        } },
        dismissButton = { TextButton(close, enabled = !saving) { Text("Cancel") } },
        confirmButton = { TextButton({
            saving = true
            scope.launch {
                try {
                    save(text, title.trim())
                    close()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = true }
                finally { saving = false }
            }
        }, enabled = title.isNotBlank() && !saving) { StatusText(if (saving) "Saving…" else "Save") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AtomFiles(
    tint: Color, sampleFiles: List<ReplyFile>? = null, initiallyExpanded: Boolean = true, close: () -> Unit,
) {
    val store = if (sampleFiles == null) rememberFiles() else null
    val preview = LocalPreviewFiles.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(sampleFiles) }
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var showIntro by rememberSaveable { mutableStateOf(true) }
    val dateLabel = remember { DateTimeFormatter.ofPattern("MMM d, yyyy").withZone(ZoneId.systemDefault()) }
    var file by remember { mutableStateOf<ReplyFile?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var byName by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var collapsed by remember { mutableStateOf(emptySet<String>()) }
    var refresh by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf<ReplyFile?>(null) }
    fun work(error: String, action: suspend () -> Unit) {
        notice = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = error }
        }
    }
    LaunchedEffect(refresh) {
        if (store != null) work("Couldn’t load your files.") { files = withContext(Dispatchers.IO) { store.list() } }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val selected = exporting
        exporting = null
        if (store != null && uri != null && selected != null) work("Couldn’t export this file.") {
            withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                    it.write(selected.text)
                }
            }
            notice = "File exported"
        }
    }
    val groups = remember(files, query, byName) {
        files.orEmpty().matching(query, byName).groupBy {
            if (byName) "Saved files" else dateLabel.format(Instant.ofEpochMilli(it.savedAt))
        }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val active = file
        fun back() { file = null; notice = null }
        BackHandler(active != null) { back() }
        Column(Modifier.fillMaxHeight(.92f).imePadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton({ if (active == null) close() else back() }) {
                    Icon(if (active == null) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.ArrowBack,
                        if (active == null) "Close" else "Back", tint = Palette.textPrimary)
                }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(active?.title ?: "Files", style = MaterialTheme.typography.titleSmall,
                        color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when {
                        active != null && store == null -> "Preview only"
                        active != null -> "Saved on this phone"
                        byName -> "Name"
                        else -> "Most recent"
                    },
                        style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
                GlassIconButton({ if (active != null) confirm = true else { byName = !byName; collapsed = emptySet() } }) {
                    Icon(if (active != null) Icons.Outlined.DeleteOutline else Icons.AutoMirrored.Outlined.Sort,
                        if (active != null) "Delete file" else if (byName) "Sort by date" else "Sort by name",
                        tint = Palette.textPrimary)
                }
            }
            Spacer(Modifier.height(16.dp))
            notice?.let {
                Text(it, color = Palette.textPrimary)
                if (files == null) GlassTextButton({ refresh++ }) { Text("Try again") }
            }
            when {
                active != null -> {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { AgentMarkdown(active.text, false, tint) }
                    Button({
                        exporting = active
                        try { export.launch(active.title.replace('/', '-').replace('\\', '-') + ".md") }
                        catch (_: android.content.ActivityNotFoundException) { exporting = null; notice = "No file manager is available." }
                    }, Modifier.ownRow().padding(vertical = 12.dp).heightIn(min = 42.dp),
                        enabled = store != null && exporting == null) { Text("Export Markdown…") }
                }
                files == null -> if (notice == null) ActivityIndicator(Modifier.align(Alignment.CenterHorizontally))
                files.isNullOrEmpty() -> Column(Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    AtomFolder(tint, Modifier.size(110.dp), open = true)
                    Text("No saved files yet", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    Text("Bookmark a reply to save it here.", color = Palette.textSecondary,
                        modifier = Modifier.padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                else -> {
                    LazyColumn(Modifier.weight(1f)) {
                        if (showIntro && query.isBlank()) item {
                            FilesIntroduction(tint) { showIntro = false }
                            Spacer(Modifier.height(12.dp))
                        }
                        if (groups.isEmpty()) item { Text("No matching files", color = Palette.textSecondary) }
                        if (!byName && groups.isNotEmpty()) item {
                            FileFolderRow("Artifacts", groups.values.sumOf { it.size }, tint, expanded,
                                latest = groups.keys.first()) { expanded = !expanded }
                        }
                        if (byName || expanded) groups.forEach { (date, entries) ->
                            item(key = date) {
                                FileFolderRow(date, entries.size, tint, date !in collapsed,
                                    indent = if (byName) 0 else 20) {
                                    collapsed = if (date in collapsed) collapsed - date else collapsed + date
                                }
                            }
                            if (date !in collapsed) items(entries, key = { it.id }) { item ->
                                val inset = if (byName) 24.dp else 44.dp
                                Row(Modifier.fillMaxWidth().clickable { notice = null; file = item }
                                    .padding(start = inset, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    SavedFileThumbnail(item.text, tint)
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        Text(item.title, style = MaterialTheme.typography.titleMedium,
                                            color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(dateLabel.format(Instant.ofEpochMilli(item.savedAt)),
                                            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                    }
                                    Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textSecondary)
                                }
                                HorizontalDivider(Modifier.padding(start = inset + 52.dp), color = Palette.divider)
                            }
                        }
                    }
                    TextField(query, { query = it; expanded = true; collapsed = emptySet() }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        placeholder = { Text("Search files") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, null) })
                }
            }
        }
        if (active != null && confirm) AlertDialog(onDismissRequest = { confirm = false },
            title = { Text("Delete this file?") }, text = {
                Text(if (store == null) "This removes the file from the preview only."
                    else "This removes the local copy. Your chat stays unchanged.")
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
            confirmButton = { TextButton({
                confirm = false
                work("Couldn’t delete this file.") {
                    withContext(Dispatchers.IO) { store?.delete(active.id) }
                    if (store == null) preview?.removeAll { it.id == active.id }
                    files = files.orEmpty().filterNot { it.id == active.id }
                    back()
                }
            }, destructive = true) { Text("Delete") } })
    }
}

@Composable
private fun FileFolderRow(
    title: String, count: Int, tint: Color, expanded: Boolean,
    latest: String? = null, indent: Int = 0, onToggle: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onToggle)
        .padding(start = indent.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight,
            if (expanded) "Collapse $title" else "Expand $title", tint = Palette.textSecondary)
        AtomFolder(tint, Modifier.size(48.dp), expanded)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = Palette.textPrimary)
            val items = if (count == 1) "1 item" else "$count items"
            Text(if (latest == null) items else "$latest · $items",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
    }
    HorizontalDivider(Modifier.padding(start = (indent + 24).dp), color = Palette.divider)
}
