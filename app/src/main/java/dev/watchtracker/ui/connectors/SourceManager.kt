package dev.watchtracker.ui.connectors

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class SourceWriter(val pkg: String, val name: String, val latest: LocalDate)
internal enum class SourceEdit { ORDER, VISIBILITY, APPS }

@Composable
internal fun SourcePreferencesRow(open: () -> Unit) {
    SourceLink("Data sources", "Choose which apps count for each metric", open)
}

@Composable
private fun SourceLink(title: String, hint: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)
        .clickable(role = Role.Button, onClick = open).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(hint, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceManager(
    state: ConnectorsState, save: (SourcePolicy.Policy) -> Unit, resetPriority: () -> Unit,
    reload: () -> Unit, close: () -> Unit, initialMetric: SourceMetric? = null,
    initialEdit: SourceEdit? = null, initialDraft: List<String>? = null,
) {
    var selected by rememberSaveable { mutableStateOf(initialMetric) }
    var editor by rememberSaveable { mutableStateOf(initialEdit) }
    var message by remember { mutableStateOf<String?>(null) }
    var reset by remember { mutableStateOf(false) }
    val sources = state.dataSources
    val metric = selected
    val policy = state.policy
    val writers = metric?.let { sources?.get(it) }.orEmpty().associateBy { it.pkg }
    val ordered = if (metric == null) emptyList() else policy.ordered(metric, writers.keys)
    val applied = metric?.let { policy.forMetric(it) }
    val active = ordered.filter { applied?.allows(it) == true }
    fun back() {
        message = null
        if (selected != null) selected = null else close()
    }
    OpenHealthBottomSheet(close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        BackHandler(selected != null) { back() }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(::back) {
                    Icon(if (metric == null) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.ArrowBack,
                        if (metric == null) "Close" else "Back", tint = Palette.textPrimary)
                }
                Text(metric?.label ?: "Data sources", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center, color = Palette.textPrimary)
                Spacer(Modifier.width(48.dp))
            }
            key(metric) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    message?.let {
                        Text(it, Modifier.fillMaxWidth().background(Palette.good.copy(alpha = .1f), RoundedCornerShape(16.dp))
                            .padding(14.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                    }
                    when {
                        state.sourceError -> {
                            Text("Couldn’t load data sources.", color = Palette.textSecondary)
                            GlassTextButton(reload) { Text("Try again") }
                        }
                        sources == null -> ActivityIndicator(Modifier.align(Alignment.CenterHorizontally))
                        metric == null -> {
                            if (sources.isEmpty()) {
                                Text("No sources yet", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                Text("Share data with Health Connect, then sync in Connectors.", color = Palette.textSecondary)
                            } else {
                                Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp))) {
                                    SourceMetric.entries.filter { sources[it].orEmpty().isNotEmpty() }.forEachIndexed { index, item ->
                                        val count = sources.getValue(item).size
                                        if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = Palette.track)
                                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                                            selected = item
                                            message = null
                                        }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(item.label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                            Text(if (count == 1) "1 source" else "$count sources", color = Palette.textSecondary,
                                                style = MaterialTheme.typography.bodySmall)
                                            Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            if (sources.isNotEmpty() || policy.disabled.isNotEmpty()) {
                                SourceLink("Manage apps", "Show or hide an app across all metrics") { editor = SourceEdit.APPS }
                            }
                            Text("These settings apply to Health Connect. Manual entries and direct watch readings stay separate.",
                                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            if (policy.customised || policy.metricOrder.isNotEmpty()) TextButton({ reset = true }) {
                                Text("Reset priority", color = Palette.accent)
                            }
                        }
                        else -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Data sources", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                                if (active.size > 1) GlassTextButton({ editor = SourceEdit.ORDER }) { Text("Edit") }
                            }
                            Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp))) {
                                active.forEachIndexed { index, pkg ->
                                    if (index > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = Palette.track)
                                    WriterLine(writers.getValue(pkg), index + 1)
                                }
                                if (active.isEmpty()) Text("No visible sources", Modifier.padding(16.dp), color = Palette.textSecondary)
                            }
                            SourceLink("Hide data sources", "${ordered.size - active.size} hidden") { editor = SourceEdit.VISIBILITY }
                            Text(when (metric) {
                                SourceMetric.SLEEP, SourceMetric.WORKOUTS -> "For overlapping sessions, the higher source takes priority. Separate sessions are kept."
                                else -> "For each day, the first visible app with data is used. Other apps fill missing days."
                            }, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                            if (ordered.any { !policy.allows(it) }) {
                                SourceLink("Manage apps", "Some sources are hidden across all metrics.") { editor = SourceEdit.APPS }
                            }
                        }
                    }
                }
            }
        }
        if (sources != null) editor?.let { mode ->
            val available = if (mode == SourceEdit.APPS) {
                val all = sources.values.flatten().sortedBy { it.latest }.associateBy { it.pkg }.toMutableMap()
                policy.disabled.filterNot { it in all }.forEach { pkg ->
                    all[pkg] = SourceWriter(pkg, state.apps.find { it.pkg == pkg }?.label ?: pkg, LocalDate.MIN)
                }
                all
            } else writers
            val packages = when (mode) {
                SourceEdit.ORDER -> active
                SourceEdit.VISIBILITY -> ordered.filter { policy.allows(it) }
                SourceEdit.APPS -> available.keys.sortedBy { available.getValue(it).name }
            }
            val current = if (mode == SourceEdit.APPS) packages.filter { policy.allows(it) } else active
            SourceEditor(mode, available, packages, current, initialDraft, { editor = null }) { changed ->
                save(when (mode) {
                    SourceEdit.ORDER -> policy.reorder(requireNotNull(metric), changed)
                    SourceEdit.VISIBILITY -> policy.showing(requireNotNull(metric), packages.toSet(), changed.toSet())
                    SourceEdit.APPS -> policy.copy(disabled = packages.toSet() - changed.toSet())
                })
                message = "Saved. Your data will refresh when you leave Connectors."
                editor = null
            }
        }
        if (reset) AlertDialog(onDismissRequest = { reset = false }, title = { Text("Reset source priority?") },
            text = { Text("Use automatic priority for all metrics. Hidden sources stay hidden.") },
            confirmButton = { TextButton({ resetPriority(); reset = false }, destructive = true) { Text("Reset") } },
            dismissButton = { TextButton({ reset = false }) { Text("Cancel") } })
    }
}

private val sourceDate = DateTimeFormatter.ofPattern("MMM d, yyyy")

@Composable
private fun WriterLine(writer: SourceWriter, rank: Int? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (rank != null) Text(rank.toString(), Modifier.width(22.dp), color = Palette.textSecondary)
        PackageLogo(writer.pkg, writer.name, 30.dp)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(writer.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(if (writer.latest == LocalDate.MIN) "No recent readings" else "Last record · ${sourceDate.format(writer.latest)}",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceEditor(mode: SourceEdit, writers: Map<String, SourceWriter>, packages: List<String>, saved: List<String>,
    initial: List<String>?, close: () -> Unit, save: (List<String>) -> Unit) {
    var draft by rememberSaveable(packages, saved) { mutableStateOf(initial ?: saved) }
    val sorting = mode == SourceEdit.ORDER
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Cancel", tint = Palette.textPrimary) }
                Text(when (mode) {
                    SourceEdit.VISIBILITY -> "Hide data sources"
                    SourceEdit.ORDER -> "Reorder data sources"
                    SourceEdit.APPS -> "Manage apps"
                }, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary)
                Spacer(Modifier.width(48.dp))
            }
            Box(Modifier.weight(1f)) {
                if (sorting) SourceOrder(draft, writers) { draft = it }
                else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    packages.forEach { pkg ->
                        val visible = pkg in draft
                        val writer = writers.getValue(pkg)
                        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Palette.surface)
                            .clickable(role = Role.Switch, onClickLabel = if (visible) "Hide" else "Show") {
                                draft = packages.filter { if (it == pkg) !visible else it in draft }
                            }.semantics { stateDescription = if (visible) "Visible" else "Hidden" }) {
                            WriterLine(writer) {
                                Icon(if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                                    if (visible) "Visible" else "Hidden", tint = if (visible) Palette.textPrimary else Palette.textMuted)
                            }
                        }
                    }
                    Text(when {
                        packages.isEmpty() -> "Enable apps in Manage apps first."
                        mode == SourceEdit.APPS -> "Hiding an app excludes all of its Health Connect readings. No records are deleted."
                        else -> "Hidden sources won’t count for this metric. No records are deleted."
                    }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
            Button({ save(draft) }, Modifier.ownRow().padding(vertical = 12.dp).heightIn(min = 42.dp),
                enabled = draft != saved) { Text("Save") }
        }
    }
}

@Composable
private fun SourceOrder(order: List<String>, writers: Map<String, SourceWriter>, update: (List<String>) -> Unit) {
    val latest by rememberUpdatedState(order)
    val heights = remember { mutableStateMapOf<String, Int>() }
    val scroll = rememberScrollState()
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    var moving by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    fun move(pkg: String, direction: Int): Boolean {
        val index = latest.indexOf(pkg)
        if (index < 0 || index + direction !in latest.indices) return false
        update(latest.toMutableList().apply { add(index + direction, removeAt(index)) })
        return true
    }
    fun drag(delta: Float) {
        val pkg = moving ?: return
        offset += delta
        val direction = if (offset > 0) 1 else -1
        val next = latest.getOrNull(latest.indexOf(pkg) + direction) ?: return
        val distance = (heights[next] ?: return) + gap
        if (kotlin.math.abs(offset) > distance / 2f && move(pkg, direction)) offset -= direction * distance
    }
    LaunchedEffect(moving) {
        val pkg = moving ?: return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val top = latest.takeWhile { it != pkg }.sumOf { heights[it] ?: 0 } + latest.indexOf(pkg) * gap + offset - scroll.value
            val excess = if (top < 0) top else (top + (heights[pkg] ?: 0) - scroll.viewportSize).coerceAtLeast(0f)
            if (excess != 0f) drag(scroll.scrollBy(excess.coerceIn(-gap, gap)))
        }
    }
    Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        order.forEachIndexed { i, pkg -> key(pkg) {
            val held = moving == pkg
            val writer = writers.getValue(pkg)
            Box(Modifier.onSizeChanged { heights[pkg] = it.height }.zIndex(if (held) 1f else 0f)
                .graphicsLayer { translationY = if (held) offset else 0f; shadowElevation = if (held) 8.dp.toPx() else 0f
                    shape = RoundedCornerShape(16.dp) }.background(Palette.surface, RoundedCornerShape(16.dp))) {
                WriterLine(writer, i + 1) {
                    Box(Modifier.size(48.dp).semantics {
                        contentDescription = "Reorder ${writer.name}"
                        stateDescription = "${i + 1} of ${order.size}"
                        customActions = buildList {
                            if (i > 0) add(CustomAccessibilityAction("Move up") { move(pkg, -1) })
                            if (i < order.lastIndex) add(CustomAccessibilityAction("Move down") { move(pkg, 1) })
                        }
                    }.draggable(rememberDraggableState { drag(it) }, Orientation.Vertical,
                        onDragStarted = { moving = pkg; offset = 0f }, onDragStopped = { moving = null; offset = 0f }),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.DragHandle, null, tint = Palette.textSecondary)
                    }
                }
            }
        } }
    }
}
