package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import java.io.File
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.records.*
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun HealthRecordsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = LocalLabPreview.current ?: remember(context) { HealthRecordStore.get(context) }
    RecordBrowser(store, remember(store) { RecordNavigation() }, onDismiss)
}

internal class RecordNavigation {
    var importMenu by mutableStateOf(false)
    var importIndex by mutableIntStateOf(0)
    var importSize by mutableIntStateOf(0)
    val importedIds = mutableStateMapOf<Int, String>()
    var draftId by mutableStateOf<String?>(null)
    val drafts = mutableStateListOf<RecordDraft>()
    // The sheet owns at most one batch of rendered pages, never a URI or an original file.
    // A draft remains editable after its previews are evicted.
    private val previews = linkedMapOf<String, List<ByteArray>>()

    fun addDraft(result: ReadRecord) {
        if (previews.size >= RECORD_BATCH_LIMIT) previews.remove(previews.keys.first { it != draftId })
        previews[result.draft.id] = result.previews
        drafts.add(result.draft)
    }

    fun pagesFor(id: String) = previews[id].orEmpty()
    fun clearPreviews() = previews.clear()

    fun removeDraft(id: String) {
        previews.remove(id)
        drafts.removeAll { it.id == id }
        if (draftId == id) draftId = null
    }

    var kind by mutableStateOf<RecordKind?>(null)
    var showValues by mutableStateOf(false)
    var adding by mutableStateOf(false)
    var older by mutableStateOf(false)
    var pinning by mutableStateOf(false)
    var detailId by mutableStateOf<String?>(null)
    var editing by mutableStateOf(false)
    var target by mutableStateOf<MarkerEdit?>(null)
    var batch by mutableStateOf<LabReport?>(null)
    var menu by mutableStateOf<MarkerEdit?>(null)
    var remove by mutableStateOf<MarkerEdit?>(null)
    var notice by mutableStateOf<String?>(null)

    fun edit(marker: MarkerEdit?) {
        target = marker
        editing = true
        menu = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordBrowser(store: HealthRecordStore, nav: RecordNavigation, close: () -> Unit,
    initialPins: BiomarkerPins? = null, initialValues: List<LabMarker>? = null) {
    val context = LocalContext.current
    val preview = LocalLabPreview.current != null
    DisposableEffect(nav) { onDispose { nav.clearPreviews() } }
    val reports by store.reports.collectAsState()
    val latest = remember(reports) { reports.latestMarkers() }
    val cutoff = LocalDate.now().minusMonths(6)
    val older = remember(latest, cutoff) { latest.filter { it.report.date.isBefore(cutoff) }.sortedBy { it.report.date } }
    val draft = nav.drafts.find { it.id == nav.draftId }
    val importing = nav.importSize > 0
    val detail = reports.find { it.id == nav.detailId }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var delete by remember { mutableStateOf<LabReport?>(null) }
    fun work(message: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try { action() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = message }
            finally { busy = false }
        }
    }
    val consent = !preview && SettingsStore(context).aiConsent
    fun read(uris: List<Uri>, temporary: File?) {
        if (busy || preview || uris.isEmpty() || uris.size > RECORD_BATCH_LIMIT || !SettingsStore(context).aiConsent) {
            temporary?.delete()
            error = if (uris.size > RECORD_BATCH_LIMIT) "Choose up to four files." else "Turn on Atom to read documents."
            return
        }
        nav.adding = false
        nav.older = false
        nav.kind = null
        tab = 0
        query = ""
        nav.importedIds.clear()
        nav.importIndex = 1
        nav.importSize = uris.size
        work("Couldn’t read this document. Try another file or enter results manually.") {
            val failures = mutableListOf<Int>()
            try {
                uris.forEachIndexed { index, uri ->
                    nav.importIndex = index + 1
                    try {
                        check(SettingsStore(context).aiConsent)
                        val result = LabReader.read(context, uri)
                        nav.addDraft(result)
                        nav.importedIds[index + 1] = result.draft.id
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failures.add(index + 1) }
                }
                if (failures.isNotEmpty()) {
                    val label = if (failures.size == 1) "file" else "files"
                    error = "Couldn’t read $label ${failures.joinToString()}. Try a clearer copy."
                }
            } finally {
                temporary?.delete()
                nav.importSize = 0
                nav.importedIds.clear()
            }
        }
    }
    LaunchedEffect(nav.notice) {
        if (nav.notice != null) {
            delay(5000)
            nav.notice = null
        }
    }
    val adding = nav.adding || (reports.isEmpty() && nav.drafts.isEmpty() && !importing)
    var confirmDiscard by remember { mutableStateOf(false) }
    fun dismiss() {
        if (nav.drafts.isNotEmpty() || importing) confirmDiscard = true else close()
    }
    val child = draft != null || nav.editing || nav.batch != null || nav.older || detail != null || (nav.adding && (reports.isNotEmpty() || nav.drafts.isNotEmpty()))
    fun back() {
        error = null
        when {
            draft != null -> nav.draftId = null
            nav.editing -> nav.editing = false
            nav.batch != null -> nav.batch = null
            nav.adding && (reports.isNotEmpty() || nav.drafts.isNotEmpty()) -> nav.adding = false
            detail != null -> nav.detailId = null
            nav.older -> nav.older = false
            else -> dismiss()
        }
    }
    if (confirmDiscard) AlertDialog({ confirmDiscard = false }, title = { Text("Leave health records?") },
        text = { Text("Unsaved drafts and imports in progress will be lost.") },
        confirmButton = { TextButton(close, destructive = true) { Text("Leave") } },
        dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep reviewing") } })
    OpenHealthBottomSheet(onDismissRequest = ::dismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { next ->
            if (next == SheetValue.Hidden && (nav.drafts.isNotEmpty() || nav.importSize > 0)) {
                confirmDiscard = true
                false
            } else true
        }),
        containerColor = Palette.background) {
        BackHandler(child || importing || nav.drafts.isNotEmpty()) { back() }
        if (nav.editing) {
            LabMarkerEditor(store, nav.target, saved = { removed ->
                nav.editing = false
                nav.adding = false
                if (nav.target == null) {
                    nav.older = false
                    query = ""
                    tab = 0
                }
                nav.notice = if (removed) "Biomarker removed" else "Biomarker saved"
            }) { nav.editing = false }
            return@OpenHealthBottomSheet
        }
        nav.batch?.let { original ->
            ReportValuesEditor(store, original, initialValues, onClose = { nav.batch = null }, onSaved = {
                nav.batch = null
                nav.notice = "Biomarkers updated"
            })
            return@OpenHealthBottomSheet
        }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Palette.accent.copy(alpha = .14f),
                Palette.background))).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(::back) {
                    Icon(if (child) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close,
                        if (child) "Back" else "Close", tint = Palette.textPrimary)
                }
                Spacer(Modifier.weight(1f))
                if (draft != null) {
                    Text("Review record", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.width(48.dp))
                } else if (detail != null && !adding) {
                    if (detail.markers.isNotEmpty()) GlassTextButton({ nav.batch = detail }) { Text("Edit values") }
                    GlassIconButton({ delete = detail }) { Icon(Icons.Outlined.DeleteOutline, "Remove report", tint = Palette.textSecondary) }
                } else if (!adding) {
                    Row(Modifier.background(Palette.surface, CircleShape)) {
                        GlassIconButton({ nav.pinning = true }, enabled = latest.isNotEmpty() && !busy) { Icon(Icons.Outlined.PushPin, "Edit pins", tint = Palette.textPrimary) }
                        GlassIconButton({ nav.adding = true }, enabled = !busy && !importing) { Icon(Icons.Outlined.Add, "Add records", tint = Palette.textPrimary) }
                    }
                }
            }
            error?.let { Text(it, Modifier.padding(horizontal = 18.dp), color = Palette.critical) }
            nav.notice?.let { Text(it, Modifier.padding(horizontal = 18.dp), color = Palette.textPrimary) }
            when {
                adding -> AddRecordPanel(nav, consent, preview, ::read, { error = it })
                draft != null -> key(draft.id) {
                    DraftReview(draft, nav.pagesFor(draft.id), busy, change = { next ->
                        val index = nav.drafts.indexOfFirst { it.id == next.id }
                        if (index >= 0) nav.drafts[index] = next
                    }, save = { confirmed ->
                        work("Couldn’t save this record. Try again.") {
                            withContext(Dispatchers.IO) { store.add(confirmed) }
                            nav.removeDraft(draft.id)
                            nav.notice = "Record saved"
                        }
                    }, discard = {
                        nav.removeDraft(draft.id)
                    })
                }
                detail != null -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
                    state = androidx.compose.foundation.lazy.rememberLazyListState(if (nav.showValues) 1 else 0),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            RecordTypeLabel(detail.kind, detail.markers.size)
                            Text(detail.lab.ifBlank { detail.kind.label }, color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                            Text("Report date · ${recDate.format(detail.date)}", color = Palette.textSecondary)
                            key(detail.id) { RecordSource(detail.pages, detail.added) }
                            if (detail.summary.isNotBlank()) RecordSummary(detail.kind, detail.summary)
                        }
                    }
                    if (detail.kind == RecordKind.LAB) item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${detail.markers.size} results", Modifier.weight(1f), color = Palette.textPrimary,
                                style = MaterialTheme.typography.titleMedium)
                            GlassTextButton({ nav.edit(MarkerEdit(detail, null)) }) { Text("+  Add biomarker") }
                        }
                    }
                    items(detail.markers.size) { index ->
                        val entry = MarkerEdit(detail, index)
                        MarkerCard(detail.markers[index], detail.date, actions = {
                            Box {
                                IconButton({ nav.menu = entry }) { Icon(Icons.Outlined.MoreHoriz, "Actions for ${entry.original!!.name}", tint = Palette.textSecondary) }
                                GlassMenu(nav.menu == entry, { nav.menu = null }) {
                                    GlassMenuItem("Edit biomarker", { nav.edit(entry) })
                                    GlassMenuItem("Remove biomarker", { nav.menu = null; nav.remove = entry }, destructive = true)
                                }
                            }
                        }) { nav.edit(entry) }
                    }
                }
                nav.older -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("Older results", color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                        Text(if (older.isEmpty()) "All latest results are from the last six months." else
                            "Latest measurements more than six months old.", color = Palette.textSecondary)
                    }
                    items(older) { entry ->
                        MarkerCard(entry.original!!, entry.report.date) { nav.edit(entry) }
                    }
                    item { Button({ nav.adding = true }, Modifier.ownRow()) { Text("Add records") } }
                }
                else -> {
                    val term = query.trim()
                    val kinds = reports.map { it.kind }.plus(nav.drafts.map { it.kind }).distinct().sortedBy { it.ordinal }
                    val kind = nav.kind?.takeIf { it in kinds }
                    val matches = reports.filter { report -> (kind == null || report.kind == kind) &&
                        (report.matchesRecordQuery(term) || recDate.format(report.date).contains(term, true)) }
                    val showQueue = importing && tab == 0 && kind == null && term.isBlank()
                    val pending = nav.drafts.filter { (!showQueue || it.id !in nav.importedIds.values) && (kind == null || it.kind == kind) &&
                        (it.title.contains(term, true) || it.kind.label.contains(term, true) || it.summary.contains(term, true) ||
                            it.markers.any { m -> m.name.contains(term, true) }) }
                    val results = latest.filter { it.original!!.name.contains(term, true) || it.original!!.category.contains(term, true) }
                    Text("Health records", Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val filters = listOf("All") + kinds.map { it.label } + "Biomarkers"
                        filters.forEachIndexed { i, label ->
                            val selected = if (tab == 1) i == filters.lastIndex else i == kinds.indexOf(kind) + 1
                            FilterChip(selected, {
                                tab = if (i == filters.lastIndex) 1 else 0
                                nav.kind = kinds.getOrNull(i - 1)
                            }, label = { Text(label) })
                        }
                    }
                    androidx.compose.runtime.key(tab, term, kind) {
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (showQueue) item {
                                RecordImportQueue(recordImportRows(nav.importSize, nav.importIndex, nav.importedIds, nav.drafts)) {
                                    nav.draftId = it
                                }
                            } else if (importing) item {
                                Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Reading file ${nav.importIndex.coerceAtLeast(1)} of ${nav.importSize}",
                                        color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                                    LinearProgressIndicator(progress = { (nav.importIndex - 1).coerceAtLeast(0).toFloat() / nav.importSize.coerceAtLeast(1) },
                                        modifier = Modifier.fillMaxWidth(), color = Palette.accent)
                                }
                            }
                            if (term.isBlank() && (kind == null || kind == RecordKind.LAB) && latest.isNotEmpty()) item {
                                RecordRow(Icons.Outlined.History, if (older.isEmpty()) "Biomarkers up to date" else "${older.size} older results",
                                    if (older.isEmpty()) "All measured in the last six months" else "Last measured over six months ago") { nav.older = true }
                            }
                            if (tab == 0) {
                                if (pending.isNotEmpty()) item { Text("Ready for review", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary) }
                                items(pending, key = { "pending-" + it.id }) { item ->
                                    DocumentRow(item.title, item.kind, item.date, item.markers.size) { nav.draftId = item.id }
                                }
                                if (matches.isEmpty() && pending.isEmpty() && !importing) item { Text("No matching records", color = Palette.textSecondary) }
                                if (matches.isNotEmpty()) item { Text("Saved records", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary) }
                                items(matches, key = { it.id }) { report ->
                                    DocumentRow(report.lab, report.kind, report.date, report.markers.size) { nav.detailId = report.id }
                                }
                            } else {
                                if (results.isEmpty()) item { Text("No matching biomarkers", color = Palette.textSecondary) }
                                results.sortedBy { it.original!!.pinOrder ?: Int.MAX_VALUE }.groupBy {
                                    if (it.original!!.pinOrder != null) "Pinned" else it.original!!.category
                                }.forEach { (name, entries) ->
                                    item { Text(name, style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary) }
                                    items(entries) { entry -> MarkerCard(entry.original!!, entry.report.date) { nav.edit(entry) } }
                                }
                            }
                        }
                    }
                    TextField(query, { query = it }, Modifier.fillMaxWidth().padding(14.dp), singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                        placeholder = { Text("Search records") })
                }
            }
        }
        if (nav.pinning) RecordPins(store, initialPins) { nav.pinning = false }
        val entry = nav.remove
        val report = delete
        if (entry != null || report != null) {
            fun cancel() { nav.remove = null; delete = null }
            AlertDialog(onDismissRequest = ::cancel,
                title = { Text(if (entry == null) "Remove report?" else "Remove ${entry.original!!.name}?") },
                text = { Text(when {
                    entry == null -> "This removes every result in this report."
                    entry.report.markers.size == 1 -> "This is the last result. The report will also be removed."
                    else -> "Other results will stay in this report."
                }) },
                dismissButton = { TextButton(::cancel) { Text("Cancel") } },
                confirmButton = { TextButton({
                    cancel()
                    work("Couldn’t remove this result. Reopen the report and try again.") {
                        withContext(Dispatchers.IO) {
                            if (entry != null) store.edit(entry, null) else store.delete(requireNotNull(report).id)
                        }
                        nav.notice = if (entry != null) "Biomarker removed" else "Report removed"
                    }
                }, enabled = !busy, destructive = true) { Text("Remove") } })
        }
    }
}

@Composable
private fun RecordRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface).clickable(onClick = open)
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(38.dp).background(Palette.accent.copy(alpha = .09f), RoundedCornerShape(12.dp)).padding(8.dp), tint = Palette.accent)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textSecondary)
    }
}
