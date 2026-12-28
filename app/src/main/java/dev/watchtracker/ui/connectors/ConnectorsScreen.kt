package dev.watchtracker.ui.connectors

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.connectors.AppCategory
import dev.watchtracker.data.connectors.CatalogApp
import dev.watchtracker.data.connectors.CatalogTile
import dev.watchtracker.data.connectors.ConnectWay
import dev.watchtracker.data.connectors.ConnectionReport
import dev.watchtracker.data.connectors.ConnectionStatus
import dev.watchtracker.data.connectors.DataKind
import dev.watchtracker.data.connectors.Fix
import dev.watchtracker.data.connectors.ServiceCatalog
import dev.watchtracker.data.connectors.ServiceStatus
import dev.watchtracker.data.connectors.SetupStep
import dev.watchtracker.data.connectors.StepId
import dev.watchtracker.data.connectors.StepState
import dev.watchtracker.data.samsung.SamsungDirectSync
import dev.watchtracker.data.samsung.SamsungStatus
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.Glyph
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.MetricThemes
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pixelPattern
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val dayFormat = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.US)

/** "2:47 AM" today, "8 Oct, 9:10 PM" otherwise. */
private fun formatWhen(millis: Long): String {
    if (millis <= 0) return "never"
    val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return if (at.toLocalDate() == LocalDate.now()) clockFormat.format(at) else dayFormat.format(at)
}

private fun themeFor(kind: DataKind): CardTheme = when (kind) {
    DataKind.STEPS -> MetricThemes.steps
    DataKind.HEART_RATE -> MetricThemes.heartRate
    DataKind.SLEEP -> MetricThemes.sleep
    DataKind.WORKOUTS -> MetricThemes.workouts
}

/** Opens the first of [intents] this phone can handle. */
private fun launchFirst(context: Context, intents: List<Intent>) {
    for (intent in intents) {
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}

private val CardShape = RoundedCornerShape(22.dp)

/**
 * Connectors: a hero for the watch (connected, or the guided setup when it isn't), the other apps
 * that are sharing, then the catalogue as snapping rows with a full searchable list behind it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorsScreen(onBack: () -> Unit) {
    val vm: ConnectorsViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val samsung by SamsungDirectSync.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Coming back from Health Connect, the watch app or a browser sign-in: check again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    var askedAt by remember { mutableLongStateOf(0L) }
    val grant = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        // Health Connect stops showing its dialog after two refusals and answers at once; open its page instead.
        val noDialog = SystemClock.elapsedRealtime() - askedAt < 700
        if (noDialog && HealthConnectSource.needsReadSettings(granted, state.probe?.backgroundRead)) {
            launchFirst(context, HealthConnectSource.manageAppIntents(context, context.packageName))
        }
        vm.refresh()
    }
    var dataSources by rememberSaveable { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var selected by remember(state.sessionRevision) { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var settingUp by rememberSaveable { mutableStateOf(false) }

    fun openTab(url: String) = CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url))
    fun openApp(pkg: String) = vm.launchIntent(pkg)?.let { launchFirst(context, listOf(it)) } ?: launchFirst(context, HealthConnectSource.storeIntents(pkg))
    fun manage(pkg: String) = launchFirst(context, HealthConnectSource.manageAppIntents(context, pkg))
    fun run(fix: Fix) {
        when (fix) {
            Fix.INSTALL_HEALTH_CONNECT, Fix.UPDATE_HEALTH_CONNECT ->
                launchFirst(context, listOf(HealthConnectSource.installIntent()) + HealthConnectSource.storeIntents(HEALTH_CONNECT))
            Fix.GRANT_ACCESS -> {
                askedAt = SystemClock.elapsedRealtime()
                runCatching { grant.launch(vm.requestable()) }
                    .onFailure { manage(context.packageName) }
            }
            Fix.INSTALL_SOURCE -> if (state.source == DataSource.HEALTH_CONNECT) settingUp = true else launchFirst(context, HealthConnectSource.storeIntents(state.sourcePackage))
            Fix.TURN_ON_SHARING -> {
                details = true
                showGuide = !showGuide
            }
            Fix.SYNC -> vm.syncNow()
        }
    }

    fun tap(tile: CatalogTile) {
        browsing = false
        vm.dismissMessage()
        selected = tile.app.id
    }

    val connectedTiles = state.catalogue.filter { it.status == ServiceStatus.CONNECTED || it.status == ServiceStatus.CONNECTING }
    val tilePkgs = state.catalogue.mapNotNull { it.app.pkg }.toSet()
    // Other phone apps writing to Health Connect that the catalogue doesn't list (e.g. Google Fit).
    val otherSharing = state.apps.filter {
        it.categories.isNotEmpty() && it.pkg != state.sourcePackage && it.pkg !in tilePkgs && BrandLogos.forPackage(it.pkg) != null
    }
    val rows = ServiceCatalog.rows(state.catalogue)
    val available = state.catalogue.count { it.status != ServiceStatus.COMING_SOON }

    DetailScaffold(title = "Connectors", date = null, onBack = onBack) {
        state.message?.let { msg -> item(key = "notice") { Notice(msg, vm::dismissMessage) } }
        item(key = "hero") {
            WatchHero(
                state = state,
                samsung = samsung,
                detailsOpen = details,
                onDetails = { details = !details },
                onFix = ::run,
                onGuided = { settingUp = true },
            )
        }
        item(key = "details") {
            AnimatedVisibility(
                visible = details,
                enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                WatchDetails(
                    state = state,
                    showGuide = showGuide,
                    onPick = { if (it == DataSource.HEALTH_CONNECT) settingUp = true else vm.pickSource(it) },
                    onFix = ::run,
                    onOpenSource = { openApp(state.sourcePackage) },
                    onOpenCompanion = vm.companionPackage()?.let { pkg -> { openApp(pkg) } },
                    onSharingSettings = { manage(state.sourcePackage) },
                    onManage = { manage(context.packageName) },
                )
            }
        }
        item(key = "data-sources") { SourcePreferencesRow { dataSources = true } }
        if (connectedTiles.isNotEmpty() || otherSharing.isNotEmpty()) {
            item(key = "connected-head") { SectionHead("Connected", connectedTiles.size + otherSharing.size) }
            item(key = "connected") {
                ConnectedList(
                    tiles = connectedTiles,
                    others = otherSharing,
                    state = state,
                    onTile = ::tap,
                    onOther = { manage(it) },
                )
            }
        }
        item(key = "apps-head") {
            SectionHead("Add apps", available, Modifier.padding(top = 10.dp))
        }
        state.onlineNotice?.let { notice ->
            item(key = "online-notice") {
                Text(notice, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
        item(key = "search") {
            SearchPill(available) {
                category = null
                browsing = true
            }
        }
        rows.forEach { (cat, tiles) ->
            item(key = "row-${cat.name}") {
                AppRow(cat, tiles, state.busy, onSeeAll = {
                    category = cat.name
                    browsing = true
                }, onTap = ::tap)
            }
        }
    }

    if (dataSources) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.loadDataSources() }
        SourceManager(state, vm::save, vm::resetPriority, vm::loadDataSources, close = { dataSources = false })
    }
    if (browsing) {
        OpenHealthBottomSheet(
            onDismissRequest = { browsing = false },
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.background,
        ) {
            AllAppsSheet(state, category, query, { category = it }, { query = it }, ::tap)
        }
    }

    if (settingUp) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { settingUp = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            WatchSetupFlow(
                onDone = {
                    settingUp = false
                    vm.refresh()
                },
                onSkip = {
                    settingUp = false
                    vm.refresh()
                },
            )
        }
    }

    val open = state.catalogue.firstOrNull { it.app.id == selected }
    if (open != null) {
        val revision = state.dexcomRevision
        if (open.app.online == "dexcom") {
            LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.clearDexcomPreview() }
            DisposableEffect(vm) { onDispose { vm.clearDexcomPreview() } }
        }
        OpenHealthBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.background,
        ) {
            AppSheet(
                tile = open,
                state = state,
                installed = open.app.openPkg?.let(vm::isInstalled) == true,
                onConnect = { vm.connect(open.app, ::openTab) },
                onCheck = { vm.dismissMessage(); vm.loadOnline() },
                onConnectKey = { values -> vm.connectWithKey(open.app, values) { selected = null } },
                onFetch = { vm.fetch(open.app) },
                onDisconnect = {
                    vm.disconnect(open.app, revision)
                    selected = null
                },
                onOpenApp = { open.app.openPkg?.let(::openApp) },
                onSharing = { open.app.pkg?.let(::manage) },
                onClose = { selected = null },
            )
        }
    }
}

private const val HEALTH_CONNECT = "com.google.android.apps.healthdata"
private const val CONNECTED = "CONNECTED"

/** Section title with a muted count, like "Add apps 21". */
@Composable
private fun SectionHead(title: String, count: Int?, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        if (count != null && count > 0) {
            Spacer(Modifier.width(8.dp))
            Text("$count", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
private fun Notice(message: String, onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.critical.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onDismiss)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Filled.Close, "Dismiss", tint = Palette.textSecondary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun TextLink(label: String, color: Color = Palette.accent, onClick: () -> Unit) {
    Text(
        label,
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge,
        color = color,
        maxLines = 1,
    )
}

/** Surface card in the Profile style: grain and the hairline rim. */
@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .cardSurface(CardShape),
    ) { content() }
}

// ---- Your watch -------------------------------------------------------------------------------

/** One word for where the watch stands, from the first step still needing the user. */
private fun statusWord(report: ConnectionReport?): String = when {
    report == null -> "Checking"
    report.connected -> "Sharing"
    else -> when (report.next?.id) {
        StepId.HEALTH_CONNECT -> "Needs Health Connect"
        StepId.ACCESS -> "Needs access"
        StepId.SOURCE_APP -> "App not installed"
        StepId.SHARING -> "No data yet"
        StepId.SYNC -> "Not synced yet"
        null -> "Almost there"
    }
}

/** The one button for the next quick fix, named for what it does. */
private fun primaryLabel(step: SetupStep, sourceName: String): String = when (step.fix) {
    Fix.INSTALL_HEALTH_CONNECT -> "Install Health Connect"
    Fix.UPDATE_HEALTH_CONNECT -> "Update Health Connect"
    Fix.GRANT_ACCESS -> "Allow access"
    Fix.INSTALL_SOURCE -> "Get $sourceName"
    Fix.SYNC -> "Sync now"
    else -> step.fixLabel ?: "Fix it"
}

/**
 * The watch at a glance on a pastel pattern card. Connected: logo, "Sharing · Synced 2:47 AM",
 * Samsung's direct extras as a chip, this week's counts and a sync button. Not connected: Atom,
 * what's missing, and the guided setup as the one big action.
 */
@Composable
private fun WatchHero(
    state: ConnectorsState,
    samsung: SamsungStatus?,
    detailsOpen: Boolean,
    onDetails: () -> Unit,
    onFix: (Fix) -> Unit,
    onGuided: () -> Unit,
) {
    val report = state.report
    val connected = report?.connected == true
    val theme = if (connected) CardThemes.recovery else CardThemes.stress
    val ink = theme.ink
    val turn by animateFloatAsState(if (detailsOpen) 180f else 0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), label = "details")
    Box(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(theme.fill)
            .grain(0.1f),
    ) {
        Canvas(Modifier.matchParentSize()) { pixelPattern(theme, seed = if (connected) 1 else 2) }
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (connected) {
                    Box {
                        PackageLogo(state.sourcePackage, state.sourceName, size = 52.dp)
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .offset(3.dp, 3.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(theme.fill)
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(theme.deep),
                        )
                    }
                } else {
                    Atom(size = 52.dp, color = AtomColor.PEACH, expression = AtomExpression.CURIOUS, appear = false)
                }
                Spacer(Modifier.width(14.dp))
                // Keeps the text clear of the pixel pattern in the corner.
                Column(Modifier.weight(1f).padding(end = 28.dp)) {
                    Text(
                        if (connected) state.sourceName else "Connect your watch",
                        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.3).sp),
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            state.syncing -> "${statusWord(report)} · Syncing"
                            connected && state.syncedAt > 0 -> "Sharing · Synced ${formatWhen(state.syncedAt)}"
                            connected -> "Sharing"
                            state.sourcePackage.isBlank() -> "Choose a Health Connect source"
                            else -> "${state.sourceName} · ${statusWord(report)}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ink.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (connected && state.source == DataSource.SAMSUNG_HEALTH && samsung == SamsungStatus.READY) {
                Spacer(Modifier.height(12.dp))
                HeroChip("+ Energy, sleep score", ink)
            }
            if (connected) {
                Spacer(Modifier.height(16.dp))
                WeekCounts(state, ink)
            }
            Spacer(Modifier.height(16.dp))
            val next = report?.next
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    when {
                        state.sourcePackage.isBlank() -> HeroButton("Choose source", ink, filled = true, onClick = onGuided)
                        report == null -> Unit
                        connected -> HeroButton(if (state.syncing) "Syncing" else "Sync now", ink, filled = false, icon = Icons.Outlined.Sync) { onFix(Fix.SYNC) }
                        next?.fix == null || next.id == StepId.SHARING -> HeroButton("Set up step by step", ink, filled = true, onClick = onGuided)
                        else -> HeroButton(primaryLabel(next, state.sourceName), ink, filled = true) { onFix(next.fix!!) }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClickLabel = if (detailsOpen) "Hide details" else "Show details", onClick = onDetails)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Details", style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.8f))
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(18.dp).rotate(turn))
                }
            }
        }
    }
}

@Composable
private fun HeroChip(label: String, ink: Color) {
    Text(
        label,
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.42f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = ink,
        maxLines = 1,
    )
}

/** A pill on the pastel hero: dark ink fill for the primary step, a soft white one otherwise. */
@Composable
private fun HeroButton(label: String, ink: Color, filled: Boolean, icon: ImageVector? = null, onClick: () -> Unit) =
    GlassCapsule(onClick, Modifier.ownRow(), tint = if (filled) ink else null, ink = if (filled) Color.White else ink, minHeight = 42.dp, gap = 6.dp) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp))
        Text(label, maxLines = 1)
    }

/** This week's readings from the watch app, one small column per kind; "—" when none came in. */
@Composable
private fun WeekCounts(state: ConnectorsState, ink: Color) {
    val packages = setOf(state.sourcePackage)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.3f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        DataKind.entries.forEach { kind ->
            val count = state.details[kind].orEmpty().filter { it.pkg in packages }.sumOf { it.count }
            Column(Modifier.weight(1f)) {
                Text(
                    if (count > 0) ConnectionStatus.grouped(count) else "—",
                    style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 18.sp),
                    color = ink,
                    maxLines = 1,
                )
                // These are records received this week, not totals, so say what is counted.
                val label = when (kind) {
                    DataKind.STEPS -> "Step logs"
                    DataKind.HEART_RATE -> "HR readings"
                    DataKind.SLEEP -> "Nights"
                    DataKind.WORKOUTS -> "Workouts"
                }
                Text(label, style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Everything behind the hero's Details: which watch app, the full checklist with the sharing
 * guide, Samsung's direct connection, what arrived this week per kind, and Health Connect access.
 */
@Composable
private fun WatchDetails(
    state: ConnectorsState,
    showGuide: Boolean,
    onPick: (DataSource) -> Unit,
    onFix: (Fix) -> Unit,
    onOpenSource: () -> Unit,
    onOpenCompanion: (() -> Unit)?,
    onSharingSettings: () -> Unit,
    onManage: () -> Unit,
) {
    val report = state.report
    Card {
        Column(Modifier.padding(16.dp)) {
            Segmented(
                DataSource.entries.map { when (it) { DataSource.SAMSUNG_HEALTH -> "Samsung"; DataSource.HEALTH_CONNECT -> "Other"; else -> it.title } },
                DataSource.entries.indexOf(state.source),
                { onPick(DataSource.entries[it]) },
            )
            Spacer(Modifier.height(8.dp))
            report?.steps.orEmpty().forEachIndexed { i, step ->
                StepRow(i + 1, step, onFix)
                val sharingStep = step.id == StepId.SHARING && step.fix == Fix.TURN_ON_SHARING
                if (sharingStep && (step.state == StepState.TODO || showGuide)) {
                    SharingGuide(state.source, state.sourceName, onOpenSource, onOpenCompanion, onSharingSettings)
                }
            }
            if (state.source == DataSource.SAMSUNG_HEALTH) {
                Divider(Modifier.padding(vertical = 12.dp))
                SamsungDirectRow()
            }
            Divider(Modifier.padding(vertical = 12.dp))
            Text("This week", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DataKind.entries.forEach { kind ->
                    val origins = state.details[kind].orEmpty()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphChip(themeFor(kind), size = 26.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(kind.label, Modifier.width(84.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary, maxLines = 1)
                        if (origins.isEmpty()) {
                            Text("—", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
                        } else {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                origins.take(2).forEach { o ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PackageLogo(o.pkg, o.label, size = 18.dp)
                                        Spacer(Modifier.width(5.dp))
                                        Text(ConnectionStatus.grouped(o.count), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Divider(Modifier.padding(vertical = 12.dp))
            val probe = state.probe
            Row(verticalAlignment = Alignment.CenterVertically) {
                PackageLogo(HEALTH_CONNECT, "Health Connect", size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (probe == null) "Health Connect" else "Health Connect · ${probe.granted} of ${probe.requestable} allowed",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextLink("Manage", onClick = onManage)
            }
            probe?.backgroundRead?.let { allowed ->
                Text(
                    if (allowed) "Background reading allowed"
                    else "Background reading is off. Tap Manage to allow refresh while Open Health is closed.",
                    Modifier.padding(start = 32.dp, top = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun Divider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
}

@Composable
private fun StepRow(number: Int, step: SetupStep, onFix: (Fix) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        StepMark(number, step.state)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                step.title,
                style = MaterialTheme.typography.labelLarge,
                color = if (step.state == StepState.WAITING) Palette.textMuted else Palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(step.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val fix = step.fix
        if (fix != null && step.fixLabel != null && fix != Fix.SYNC) {
            Spacer(Modifier.width(8.dp))
            // The hero's one button already covers the next step, so the list only links.
            TextLink(step.fixLabel) { onFix(fix) }
        }
    }
}

@Composable
private fun StepMark(number: Int, state: StepState) {
    val shape = CircleShape
    when (state) {
        StepState.DONE -> Box(Modifier.size(26.dp).clip(shape).background(Palette.good.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, "Done", tint = Palette.good, modifier = Modifier.size(16.dp))
        }
        StepState.TODO -> Box(Modifier.size(26.dp).clip(shape).background(Palette.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = Palette.accent)
        }
        StepState.WAITING -> Box(Modifier.size(26.dp).clip(shape).background(Palette.ink.copy(alpha = 0.05f)).hairline(shape, 0.6f), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
        }
    }
}

/** One thing to check when no data arrives, with the button that opens the right place. */
private data class Check(val title: String, val detail: String, val action: String, val run: () -> Unit)

/**
 * Why the watch app sent nothing, as checks in the order they usually fail: the watch syncing
 * to its app, the app having the data, then the app being allowed to share it.
 */
@Composable
private fun SharingGuide(source: DataSource, name: String, onOpen: () -> Unit, onCompanion: (() -> Unit)?, onSettings: () -> Unit) {
    val checks = buildList {
        when (source) {
            DataSource.SAMSUNG_HEALTH -> {
                if (onCompanion != null) add(Check("Watch connected", "Galaxy Wearable says Connected", "Open", onCompanion))
                add(Check("Data in Samsung Health", "Today's steps show. Auto sync on", "Open", onOpen))
                add(Check("Sharing on", "Tap Allow all", "Settings", onSettings))
            }
            DataSource.GOOGLE_FIT -> {
                add(Check("Google Fit", "Turn on Sync Fit with Health Connect", "Open", onOpen))
                add(Check("Sharing", "Choose which data Fit can write", "Settings", onSettings))
            }
            DataSource.HEALTH_CONNECT -> {
                add(Check("Sync your watch", "Check your companion app or bridge", "Open", onOpen))
                add(Check("Sharing", "Review access for $name", "Settings", onSettings))
            }
            DataSource.FITBIT -> {
                add(Check("Data in $name", "Open it and pull down to sync", "Open", onOpen))
                if (onCompanion != null) add(Check("Watch connected", "Pixel Watch app says Connected", "Open", onCompanion))
                add(Check("Sharing on", "Tap Allow all", "Settings", onSettings))
            }
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 38.dp, top = 2.dp, bottom = 8.dp)
            .clip(shape)
            .background(Palette.ink.copy(alpha = 0.04f))
            .hairline(shape, 0.6f)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        checks.forEachIndexed { i, check ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", Modifier.width(18.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                Column(Modifier.weight(1f)) {
                    Text(check.title, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
                    Text(check.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                TextLink(check.action, onClick = check.run)
            }
        }
    }
}

// ---- Connected --------------------------------------------------------------------------------

/** Apps beyond the watch that are sharing now: a row each with its last update, tap to manage. */
@Composable
private fun ConnectedList(
    tiles: List<CatalogTile>,
    others: List<PhoneApp>,
    state: ConnectorsState,
    onTile: (CatalogTile) -> Unit,
    onOther: (String) -> Unit,
) {
    Card {
        Column(Modifier.padding(vertical = 6.dp)) {
            tiles.forEachIndexed { i, tile ->
                if (i > 0) Divider(Modifier.padding(start = 70.dp))
                val fetched = tile.app.online?.let { state.fetched[it] }
                val line = when {
                    tile.status == ServiceStatus.CONNECTING -> "Finishing sign-in"
                    fetched != null && fetched.at > 0 -> "${fetched.count} activities · ${formatWhen(fetched.at)}"
                    tile.way == ConnectWay.KEY -> "Linked to your studio"
                    tile.way == ConnectWay.ONLINE -> "Connected online"
                    state.syncedAt > 0 -> "Sharing · Synced ${formatWhen(state.syncedAt)}"
                    else -> "Sharing"
                }
                ConnectedRow(
                    logo = { AppLogo(tile.app, size = 42.dp) },
                    name = tile.app.name,
                    line = line,
                    live = tile.status == ServiceStatus.CONNECTED,
                    onClick = { onTile(tile) },
                )
            }
            others.forEachIndexed { i, app ->
                if (i > 0 || tiles.isNotEmpty()) Divider(Modifier.padding(start = 70.dp))
                ConnectedRow(
                    logo = { PackageLogo(app.pkg, app.label, size = 42.dp) },
                    name = app.label,
                    line = app.categories.joinToString { it.label },
                    live = app.enabled,
                    onClick = { onOther(app.pkg) },
                )
            }
        }
    }
}

@Composable
private fun ConnectedRow(logo: @Composable () -> Unit, name: String, line: String, live: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            logo()
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(2.dp, 2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Palette.surface)
                    .padding(2.5.dp)
                    .clip(CircleShape)
                    .background(if (live) Palette.recovery else Palette.warning),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
    }
}

// ---- Catalogue --------------------------------------------------------------------------------

/** Looks like a search field; opens the full, searchable list of apps. */
@Composable
private fun SearchPill(count: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressSquish(0.98f, 0.8f)
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Search apps", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Search $count apps", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted, maxLines = 1)
    }
}

private fun AppCategory.theme(): CardTheme = when (this) {
    AppCategory.FITNESS -> CardThemes.strain
    AppCategory.HEALTH -> CardThemes.health
    AppCategory.NUTRITION -> CardThemes.goals
    AppCategory.SLEEP -> CardThemes.sleep
    AppCategory.WELLNESS -> CardThemes.recovery
}

/** One category as an edge-to-edge row of tiles that snaps tile by tile, like Home's Your day. */
@Composable
private fun AppRow(category: AppCategory, tiles: List<CatalogTile>, busy: String?, onSeeAll: () -> Unit, onTap: (CatalogTile) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelGlyph(category.theme().glyph, category.theme().fill, size = 14.dp)
            Spacer(Modifier.width(8.dp))
            Text(category.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Spacer(Modifier.width(6.dp))
            Text("${tiles.size}", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
            Spacer(Modifier.weight(1f))
            if (tiles.size > 2) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onSeeAll).padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("See all", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val rowState = rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
            modifier = Modifier.bleed(16.dp),
        ) {
            items(tiles, key = { it.app.id }) { tile ->
                AppTile(tile, busy = busy == tile.app.id, caption = tile.app.blurb, modifier = Modifier.width(160.dp)) { onTap(tile) }
            }
        }
    }
}

/** Every app, with the search and filters pinned above a grid of even tiles. */
@Composable
private fun AllAppsSheet(
    state: ConnectorsState,
    category: String?,
    query: String,
    onCategory: (String?) -> Unit,
    onQuery: (String) -> Unit,
    onTap: (CatalogTile) -> Unit,
) {
    val tiles = ServiceCatalog.filter(
        state.catalogue.filter { category != CONNECTED || it.status == ServiceStatus.CONNECTED },
        AppCategory.entries.firstOrNull { it.name == category },
        query,
    )
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("All apps", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${tiles.size}",
                    Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Palette.textMuted,
                )
            }
            Spacer(Modifier.height(12.dp))
            SearchField(query, onQuery)
            Spacer(Modifier.height(10.dp))
        }
        Filters(category, onCategory)
        Spacer(Modifier.height(12.dp))
        if (tiles.isEmpty()) {
            EmptySearch(
                text = if (category == CONNECTED && query.isBlank()) "Nothing connected yet" else "No apps match",
                onClear = {
                    onQuery("")
                    onCategory(null)
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                modifier = Modifier.weight(1f),
            ) {
                gridItems(tiles, key = { it.app.id }) { tile ->
                    AppTile(
                        tile,
                        busy = state.busy == tile.app.id,
                        // Mixed list: say the category; within one category, say what it does.
                        caption = if (category == null) tile.app.category.label else tile.app.blurb,
                        modifier = Modifier.fillMaxWidth(),
                    ) { onTap(tile) }
                }
            }
        }
    }
}

@Composable
private fun EmptySearch(text: String, onClear: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PixelGlyph(Glyph.CROSS, Palette.textMuted, size = 28.dp)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Spacer(Modifier.height(4.dp))
        TextLink("Clear search", onClick = onClear)
    }
}

/** Lets a row run edge to edge past the list's side padding. */
private fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.minWidth + extra))
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            query,
            onQuery,
            Modifier.weight(1f),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
            cursorBrush = SolidColor(Palette.accent),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) Text("Search apps", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Icon(
                Icons.Filled.Close,
                "Clear",
                tint = Palette.textMuted,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable(role = Role.Button) { onQuery("") },
            )
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) =
    FilterChip(active, onClick, { Text(label, maxLines = 1) })

@Composable
private fun Filters(selected: String?, onSelect: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Chip("All", selected == null) { onSelect(null) }
        Chip("Connected", selected == CONNECTED) { onSelect(CONNECTED) }
        AppCategory.entries.forEach { c -> Chip(c.label, selected == c.name) { onSelect(c.name) } }
    }
}

/** An even-height tile: logo with its status mark, the name and one short caption. */
@Composable
private fun AppTile(tile: CatalogTile, busy: Boolean, caption: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val soon = tile.status == ServiceStatus.COMING_SOON
    Column(
        modifier
            .height(128.dp)
            .pressSquish(0.96f, 0.8f)
            .cardSurface(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.alpha(if (soon) 0.5f else 1f)) { AppLogo(tile.app, size = 44.dp) }
            Spacer(Modifier.weight(1f))
            StatusMark(tile.status, busy)
        }
        Spacer(Modifier.weight(1f))
        Text(tile.app.name, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            when (tile.status) {
                ServiceStatus.CONNECTED -> "Connected"
                ServiceStatus.CONNECTING -> "Finishing sign-in"
                ServiceStatus.COMING_SOON -> "Coming soon"
                ServiceStatus.AVAILABLE -> caption
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (tile.status == ServiceStatus.CONNECTED) Palette.recovery else Palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusMark(status: ServiceStatus, busy: Boolean) {
    when {
        busy || status == ServiceStatus.CONNECTING -> ActivityIndicator(Modifier.size(20.dp), color = Palette.textSecondary)
        status == ServiceStatus.CONNECTED -> Box(Modifier.size(26.dp).clip(CircleShape).background(Palette.recovery.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, "Connected", tint = Palette.recovery, modifier = Modifier.size(15.dp))
        }
        status == ServiceStatus.AVAILABLE -> Box(
            Modifier.size(26.dp).clip(CircleShape).hairline(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Add, "Connect", tint = Palette.textPrimary, modifier = Modifier.size(15.dp))
        }
        else -> Text(
            "Soon",
            Modifier.clip(RoundedCornerShape(50)).background(Palette.ink.copy(alpha = 0.05f)).padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Palette.textMuted,
        )
    }
}

// ---- App sheet --------------------------------------------------------------------------------

/** The Worker offers narrower read access than some of the providers’ native apps. */
private fun brings(app: CatalogApp): List<String> {
    when (app.online) {
        "dexcom" -> return listOf("Glucose", "Last 24 hours")
        "google_health" -> return listOf("Recent workouts")
        "exist" -> return listOf("Activity", "Workouts")
        "mindbody" -> return listOf("Studio access")
        "strava" -> return listOf("Workouts", "Distance")
    }
    val base = when (app.category) {
        AppCategory.FITNESS -> listOf("Workouts", "Heart rate", "Steps")
        AppCategory.HEALTH -> listOf("Blood pressure", "Weight")
        AppCategory.NUTRITION -> listOf("Calories", "Macros", "Water")
        AppCategory.SLEEP -> listOf("Sleep", "Heart rate")
        AppCategory.WELLNESS -> listOf("Mood", "Habits")
    }
    return base
}

private fun wayLabel(tile: CatalogTile): String = when (tile.way) {
    ConnectWay.PHONE -> "Via Health Connect"
    ConnectWay.ONLINE -> "Sign in online"
    ConnectWay.KEY -> "Studio key"
    ConnectWay.NONE -> "Coming soon"
}

/** "Profile › Settings › Health Connect" as separate steps. */
private fun stepsOf(text: String): List<String> = text.split('›').map { it.trim() }.filter { it.isNotEmpty() }

/** One app: logo, what it brings, where it stands, one primary action and short steps. */
@Composable
internal fun AppSheet(
    tile: CatalogTile,
    state: ConnectorsState,
    installed: Boolean,
    onConnect: () -> Unit,
    onCheck: () -> Unit,
    onConnectKey: (Map<String, String>) -> Unit,
    onFetch: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenApp: () -> Unit,
    onSharing: () -> Unit,
    onClose: () -> Unit,
) {
    val app: CatalogApp = tile.app
    val dexcom = app.online == "dexcom"
    val links = if (dexcom) state.dexcomLinkCount else 0
    val busy = state.busy == app.id || (dexcom && state.loadingCatalogue)
    var confirmDisconnect by remember(state.sessionRevision, state.dexcomRevision) { mutableStateOf(false) }
    if (confirmDisconnect && links > 0 && !busy) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text(if (links > 1) "Disconnect all $links Dexcom links?" else "Disconnect Dexcom?") },
            text = { Text("This removes all Dexcom links for this Open Health account, including pending requests. Health Connect sharing won’t change.") },
            confirmButton = {
                TextButton(onClick = { confirmDisconnect = false; onDisconnect() }, destructive = true) {
                    Text("Disconnect")
                }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Cancel") } })
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppLogo(app, size = 64.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(app.name, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${app.category.label} · ${wayLabel(tile)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            brings(app).forEach { BringChip(it, app.category.theme()) }
        }
        Spacer(Modifier.height(18.dp))
        if (tile.way == ConnectWay.KEY && tile.status != ServiceStatus.CONNECTED) {
            KeyForm(app, busy, installed, state.message, onConnectKey, onOpenApp)
            return@Column
        }

        val status: String
        val steps: List<String>
        when {
            links > 1 -> {
                status = "$links Dexcom links found. Disconnect them before linking one account."
                steps = emptyList()
            }
            links == 1 && tile.status == ServiceStatus.AVAILABLE -> {
                status = "This Dexcom link is inactive. Disconnect it before linking again."
                steps = emptyList()
            }
            tile.status == ServiceStatus.COMING_SOON -> {
                status = "Not available to connect yet"
                steps = emptyList()
            }
            tile.way == ConnectWay.KEY -> {
                status = "Linked to your studio"
                steps = emptyList()
            }
            tile.status == ServiceStatus.CONNECTING -> {
                status = if (dexcom) "Waiting for browser sign-in" else "Sign-in didn't finish"
                steps = emptyList()
            }
            tile.way == ConnectWay.ONLINE && tile.status == ServiceStatus.CONNECTED -> {
                val f = app.online?.let { state.fetched[it] }
                status = if (app.online == "strava" && f != null && f.at > 0) {
                    "${f.count} activities · ${formatWhen(f.at)}"
                } else "Connected"
                steps = emptyList()
            }
            tile.way == ConnectWay.ONLINE -> {
                status = if (app.online == "strava") "Import recent workouts" else "Preview only"
                steps = emptyList()
            }
            tile.status == ServiceStatus.CONNECTED -> {
                val found = DataKind.entries.mapNotNull { kind ->
                    state.details[kind].orEmpty().firstOrNull { it.pkg == app.pkg }?.let { "${ConnectionStatus.grouped(it.count)} ${if (it.count == 1) kind.unitOne else kind.unit}" }
                }
                status = if (found.isEmpty()) "Sharing with this phone" else "This week: ${ConnectionStatus.listPhrase(found)}"
                steps = emptyList()
            }
            installed -> {
                status = "Installed, not sharing yet"
                steps = stepsOf(app.shareSteps ?: "Settings › Health Connect › Allow all")
            }
            else -> {
                status = "Not on this phone"
                steps = listOf("Get ${app.name}", "Sign in", "Turn on Health Connect sharing")
            }
        }
        StatusLine(status, live = tile.status == ServiceStatus.CONNECTED)
        if (tile.way == ConnectWay.ONLINE) {
            val connected = tile.status == ServiceStatus.CONNECTED
            val preview = if (connected) app.online?.let { state.previews[it] } else null
            val scope = when {
                dexcom && tile.status == ServiceStatus.CONNECTING -> "Finish in the browser, or disconnect the pending link to start over."
                dexcom && links > 0 -> "Readings may be delayed. No alerts or chart imports."
                dexcom -> "Composio opens Dexcom sign-in. Preview one reading at a time, separate from Health Connect."
                app.online == "strava" && !connected -> "Sign in with Strava. Composio may handle the connection."
                !connected -> "Composio connects your account. Health Connect stays separate."
                app.online != "strava" -> "Preview only · Separate from Health Connect"
                else -> null
            }
            if (scope != null) Text(scope, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary)
            if (preview != null) Text(preview, Modifier.fillMaxWidth().padding(top = 12.dp)
                .background(Palette.surface, RoundedCornerShape(16.dp)).padding(14.dp),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            state.message?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.critical) }
        }
        if (steps.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.forEachIndexed { i, step ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).clip(CircleShape).hairline(CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(step, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        if (busy) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ActivityIndicator(Modifier.size(24.dp), color = Palette.textPrimary)
            }
            return@Column
        }
        val wide = Modifier.fillMaxWidth()
        when {
            links > 0 -> {
                if (links == 1 && tile.status == ServiceStatus.CONNECTED) {
                    PillButton("Refresh preview", onFetch, wide, icon = Icons.Outlined.Sync)
                } else {
                    PillButton("Check connection", onCheck, wide)
                }
                SecondaryLink("Disconnect Dexcom", Palette.critical) { confirmDisconnect = true }
            }
            tile.status == ServiceStatus.COMING_SOON -> PillButton("Got it", onClose, wide, primary = false)
            tile.status == ServiceStatus.CONNECTING -> PillButton("Try again", onConnect, wide)
            tile.way == ConnectWay.KEY -> {
                if (installed) PillButton("Open ${app.name}", onOpenApp, wide)
                SecondaryLink("Disconnect", Palette.critical, onDisconnect)
            }
            tile.way == ConnectWay.ONLINE && tile.status == ServiceStatus.CONNECTED -> {
                PillButton(if (app.online == "strava") "Update now" else "Refresh preview", onFetch, wide, icon = Icons.Outlined.Sync)
                SecondaryLink("Disconnect", Palette.critical, onDisconnect)
            }
            tile.way == ConnectWay.ONLINE -> PillButton("Connect ${app.name}", onConnect, wide)
            tile.status == ServiceStatus.CONNECTED -> {
                PillButton("Open ${app.name}", onOpenApp, wide)
                SecondaryLink("Sharing settings", Palette.textSecondary, onSharing)
            }
            installed -> {
                PillButton("Turn on sharing", onSharing, wide)
                SecondaryLink("Open ${app.name}", Palette.textSecondary, onOpenApp)
            }
            else -> PillButton("Get ${app.name}", onOpenApp, wide)
        }
    }
}

@Composable
private fun StatusLine(text: String, live: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) Palette.recovery else Palette.textMuted))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BringChip(label: String, theme: CardTheme) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(theme.fill.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PixelGlyph(theme.glyph, theme.fill, size = 10.dp)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary, maxLines = 1)
    }
}

@Composable
private fun SecondaryLink(label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        TextLink(label, color = color, onClick = onClick)
    }
}

/** The fields a key-based service needs, checked with the service before it counts as connected. */
@Composable
private fun KeyForm(
    app: CatalogApp,
    busy: Boolean,
    installed: Boolean,
    message: String?,
    onConnect: (Map<String, String>) -> Unit,
    onOpenApp: () -> Unit,
) {
    var values by remember(app.id) { mutableStateOf(app.keyFields.associate { it.name to "" }) }
    app.keyNote?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        app.keyFields.forEach { field ->
            KeyInput(field.label, values[field.name].orEmpty(), field.secret) { values = values + (field.name to it) }
        }
    }
    if (message != null) {
        Spacer(Modifier.height(10.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = Palette.critical, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(16.dp))
    if (busy) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ActivityIndicator(Modifier.size(22.dp), color = Palette.textPrimary)
            Spacer(Modifier.width(10.dp))
            Text("Checking with ${app.name}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    } else {
        PillButton("Connect", { onConnect(values) }, Modifier.ownRow())
        if (app.launchPkg != null) SecondaryLink(if (installed) "Open ${app.name}" else "Get ${app.name}", Palette.textSecondary, onOpenApp)
    }
}

@Composable
private fun KeyInput(label: String, value: String, secret: Boolean, onValue: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        BasicTextField(
            value,
            onValue,
            Modifier.fillMaxWidth().padding(top = 2.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
            cursorBrush = SolidColor(Palette.accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )
    }
}
