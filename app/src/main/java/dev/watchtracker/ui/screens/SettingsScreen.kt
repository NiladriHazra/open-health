package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import kotlinx.coroutines.flow.first
import dev.watchtracker.ui.components.hairline
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.BuildConfig
import dev.watchtracker.R
import dev.watchtracker.UiState
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.ThemeMode
import dev.watchtracker.data.HistoryWindow
import dev.watchtracker.data.connectors.ComposioClient
import dev.watchtracker.data.strava.StravaClient
import dev.watchtracker.domain.Body
import dev.watchtracker.domain.BodyMeasure
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Goals
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UnitConvert
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.profile.SourceRow
import dev.watchtracker.ui.profile.BodyPrompt
import dev.watchtracker.ui.profile.ConnectionsCard
import dev.watchtracker.ui.profile.Tone
import dev.watchtracker.ui.profile.WaitingCard
import dev.watchtracker.ui.profile.SectionTitle
import dev.watchtracker.ui.profile.SliderSheet
import dev.watchtracker.ui.profile.SliderSpec
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Which body setting the bottom sheet is editing. */
private enum class BodyField { AGE, MAX_HR, SLEEP_NEED, SCHEDULE }

/**
 * Profile: who you are to the app, not today's numbers (those live on Home). Your identity, all
 * your body measurements, the numbers the scores are built on, connected apps and settings.
 */
@Composable
fun SettingsScreen(
    state: UiState,
    onSettingsChange: (UserSettings) -> Unit,
    onOpenHealthConnect: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectSource: (DataSource) -> Unit,
    onAiConsent: (Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSaveAiKey: (String) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onSync: () -> Unit,
    onOpenConnectors: () -> Unit,
    bottomInset: Dp,
    onEditProfile: () -> Unit = {},
    onOpenCoach: () -> Unit = {},
    onSignOut: (() -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    /** Opens Biology, where the biological age is explained marker by marker. */
    onOpenBiology: (() -> Unit)? = null,
    onOpenIntelligence: (() -> Unit)? = null,
    onDeleteCloud: (() -> Unit)? = null,
    onReload: (() -> Unit)? = null,
    onSaveProfile: (UserProfile) -> Unit = {},
    preview: Boolean = false,
    onHistoryWindow: ((HistoryWindow) -> Unit)? = null,
    onReloaded: (Instant) -> Unit = {},
    onPreviewExit: (() -> Unit)? = null,
) {
    val route = LocalSettingsStart.current
    val settings = state.settings
    val context = LocalContext.current
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val month = remember(context, preview) {
        if (preview) return@remember null
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }
            .getOrNull()
            ?.let { DateTimeFormatter.ofPattern("MMM yyyy", Locale.US).format(Instant.ofEpochMilli(it).atZone(zone)) }
    }
    var stravaTick by remember { mutableStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { stravaTick++ }
    val strava by androidx.compose.runtime.key(state.account?.sub, preview) {
        produceState<Pair<Boolean, String?>>(false to null, stravaTick) {
            if (preview) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val client = StravaClient(context)
                    if (client.isConnected) true to client.athleteName else {
                        val online = ComposioClient(dev.watchtracker.data.cloud.Cloud.get(context))
                        val linked = online.signedIn && online.accounts().any { it.toolkitSlug == "strava" && it.active }
                        (linked && online.current) to null
                    }
                }.getOrDefault(false to null)
            }
        }
    }
    val name = state.profile.name.trim().takeIf { it.isNotBlank() }
        ?: state.account?.displayName?.takeIf { it.isNotBlank() }
        ?: strava.second?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: "You"
    val tracked = remember(state.days) { state.days.count { it.sleep != null || it.hrSamples.isNotEmpty() || it.steps != null } }
    val nights = remember(state.days) { state.days.count { it.sleep != null } }
    val samsungDirect = if (preview) null else dev.watchtracker.data.samsung.SamsungDirectSync.status.collectAsStateWithLifecycle().value
    LaunchedEffect(preview) { if (!preview) runCatching { dev.watchtracker.data.samsung.SamsungDirectSync(context).checkStatus() } }
    val installed by produceState(emptySet<DataSource>(), stravaTick, preview) {
        if (preview) return@produceState
        value = withContext(Dispatchers.IO) { DataSource.entries.filter { it.isInstalled(context) }.toSet() }
    }
    var editing by rememberSaveable { mutableStateOf<BodyField?>(null) }
    var planOpen by rememberSaveable { mutableStateOf(false) }
    if (planOpen) BetaPlanSheet { planOpen = false }
    var widgetsOpen by rememberSaveable { mutableStateOf(false) }
    if (widgetsOpen) WidgetPinSheet(preview) { widgetsOpen = false }
    var shortcutsOpen by rememberSaveable { mutableStateOf(route.shortcuts) }
    if (shortcutsOpen) dev.watchtracker.ui.alarm.SleepShortcutsSheet(
        settings.bedtime, settings.sleepNeedHours, preview,
    ) { shortcutsOpen = false }
    var resource by rememberSaveable { mutableStateOf<HelpPage?>(null) }
    var report by rememberSaveable { mutableStateOf<ReportType?>(null) }
    resource?.let { page ->
        val readings = if (page == HelpPage.CALCULATIONS) remember(state.raw) { CalculationReadings(state.raw) } else null
        HelpResources(page, settings, onSave = onSettingsChange, close = { resource = null }, readings = readings)
    }
    report?.let { SupportReport(it, preview) { report = null } }
    val photo by dev.watchtracker.ui.components.rememberProfilePhoto(state.account, preview)
    var appearance by rememberSaveable { mutableStateOf(route.appearance) }
    if (appearance) AppearanceSheet(state, onThemeMode, { appearance = false }, preview)
    var alerts by rememberSaveable { mutableStateOf(false) }
    if (alerts && !preview) dev.watchtracker.notify.AlertsSheet(onDismiss = { alerts = false })
    var customize by rememberSaveable { mutableStateOf(route.customize) }
    var goalsOpen by rememberSaveable { mutableStateOf(false) }
    var window by rememberSaveable { mutableStateOf(route.window) }
    var picker by rememberSaveable { mutableStateOf(route.picker) }
    var saved by rememberSaveable { mutableStateOf(route.saved) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    if (privacy) SettingsInfoSheet("How Open Health uses your data", { privacy = false }) {
        dev.watchtracker.DataUseText()
    }
    if (help) SettingsInfoSheet("Sync and missing data", { help = false }) {
        Text("Check your source", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
        Text("Open Data sources and check that your watch app is sharing the measurements you want with Health Connect.", color = Palette.textSecondary)
        Text("Missing older readings?", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
        Text("Check Health Connect access and choose a longer period in Customization. Reload health data to read the available history again.", color = Palette.textSecondary)
    }
    var home by rememberSaveable { mutableStateOf(false) }
    if (home && (!preview || LocalTodayPreview.current != null)) {
        var layout by rememberTodayLayout()
        TodayEditor(state, layout, { layout = it }, { home = false })
    }
    if (preview && (alerts || (home && LocalTodayPreview.current == null))) {
        val dismiss = { alerts = false; home = false }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(if (alerts) "Notifications" else "Edit home") },
            text = { Text("Open the app outside the sample preview to change these device settings.") },
            confirmButton = { GlassTextButton(dismiss, prominent = true) { Text("Done") } })
    }
    if (customize && window == null && editing != BodyField.MAX_HR) CustomizationSheet(
        preview = preview,
        onDismiss = { customize = false },
        openGoals = { goalsOpen = true },
        editProfile = { customize = false; onEditProfile() },
        editHome = { customize = false; home = true },
        editNumber = {
            if (it != BodyField.MAX_HR) customize = false
            editing = it
        },
        scores = { customize = false; resource = HelpPage.SCORES },
        calculations = { customize = false; resource = HelpPage.CALCULATIONS },
        historyWindow = state.historyWindow,
        openHistory = if (onHistoryWindow != null) ({ saved = false; window = state.historyWindow }) else null,
        saved = saved,
    )
    if (goalsOpen) GoalsOverview(state, preview, onSettingsChange) { goalsOpen = false }
    if (saved) LaunchedEffect(Unit) { kotlinx.coroutines.delay(3200); saved = false }
    window?.let { initial ->
        DataWindowSheet(initial, picker, close = { window = null; picker = null }) {
            onHistoryWindow?.invoke(it)
            saved = true
            window = null
            picker = null
        }
    }
    var accountOpen by rememberSaveable { mutableStateOf(preview && route.account) }
    var pendingReload by rememberSaveable { mutableStateOf<Instant?>(null) }
    LaunchedEffect(state.refreshing, state.syncFailed, state.lastUpdated, state.reloadMessage) {
        val previous = pendingReload ?: return@LaunchedEffect
        if (state.refreshing) return@LaunchedEffect
        val completed = completedReload(previous, state)
        if (state.syncFailed || completed != null) pendingReload = null
        if (completed != null) onReloaded(completed)
    }
    var confirmReload by rememberSaveable { mutableStateOf(route.confirmReload) }
    if (confirmReload && onReload != null) AlertDialog(
        onDismissRequest = { confirmReload = false },
        title = { Text("Reload health data?") },
        text = { Text("Open Health will read your available Health Connect history again. Your manual entries and profile stay on the phone.") },
        confirmButton = { TextButton({
            confirmReload = false
            pendingReload = state.lastUpdated ?: Instant.MIN
            onReload()
        }, enabled = !state.refreshing) { Text("Reload") } },
        dismissButton = { GlassTextButton({ confirmReload = false }) { Text("Cancel") } })
    var confirmSignOut by rememberSaveable { mutableStateOf(preview && route.confirmSignOut) }
    if (accountOpen && onDeleteCloud != null) AccountDetails(state,
        close = { accountOpen = false }, edit = { accountOpen = false; onEditProfile() },
        logout = { accountOpen = false; confirmSignOut = true }, delete = onDeleteCloud,
        openSyncSettings = onOpenIntelligence?.let { open -> { accountOpen = false; open() } },
        onSaveProfile = onSaveProfile, preview = preview, onPreviewExit = onPreviewExit,
        startDeleting = route.confirmDelete)
    val signOut = if (preview) onPreviewExit else onSignOut
    if (confirmSignOut && signOut != null) SignOutSheet(state.account?.email, onDismiss = {
        confirmSignOut = false
        accountOpen = state.account != null && onDeleteCloud != null
    }) {
        confirmSignOut = false
        signOut()
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    if (route.resources || route.reload) LaunchedEffect(listState) {
        val count = androidx.compose.runtime.snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        listState.scrollToItem((count - if (route.reload) 1 else 2).coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
            item(key = "identity") {
                Column(Modifier.padding(horizontal = 16.dp)
                    .padding(top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 12.dp)) {
                    Text("Settings", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                        color = Palette.textPrimary)
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        val canOpenAccount = state.account != null && onDeleteCloud != null
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button,
                                onClickLabel = if (canOpenAccount) "Account details" else "Edit profile",
                            ) { if (canOpenAccount) accountOpen = true else onEditProfile() }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(CardThemes.strain.fill.copy(.33f)),
                                contentAlignment = Alignment.Center) {
                                if (photo != null) {
                                    androidx.compose.foundation.Image(requireNotNull(photo), null, Modifier.matchParentSize(),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                                } else {
                                    Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(state.account?.email ?: "Edit profile", color = Palette.textSecondary,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Chevron()
                        }
                        if (state.account == null && onSignIn != null) {
                            RowDivider()
                            SettingRow(CardThemes.recovery, Icons.Outlined.AccountCircle, "Sign in with Google",
                                hint = "Use Friends and choose whether to upload health summaries", onClick = onSignIn)
                        } else if (state.account != null && !canOpenAccount && signOut != null) {
                            RowDivider()
                            SettingRow(CardThemes.recovery, Icons.Outlined.AccountCircle, "Sign out",
                                onClick = { confirmSignOut = true })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    SettingsGroup {
                        SettingRow(CardThemes.goals, Icons.Outlined.AutoAwesome, "Your plan",
                            value = "Free in beta", onClick = { planOpen = true })
                    }
                }
            }
            item(key = "general") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SettingsGroup("General") {
                        SettingRow(CardThemes.sleep, Icons.Outlined.DarkMode, "Appearance",
                            value = state.themeMode.label, onClick = { appearance = true })
                        RowDivider()
                        SettingRow(CardThemes.stress, Icons.Outlined.Notifications, "Notifications",
                            onClick = { alerts = true })
                        RowDivider()
                        SettingRow(CardThemes.goals, Icons.Outlined.Tune, "Customization",
                            onClick = { customize = true })
                        RowDivider()
                        SettingRow(CardThemes.goals, Icons.Outlined.Layers, "Shortcuts",
                            onClick = { shortcutsOpen = true })
                        RowDivider()
                        SettingRow(CardThemes.recovery, Icons.Outlined.Widgets, "Home screen widgets",
                            onClick = { widgetsOpen = true })
                        RowDivider()
                        if (onOpenIntelligence != null) {
                            SettingRow(CardThemes.atom, null, "Atom Intelligence",
                                value = if (state.ai.consent) "On" else "Off", onClick = onOpenIntelligence)
                        } else {
                            SettingRow(CardThemes.atom, null, "Atom Intelligence",
                                hint = "Use health context for AI replies") {
                                dev.watchtracker.ui.components.SquishSwitch(state.ai.consent, onAiConsent)
                            }
                        }
                    }
                }
            }
            item(key = "data") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SettingsGroup("Data") {
                        SettingRow(CardThemes.health, Icons.Outlined.Watch, "Data sources", onClick = onOpenConnectors)
                        RowDivider()
                        SettingRow(CardThemes.strain, Icons.Outlined.FavoriteBorder, "Health Connect",
                            hint = "Manage health permissions on this phone", onClick = onOpenHealthConnect)
                        if (onHistoryWindow != null) {
                            RowDivider()
                            SettingRow(CardThemes.recovery, Icons.Outlined.DateRange, "Data loading window",
                                value = state.historyWindow.label, onClick = { window = state.historyWindow })
                        }
                    }
                }
            }
            item(key = "personal") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SettingsGroup("Personal") {
                        SettingRow(CardThemes.recovery, Icons.Outlined.Person, "Edit profile",
                            hint = profileFacts(state.profile, settings.age).joinToString(" · "), onClick = onEditProfile)
                        RowDivider()
                        SettingRow(CardThemes.sleep, Icons.Outlined.Bedtime, "Sleep schedule",
                            value = settings.bedtime?.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US)) ?: "Set up",
                            onClick = { editing = BodyField.SCHEDULE })
                        RowDivider()
                        SettingRow(CardThemes.cycle, Icons.Outlined.Insights, "How scores work",
                            onClick = { resource = HelpPage.SCORES })
                    }
                    val goals = state.profile.goals.map { it.label } + listOfNotNull("Cycle tracking".takeIf { state.profile.cycleEnabled })
                    val stats = listOfNotNull(
                        nights.takeIf { it > 0 }?.let { if (it == 1) "1 night tracked" else "$it nights tracked" },
                        tracked.takeIf { it > 0 && nights == 0 }?.let { if (it == 1) "1 day of data" else "$it days of data" },
                        month?.let { "Member since $it" },
                    )
                    if (goals.isNotEmpty() || stats.isNotEmpty()) {
                        Column(Modifier.padding(top = 12.dp, start = 10.dp, end = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (goals.isNotEmpty()) Text(goals.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            if (stats.isNotEmpty()) Text(stats.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                    }
                    if (state.sourcesWithData.isEmpty() && tracked == 0) {
                        Spacer(Modifier.height(12.dp))
                        WaitingCard(sharing = false, onConnect = onOpenConnectors)
                    }
                }
            }
            item(key = "apps") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionTitle("Connections")
                    val samsungShares = DataSource.SAMSUNG_HEALTH in state.sourcesWithData
                    ConnectionsCard(
                        rows = sourceRows(state, installed, strava, samsungDirect),
                        synced = when {
                            state.refreshing -> "Refreshing readings…"
                            state.syncFailed -> "Refresh incomplete"
                            state.lastUpdated != null -> "Readings updated ${state.lastUpdated.formatTime()}"
                            else -> "No refresh yet"
                        },
                        refreshing = state.refreshing,
                        onSync = onSync,
                        onOpen = onOpenConnectors,
                        // Samsung's direct connection only needs its own row while it needs a tap.
                        extra = if (samsungShares && samsungDirect.needsTap()) {
                            { dev.watchtracker.ui.connectors.SamsungDirectRow(onConnected = onSync) }
                        } else {
                            null
                        },
                    )
                }
            }
            state.bioReport?.let { report ->
                item(key = "age") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        SectionTitle("Your age")
                        AgeOrb(report, onOpenBiology)
                    }
                }
            }
            item(key = "body") {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("Your body")
                    BodySection(state, onEditProfile, preview = preview)
                }
            }
            item(key = "numbers") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionTitle("Your settings")
                    val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
                    ProfilePair(
                        { MiniTile("Age", "${settings.age}", "years", "Heart rate zones", it) { editing = BodyField.AGE } },
                        { MiniTile("Max heart rate", "${settings.maxHr}", "bpm", if (settings.maxHrOverride > 0) "Custom" else "Profile estimate", it) { editing = BodyField.MAX_HR } },
                    )
                    Spacer(Modifier.height(10.dp))
                    ProfilePair(
                        { MiniTile("Sleep need", hoursLabel(settings.sleepNeedHours), "", "Nightly goal", it) { editing = BodyField.SLEEP_NEED } },
                        { MiniTile("Bedtime", settings.bedtime?.let { fmt.format(it) } ?: "Set time", "",
                            settings.wakeTime?.let { "Wake at ${fmt.format(it)}" } ?: "Sleep schedule", it) { editing = BodyField.SCHEDULE } },
                    )
                }
            }
            item(key = "resources") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    SettingsGroup("Resources") {
                        SettingRow(CardThemes.sleep, Icons.Outlined.AutoAwesome, "What’s new",
                            onClick = { resource = HelpPage.NEWS })
                        RowDivider()
                        SettingRow(CardThemes.recovery, Icons.Outlined.MenuBook, "Getting started", onClick = { resource = HelpPage.START })
                        RowDivider()
                        SettingRow(CardThemes.goals, Icons.Outlined.QuestionAnswer, "Frequently asked questions", onClick = { resource = HelpPage.FAQ })
                        RowDivider()
                        SettingRow(CardThemes.goals, Icons.Outlined.HelpOutline, "Sync help", onClick = { help = true })
                        RowDivider()
                        SettingRow(CardThemes.sleep, Icons.Outlined.Insights, "How scores work", onClick = { resource = HelpPage.SCORES })
                        RowDivider()
                        SettingRow(CardThemes.atom, Icons.Outlined.AutoAwesome, "All beta features", onClick = { planOpen = true })
                    }
                    Spacer(Modifier.height(16.dp))
                    SettingsGroup {
                        SettingRow(CardThemes.recovery, Icons.Outlined.Lightbulb, "Request a feature", onClick = { report = ReportType.FEATURE })
                        RowDivider()
                        SettingRow(CardThemes.cycle, Icons.Outlined.BugReport, "Report a bug", onClick = { report = ReportType.BUG })
                    }
                    SettingsGroup("Privacy") {
                        SettingRow(CardThemes.recovery, Icons.Outlined.Lock, "How we use your data", onClick = { privacy = true })
                        RowDivider()
                        SettingRow(CardThemes.health, Icons.Outlined.Security, "Manage health permissions", onClick = onOpenHealthConnect)
                    }
                }
            }
            item(key = "footer") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    if (onReload != null) {
                        SettingsGroup("Maintenance") {
                            SettingRow(CardThemes.recovery, Icons.Outlined.Refresh, "Reload health data",
                                hint = if (state.refreshing) "Reading Health Connect…" else state.reloadMessage ?: "Refresh without losing entries",
                                onClick = if (state.refreshing) null else ({ confirmReload = true }))
                        }
                    }
                    Footer()
                }
            }
        }
        StatusBarScrim()
    }

    editing?.let { field ->
        val close = { editing = null }
        when (field) {
            BodyField.AGE -> SliderSheet(
                SliderSpec("Age", "Sets your heart rate zones.", settings.age.toFloat(), 14f..80f, 0, { "${it.roundToInt()}" }) {
                    onSettingsChange(settings.copy(age = it.roundToInt()))
                },
                close,
            )
            BodyField.MAX_HR -> HeartZoneSettings(settings, onSettingsChange, close,
                recentResting = remember(state.days) {
                    dev.watchtracker.domain.recentRestingRate(state.days, java.time.LocalDate.now())
                })
            BodyField.SCHEDULE -> dev.watchtracker.ui.components.SleepScheduleSheet(settings, onSettingsChange, close)
            BodyField.SLEEP_NEED -> SettingsSleepGoal(state, onSettingsChange, close)
        }
    }
}

/** Age, sex, height and weight as short facts, in the units the user picked. */
private fun profileFacts(p: UserProfile, age: Int): List<String> {
    val imperial = p.units == Units.IMPERIAL
    return listOfNotNull(
        "$age yrs",
        when (p.sex) {
            Sex.FEMALE -> "Female"
            Sex.MALE -> "Male"
            else -> null
        },
        p.heightCm?.let { cm ->
            if (imperial) UnitConvert.cmToFeetInches(cm).let { (f, i) -> "$f ft $i in" } else "${cm.roundToInt()} cm"
        },
        p.weightKg?.let { kg -> if (imperial) "${UnitConvert.kgToLb(kg).roundToInt()} lb" else "%.0f kg".format(Locale.US, kg) },
    )
}

/**
 * Samsung Health, Google or Fitbit, and Strava, each with what it is doing right now. Only the
 * user's main watch app gets the amber "Fix"; the rest offer a calm "Connect".
 */
private fun sourceRows(
    state: UiState,
    installed: Set<DataSource>,
    strava: Pair<Boolean, String?>,
    samsungDirect: dev.watchtracker.data.samsung.SamsungStatus?,
): List<SourceRow> {
    fun phoneApp(source: DataSource, logo: Int, name: String): SourceRow {
        val main = source == state.dataSource
        return when {
            source in state.sourcesWithData -> SourceRow(
                logo, name, "Sharing data", Tone.LIVE,
                chip = "+ Energy, sleep score".takeIf { source == DataSource.SAMSUNG_HEALTH && samsungDirect == dev.watchtracker.data.samsung.SamsungStatus.READY },
            )
            source in installed && main -> SourceRow(logo, name, "Not sharing yet", Tone.ATTENTION, action = "Fix")
            source in installed -> SourceRow(logo, name, "Installed", Tone.OFF, action = "Connect")
            else -> SourceRow(logo, name, "Not on this phone", Tone.OFF, action = "Get")
        }
    }
    val rows = listOf(
        phoneApp(DataSource.SAMSUNG_HEALTH, R.drawable.logo_samsung_health, "Samsung Health"),
        phoneApp(DataSource.FITBIT, R.drawable.logo_fitbit, "Fitbit"),
        phoneApp(DataSource.GOOGLE_FIT, R.drawable.logo_google_fit, "Google Fit"),
        if (strava.first) {
            SourceRow(R.drawable.logo_strava, "Strava", strava.second?.let { "Connected as $it" } ?: "Connected", Tone.LIVE)
        } else {
            SourceRow(R.drawable.logo_strava, "Strava", "Recent workouts", Tone.OFF, action = "Connect")
        },
    )
    // The main watch app leads, then whatever is live.
    return rows.sortedWith(compareByDescending<SourceRow> { it.tone == Tone.LIVE }.thenByDescending { it.tone == Tone.ATTENTION })
}

/** Samsung's direct connection still waits on the user (permission, developer mode, update). */
private fun dev.watchtracker.data.samsung.SamsungStatus?.needsTap(): Boolean = when (this) {
    dev.watchtracker.data.samsung.SamsungStatus.NO_PERMISSION,
    dev.watchtracker.data.samsung.SamsungStatus.PARTIAL,
    dev.watchtracker.data.samsung.SamsungStatus.DEVELOPER_MODE_OFF,
    dev.watchtracker.data.samsung.SamsungStatus.UPDATE_REQUIRED,
    dev.watchtracker.data.samsung.SamsungStatus.NOT_READY,
    -> true
    else -> false
}

/** BMI on top, then every scale and watch measure as a tile with its trend. */
/**
 * Every body measurement in the Biology tab's style, one card each with its trend; tap one for
 * its whole history. BMI and height sit as two small facts above. Synced readings win; what you
 * entered fills gaps. Only what was measured or entered appears.
 */
@Composable
internal fun BodySection(state: UiState, onEditProfile: () -> Unit, initialMap: Boolean = false, preview: Boolean = false) {
    val raw = state.raw
    val zone = raw?.zone ?: ZoneId.systemDefault()
    val body = remember(raw) { raw?.let(Body::summarise) }
    val profile = state.profile
    val one = { v: Double -> "%.1f".format(Locale.US, v) }
    val whole = { v: Double -> "%,d".format(Locale.US, v.roundToInt()) }
    val lines = remember(raw, body) {
        fun line(label: String, m: BodyMeasure?, unit: String, color: Color, f: (Double) -> String = one) =
            m?.let { BodyLine(label, it.latest, unit, it.at.atZone(zone).toLocalDate(), it.history, color, f) }
        val vo2 = raw?.vo2max?.sortedBy { it.time }.orEmpty()
        listOfNotNull(
            line("Weight", body?.weightKg, "kg", CardThemes.strain.deep),
            line("Body fat", body?.bodyFatPct, "%", CardThemes.stress.deep),
            line("Skeletal muscle", body?.skeletalMuscleKg, "kg", CardThemes.recovery.deep),
            line("Lean mass", body?.leanMassKg, "kg", CardThemes.recovery.deep),
            line("Bone mass", body?.boneMassKg, "kg", CardThemes.health.deep),
            line("Body water", body?.bodyWaterKg, "kg", Color(0xFF3FA9D9)),
            line("BMR", body?.bmrKcal, "kcal", CardThemes.goals.deep, whole),
            vo2.lastOrNull()?.let { last ->
                val daily = vo2.groupBy { it.time.atZone(zone).toLocalDate() }.map { (d, v) -> d to v.last().value }
                BodyLine("VO2 max", last.value, "ml/kg/min", last.time.atZone(zone).toLocalDate(), daily, CardThemes.health.deep, one)
            },
        )
    }
    val bmi = body?.bmi ?: body?.weightKg?.let { w -> profile.copy(weightKg = w.latest).bmi } ?: profile.bmi
    val heightCm = body?.heightM?.let { it * 100 } ?: profile.heightCm
    val weightOnlyEntered = body?.weightKg == null && profile.weightKg != null
    if (lines.isEmpty() && bmi == null && heightCm == null) {
        BodyPrompt(onEditProfile)
        return
    }
    var open by remember { mutableStateOf<BodyLine?>(null) }
    open?.let { l -> BodyHistorySheet(l, raw?.activity.orEmpty()) { open = null } }
    // The figure with every measurement beside it; what you entered fills gaps.
    val items = buildList {
        heightCm?.let { h -> add(MapItem("Height", "${h.roundToInt()}", "cm", if (body?.heightM == null) "You entered" else null, onEditProfile)) }
        if (weightOnlyEntered) add(MapItem("Weight", one(profile.weightKg!!), "kg", "You entered", onEditProfile))
        bmi?.let { b -> add(MapItem("BMI", one(b), "", Body.bmiBand(b).label, null)) }
        lines.forEach { l ->
            val estimated = l.label == "Lean mass" && raw?.leanMassKg.isNullOrEmpty()
            add(MapItem(l.label, l.format(l.value), l.unit, if (estimated) "Estimated" else l.changeLine(), { open = l }))
        }
    }
    var showMap by rememberSaveable { mutableStateOf(initialMap) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val latest = lines.maxByOrNull { it.at }
        Text(latest?.let { "Last measured ${DateTimeFormatter.ofPattern("d MMM", Locale.US).format(it.at)}" } ?: "From your profile",
            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        TextButton(onClick = { showMap = !showMap }) {
            Text(if (showMap) "Show trends" else "Body map", color = Palette.textPrimary)
        }
    }
    if (showMap) BodyMap(items) else BodyReadings(items, lines)
    if (!preview && watchStatus()?.canBodyComposition == true) MeasureOnWatchRow(WatchMeasureKind.BODY)
}

/** Privacy promise and version. */
@Composable
private fun Footer() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Your scores are calculated on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.textMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Text("Open Health ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CustomizationSheet(
    preview: Boolean,
    onDismiss: () -> Unit,
    openGoals: () -> Unit,
    editProfile: () -> Unit,
    editHome: () -> Unit,
    editNumber: (BodyField) -> Unit,
    scores: () -> Unit,
    calculations: () -> Unit,
    historyWindow: HistoryWindow,
    openHistory: (() -> Unit)?,
    saved: Boolean,
) {
    var nutrition by rememberSaveable { mutableStateOf(false) }
    if (nutrition) dev.watchtracker.ui.food.NutritionSettingsSheet(preview) { nutrition = false }
    var choosingUnits by rememberSaveable { mutableStateOf(false) }
    val distance = if (preview) dev.watchtracker.ui.workout.DistanceUnit.KM else dev.watchtracker.ui.workout.distanceUnit()
    if (choosingUnits) dev.watchtracker.ui.workout.DistanceUnitsSheet(preview, { choosingUnits = false })
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item {
                if (saved) {
                    Text("Data loading window saved", Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .background(Palette.good.copy(.14f), RoundedCornerShape(16.dp)).padding(14.dp),
                        color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                }
                Text("Customization", Modifier.fillMaxWidth().semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                SettingsGroup {
                    SettingRow(CardThemes.strain, Icons.Outlined.EmojiEvents, "Goals",
                        hint = "Sleep, nutrition and water", onClick = openGoals)
                    RowDivider()
                    SettingRow(CardThemes.atom, Icons.Outlined.Widgets, "Edit home",
                        hint = "Reorder or hide cards", onClick = editHome)
                    RowDivider()
                    SettingRow(CardThemes.goals, Icons.Outlined.Tune, "Personal profile",
                        hint = "Height, weight and personal goals", onClick = editProfile)
                    RowDivider()
                    SettingRow(CardThemes.stress, Icons.Outlined.Restaurant, "Nutrition",
                        hint = "Home card, goals and glucose", onClick = { nutrition = true })
                    RowDivider()
                    SettingRow(CardThemes.goals, Icons.Outlined.Tune, "Units of measurement",
                        hint = "Distance, pace and splits", value = distance.symbol, onClick = { choosingUnits = true })
                    RowDivider()
                    SettingRow(CardThemes.cycle, Icons.Outlined.FavoriteBorder, "Heart rate zones",
                        hint = "Review your zones and maximum heart rate", onClick = { editNumber(BodyField.MAX_HR) })
                    RowDivider()
                    SettingRow(CardThemes.sleep, Icons.Outlined.Bedtime, "Sleep goal",
                        hint = "Set manually or calculate from recovery",
                        onClick = { editNumber(BodyField.SLEEP_NEED) })
                    RowDivider()
                    SettingRow(CardThemes.recovery, Icons.Outlined.Calculate, "Calculations",
                        hint = "Heart rate, sleep, temperature and calories", onClick = calculations)
                    RowDivider()
                    SettingRow(CardThemes.recovery, Icons.Outlined.Insights, "How scores work", onClick = scores)
                    if (openHistory != null) {
                        RowDivider()
                        SettingRow(CardThemes.strain, Icons.Outlined.DateRange, "Data loading window",
                            hint = "How much history to load", value = historyWindow.label, onClick = openHistory)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String? = null, content: @Composable () -> Unit) {
    if (title != null) {
        Text(title, Modifier.padding(start = 14.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().cardSurface(shape)) {
        content()
    }
}

@Composable
private fun SettingRow(
    theme: dev.watchtracker.ui.components.CardTheme,
    icon: ImageVector?,
    title: String,
    hint: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon == null) {
            dev.watchtracker.ui.atom.Atom(size = 29.dp, appear = false, animated = false)
        } else dev.watchtracker.ui.workout.GlyphTile(icon, theme.deep, 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = Palette.textPrimary)
            if (!hint.isNullOrBlank()) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
        if (!value.isNullOrBlank()) {
            Text(value, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Spacer(Modifier.width(6.dp))
        if (trailing != null) trailing() else if (onClick != null) Chevron()
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 55.dp, end = 14.dp).height(.7.dp).background(Palette.divider))
}

@Composable
private fun Chevron() {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
}

/** "7h 45m", or "7.8h" when space is tight. */
private fun hoursLabel(hours: Double, compact: Boolean = false): String {
    if (compact) return "%.1fh".format(Locale.US, hours)
    val minutes = (hours * 60).roundToInt()
    return if (minutes % 60 == 0) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"
}

/** Asks before signing out, and says what happens: back to the start, health data stays. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SignOutSheet(email: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("Sign out?", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                if (email != null) "Sign out of $email on this phone? Your local health records will stay here."
                else "You’ll return to sign-in. Your local health records will stay on this phone.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
            )
            Spacer(Modifier.height(20.dp))
            Button(onConfirm, Modifier.ownRow(), tint = Palette.critical, ink = Color.White) { Text("Sign out") }
            Spacer(Modifier.height(10.dp))
            GlassButton(onDismiss, Modifier.ownRow()) { Text("Cancel") }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SettingsInfoSheet(title: String, close: () -> Unit, content: @Composable () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(), contentPadding = PaddingValues(20.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    content()
                    GlassTextButton(close, Modifier.align(Alignment.End), prominent = true) { Text("Done") }
                }
            }
        }
    }
}
