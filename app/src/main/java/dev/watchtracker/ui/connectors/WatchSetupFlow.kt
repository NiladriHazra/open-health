package dev.watchtracker.ui.connectors

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.onboarding.setupFocus
import dev.watchtracker.data.DataSource
import dev.watchtracker.ui.screens.SourceOption
import dev.watchtracker.ui.screens.rememberInstalledSources
import androidx.compose.foundation.verticalScroll
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.R
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.connectors.ConnectionChecker
import dev.watchtracker.data.connectors.ConnectionStatus
import dev.watchtracker.data.connectors.DataKind
import dev.watchtracker.data.connectors.FlowStep
import dev.watchtracker.data.connectors.HealthConnectState
import dev.watchtracker.data.connectors.SetupFlow
import dev.watchtracker.data.connectors.WatchApp
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.MetricThemes
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

/**
 * Guided, full-screen watch setup: one step per screen, each with a big visual and one primary
 * button. Every step after the first finishes on its own once its condition shows up in Health
 * Connect (checked on every return to the app and every few seconds while waiting), so the user
 * never has to tell us they did it. Ends on a success screen listing what arrived.
 *
 * Launch it from anywhere as a full-screen overlay; [onDone] runs after the success screen,
 * [onSkip] when the user leaves early (Skip or back on the first screen).
 */
@Composable
fun WatchSetupFlow(onDone: () -> Unit, onSkip: () -> Unit, initialSource: DataSource? = null) {
    val vm: WatchSetupViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The initial permission page has already asked for a provider. Back still allows repicking.
    LaunchedEffect(vm, initialSource) {
        if (state.app == null && initialSource != null) vm.pick(when (initialSource) {
            DataSource.SAMSUNG_HEALTH -> WatchApp.SAMSUNG
            DataSource.FITBIT -> WatchApp.FITBIT
            DataSource.GOOGLE_FIT -> WatchApp.GOOGLE_FIT
            DataSource.HEALTH_CONNECT -> WatchApp.OTHER
        })
    }
    androidx.compose.runtime.DisposableEffect(vm) {
        onDispose { vm.repick() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.stop() }

    var askedAt by remember { mutableLongStateOf(0L) }
    fun failedLaunch() {
        android.widget.Toast.makeText(context, "Couldn’t open the app. Check this phone’s settings.", android.widget.Toast.LENGTH_LONG).show()
    }
    fun manageAccess() {
        if (!open(context, HealthConnectSource.manageAppIntents(context, context.packageName))) failedLaunch()
    }
    val grant = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (SystemClock.elapsedRealtime() - askedAt < 700 &&
            HealthConnectSource.needsReadSettings(granted, state.probe?.backgroundRead)) {
            manageAccess()
        }
        vm.recheck()
    }
    val back = { if (state.app == null) onSkip() else vm.repick() }
    BackHandler(onBack = back)
    WatchSetupContent(
        state = state, onBack = back, onSkip = onSkip, onDone = onDone,
        onPick = vm::pick, onChooseOrigin = vm::chooseOrigin, onRetry = vm::retry,
        onConfirmWatch = vm::confirmWatch,
        onAllow = {
            askedAt = SystemClock.elapsedRealtime()
            vm.leaving(Away.ACCESS)
            runCatching { grant.launch(vm.requestable()) }.onFailure { manageAccess() }
        },
        onLeaving = { target ->
            val pkg = state.origin ?: sourcePackage(state.app)
            val opened = when (target) {
                Away.HEALTH_CONNECT -> open(context, listOf(HealthConnectSource.installIntent()) +
                    HealthConnectSource.storeIntents("com.google.android.apps.healthdata"))
                Away.ACCESS -> open(context, HealthConnectSource.manageAppIntents(context, context.packageName))
                Away.SOURCE_APP -> pkg != null && open(context, HealthConnectSource.storeIntents(pkg))
                Away.COMPANION -> openApp(context, ConnectionChecker.GALAXY_WEARABLE)
                Away.SHARING -> if (pkg == null) open(context, listOf(HealthConnectSource.settingsIntent()))
                    else open(context, HealthConnectSource.manageAppIntents(context, pkg))
                Away.SOURCE -> if (pkg != null) openApp(context, pkg)
                    else open(context, listOf(HealthConnectSource.settingsIntent()))
            }
            if (opened) vm.leaving(target) else failedLaunch()
        },
    )
}

/** Device actions are supplied by WatchSetupFlow. Rendering previews never opens another app. */
@Composable
internal fun WatchSetupContent(
    state: WatchSetupState,
    onBack: () -> Unit = {},
    onSkip: () -> Unit = {},
    onPick: (WatchApp) -> Unit = {},
    onDone: () -> Unit = {},
    onAllow: () -> Unit = {},
    onLeaving: (Away) -> Unit = {},
    onConfirmWatch: () -> Unit = {},
    onChooseOrigin: (String) -> Unit = {},
    onRetry: () -> Unit = {},
    installedSources: Set<DataSource>? = null,
) {
    val steps = SetupFlow.stepsFor(state.app ?: state.suggested)
    val index = steps.indexOf(state.step).coerceAtLeast(0)
    Column(
        Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            GlassIconButton(onBack, Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary, modifier = Modifier.size(26.dp))
            }
            dev.watchtracker.ui.onboarding.SetupProgress(index, steps.size)
            if (state.step != FlowStep.DONE || state.syncFailed || state.checkFailed) {
                GlassTextButton(onSkip, Modifier.align(Alignment.CenterEnd)) { Text("Skip") }
            }
        }
        AnimatedContent(
            targetState = state.step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(tween(280)) { if (forward) it / 9 else -it / 9 } + fadeIn(tween(200))) togetherWith fadeOut(tween(115))
            },
            modifier = Modifier.weight(1f),
            label = "setupStep",
        ) { step ->
            val snapshot = remember(step) { state }
            val page = if (step == state.step) state else snapshot
            androidx.compose.runtime.CompositionLocalProvider(LocalStageTheme provides themeFor(step)) {
                Box(setupFocus().fillMaxSize()) {
                    StepPage(step, page, onDone, onPick, onAllow, onLeaving, onConfirmWatch, onChooseOrigin, onRetry, installedSources)
                }
            }
        }
    }
}

private fun themeFor(step: FlowStep): CardTheme = when (step) {
    FlowStep.PICK -> CardThemes.atom
    FlowStep.HEALTH_CONNECT -> CardThemes.strain
    FlowStep.ACCESS -> CardThemes.sleep
    FlowStep.SOURCE_APP -> CardThemes.strain
    FlowStep.WATCH -> CardThemes.stress
    FlowStep.SHARING -> CardThemes.goals
    FlowStep.WAITING -> CardThemes.health
    FlowStep.DONE -> CardThemes.recovery
}

/** Opens the first intent this phone can handle. */
private fun open(context: Context, intents: List<Intent>): Boolean {
    for (intent in intents) {
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
    }
    return false
}

private fun openApp(context: Context, pkg: String): Boolean {
    val launch = context.packageManager.getLaunchIntentForPackage(pkg)
    return open(context, listOfNotNull(launch) + HealthConnectSource.storeIntents(pkg))
}

private fun sourceName(app: WatchApp?): String = when (app) {
    WatchApp.SAMSUNG -> "Samsung Health"
    WatchApp.FITBIT -> "Fitbit"
    WatchApp.GOOGLE_FIT -> "Google Fit"
    else -> "your watch app"
}

private fun sourcePackage(app: WatchApp?): String? = when (app) {
    WatchApp.SAMSUNG -> ConnectionChecker.SAMSUNG_HEALTH
    WatchApp.FITBIT -> ConnectionChecker.FITBIT
    WatchApp.GOOGLE_FIT -> ConnectionChecker.GOOGLE_FIT
    else -> null
}

@Composable
private fun StepPage(
    step: FlowStep,
    state: WatchSetupState,
    onDone: () -> Unit,
    onPick: (WatchApp) -> Unit,
    onAllow: () -> Unit,
    onLeaving: (Away) -> Unit,
    onConfirmWatch: () -> Unit,
    onChooseOrigin: (String) -> Unit,
    onRetry: () -> Unit,
    installedSources: Set<DataSource>?,
) {
    val app = state.app
    val pkg = state.origin ?: sourcePackage(app)
    val context = LocalContext.current
    val name = remember(pkg, app) { state.origin?.let { originLabel(context, it) } ?: sourceName(app) }
    if (state.checkFailed) {
        Page(
            visual = { Stage { LogoBubble(R.drawable.logo_health_connect, "Health Connect", 68.dp) } },
            title = "Couldn’t check access",
            line = "Review Health Connect permissions on this phone, then try again.",
            primary = "Try again", onPrimary = onRetry,
            secondary = "Review access", onSecondary = { onLeaving(Away.ACCESS) },
        )
        return
    }
    when (step) {
        FlowStep.PICK -> PickPage(state, onPick, installedSources ?: rememberInstalledSources())
        FlowStep.HEALTH_CONNECT -> {
            val update = state.probe?.healthConnect == HealthConnectState.NEEDS_UPDATE
            Page(
                visual = { Stage { LogoBubble(R.drawable.logo_health_connect, "Health Connect", 80.dp) } },
                title = if (update) "Update Health Connect" else "Get Health Connect",
                line = "Health Connect lets your watch app share records with Open Health.",
                primary = if (update) "Update Health Connect" else "Get Health Connect",
                onPrimary = { onLeaving(Away.HEALTH_CONNECT) },
            )
        }
        FlowStep.ACCESS -> Page(
            visual = { Stage { Chain(null, "", lock = true, flowing = false, withSource = false) } },
            title = "Allow access to Health Connect",
            line = "Allow Open Health to read your steps, heart rate, sleep and workouts. You can change access in Android settings.",
            primary = "Choose permissions", onPrimary = onAllow,
            secondary = "Review access", onSecondary = { onLeaving(Away.ACCESS) },
        )
        FlowStep.SOURCE_APP -> Page(
            visual = { Stage { pkg?.let { BrandLogos.forPackage(it) }?.let { LogoBubble(it, name, 80.dp) } } },
            title = "Get $name",
            line = "Install $name and sign in to sync your watch with Health Connect.",
            primary = "Open Play Store", onPrimary = { onLeaving(Away.SOURCE_APP) },
        )
        FlowStep.WATCH -> Page(
            visual = { Stage { WatchVisual() } },
            title = "Is your watch connected?",
            line = "Check for Connected next to your watch in Galaxy Wearable, then return here.",
            primary = "Open Galaxy Wearable", onPrimary = { onLeaving(Away.COMPANION) },
            secondary = "It’s connected", onSecondary = onConfirmWatch,
        )
        FlowStep.SHARING -> if (app == WatchApp.OTHER) OriginPicker(state, onChooseOrigin, onLeaving, context) else Page(
            visual = { Stage { Chain(pkg?.let { BrandLogos.forPackage(it) }, name, lock = false, flowing = false) } },
            title = "Share data from $name",
            line = when (app) {
                WatchApp.GOOGLE_FIT -> "Turn on Sync Fit with Health Connect in Google Fit, then choose what to share."
                else -> "Choose which records $name can write to Health Connect, then sync your watch."
            },
            primary = "Open sharing settings", onPrimary = { onLeaving(Away.SHARING) },
            secondary = pkg?.let { "Open $name" }, onSecondary = { onLeaving(Away.SOURCE) },
        )
        FlowStep.WAITING -> WaitingPage(state, name, pkg, onLeaving)
        FlowStep.DONE -> DonePage(state, name, onDone, onRetry)
    }
}

@Composable
private fun Page(
    visual: @Composable () -> Unit,
    title: String,
    line: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    enabled: Boolean = true,
    extra: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            visual()
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(line, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary, textAlign = TextAlign.Center)
            extra?.let {
                Spacer(Modifier.height(20.dp))
                it()
            }
        }
        BigButton(primary, onPrimary, enabled = enabled)
        if (secondary != null) {
            Spacer(Modifier.height(10.dp))
            BigButton(secondary, onSecondary, primary = false)
        }
    }
}

@Composable
private fun Stage(content: @Composable () -> Unit) {
    val tint = LocalStageTheme.current.fill.copy(alpha = if (Palette.isDark) 0.15f else 0.26f)
    Box(Modifier.fillMaxWidth().height(158.dp)
        .background(Brush.radialGradient(listOf(tint, Color.Transparent), radius = with(androidx.compose.ui.platform.LocalDensity.current) { 118.dp.toPx() })),
        contentAlignment = Alignment.Center,
    ) { content() }
}

private val LocalStageTheme = androidx.compose.runtime.staticCompositionLocalOf { CardThemes.atom }

@Composable
private fun LogoBubble(res: Int, name: String, size: Dp) {
    BrandLogo(res, name, size)
}

/** Watch app, then Health Connect, then us, joined by a line that flows while we wait. */
@Composable
private fun Chain(source: Int?, sourceName: String, lock: Boolean, flowing: Boolean, withSource: Boolean = true) {
    val shift = if (flowing) rememberInfiniteTransition(label = "chain").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "chainShift",
    ) else null
    val theme = LocalStageTheme.current
    val line = Palette.textSecondary.copy(alpha = 0.35f)
    val accent = if (Palette.isDark) theme.fill else theme.ink
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (withSource) {
            if (source != null) BrandLogo(source, sourceName, 64.dp) else MarkLogo(Icons.Outlined.Watch, sourceName, 64.dp)
            Link(flowing, shift, line, accent)
        }
        Box(contentAlignment = Alignment.Center) {
            BrandLogo(R.drawable.logo_health_connect, "Health Connect", 64.dp)
            if (lock) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(Palette.textPrimary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, null, tint = Palette.background, modifier = Modifier.size(14.dp)) }
            }
        }
        Link(flowing, shift, line, accent)
        Atom(size = 60.dp, color = AtomColor.SKY, expression = if (flowing) AtomExpression.CURIOUS else AtomExpression.HAPPY, motion = if (flowing) AtomMotion.LOOK_AROUND else AtomMotion.IDLE, appear = false)
    }
}

@Composable
private fun Link(flowing: Boolean, shift: androidx.compose.runtime.State<Float>?, line: androidx.compose.ui.graphics.Color, accent: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.width(34.dp).height(12.dp)) {
        val y = size.height / 2
        val dash = 5.dp.toPx()
        drawLine(
            if (flowing) accent else line,
            Offset(0f, y),
            Offset(size.width, y),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), if (flowing) -(shift?.value ?: 0f) * dash * 2 else 0f),
        )
    }
}

/** Galaxy Wearable with a watch sending out rings. */
@Composable
private fun WatchVisual() {
    val t by rememberInfiniteTransition(label = "watch").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "watchRings",
    )
    val ring = if (Palette.isDark) LocalStageTheme.current.fill else LocalStageTheme.current.ink
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                for (k in 0..1) {
                    val p = (t + k * 0.5f) % 1f
                    drawCircle(ring.copy(alpha = (1f - p) * 0.45f), radius = size.minDimension * (0.28f + 0.22f * p), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(22.dp)).background(Palette.textPrimary), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Watch, "Watch", tint = Palette.background, modifier = Modifier.size(34.dp))
            }
        }
        BrandLogo(R.drawable.logo_galaxy_wearable, "Galaxy Wearable", 72.dp)
    }
}

/** Show only writers actually seen in Health Connect. The watch maker and writer may differ. */
@Composable
private fun OriginPicker(state: WatchSetupState, onChooseOrigin: (String) -> Unit, onLeaving: (Away) -> Unit, context: Context) {
    val probe = state.probe
    val origins = probe?.let(SetupFlow::availableOrigins).orEmpty()
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.height(12.dp))
            BrandLogo(R.drawable.logo_health_connect, "Health Connect", 52.dp)
            Text("Which app shares your watch data?", style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
            Text("For Garmin, Huawei, Amazfit, Xiaomi, Polar or Wear OS, sync your watch first. If available, enable Health Connect sharing in your companion app or a bridge you trust.",
                style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
            Text("Choose the app that writes the records. It may have a different name from your watch.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Text("Shared this week", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (probe != null && probe.readFailed.isNotEmpty()) {
                Text("Some records couldn’t be read. Check access and try again.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            } else if (origins.isEmpty()) {
                Text("No matching apps yet. We’ll keep checking while this screen is open.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            origins.forEach { pkg ->
                val label = remember(pkg) { originLabel(context, pkg) }
                val kinds = DataKind.entries.filter { (probe?.recent?.get(it)?.get(pkg) ?: 0) > 0 }
                val shape = RoundedCornerShape(20.dp)
                Row(Modifier.fillMaxWidth().cardSurface(shape)
                    .clickable(role = Role.Button, onClickLabel = "Use $label") { onChooseOrigin(pkg) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PackageLogo(pkg, label, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text(kinds.joinToString(" · ") { it.label }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        if (pkg != label) Text(pkg, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(14.dp))
        BigButton("Open Health Connect", { onLeaving(Away.SHARING) })
    }
}

private fun originLabel(context: Context, pkg: String): String =
    dev.watchtracker.data.DataSource.ofPackage(pkg)?.title
        ?: dev.watchtracker.data.connectors.ServiceCatalog.KNOWN.firstOrNull { it.pkg == pkg }?.name
        ?: runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

/** First screen: which app the watch uses, with the installed one already picked. */
@Composable
private fun PickPage(state: WatchSetupState, onPick: (WatchApp) -> Unit, installedSources: Set<DataSource>) {
    var choice by rememberSaveable(state.suggested) { mutableStateOf(state.suggested) }
    val checking = state.app != null
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Connect your watch", style = MaterialTheme.typography.headlineSmall,
                color = Palette.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("Which app does your watch sync with?", style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(22.dp))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WatchApp.entries.forEach { option ->
                    val source = when (option) {
                        WatchApp.SAMSUNG -> DataSource.SAMSUNG_HEALTH
                        WatchApp.FITBIT -> DataSource.FITBIT
                        WatchApp.GOOGLE_FIT -> DataSource.GOOGLE_FIT
                        WatchApp.OTHER -> DataSource.HEALTH_CONNECT
                    }
                    SourceOption(source, (state.app ?: choice) == option, source in installedSources) {
                        if (!checking) choice = option
                    }
                }
            }
        }
        BigButton(if (checking) "Checking access…" else "Continue", { choice?.let(onPick) },
            enabled = !checking && choice != null)
    }
}

/** Show help on time even when probes keep returning the same data. */
@Composable
private fun WaitingPage(state: WatchSetupState, name: String, pkg: String?, onLeaving: (Away) -> Unit) {
    val counts = state.probe?.let(ConnectionStatus::sourceCounts).orEmpty()
    var slow by remember(state.waitingSince) { mutableStateOf(false) }
    LaunchedEffect(state.waitingSince) {
        if (state.waitingSince > 0) {
            kotlinx.coroutines.delay((state.waitingSince + 45_000L - System.currentTimeMillis()).coerceAtLeast(0L))
            slow = true
        }
    }
    val failed = state.probe?.readFailed.orEmpty()
    Page(
        visual = { Stage { Chain(pkg?.let { BrandLogos.forPackage(it) }, name, lock = false, flowing = true) } },
        title = if (failed.isNotEmpty()) "Check your data access" else "Waiting for your first sync",
        line = when {
            failed.isNotEmpty() -> "Some records couldn’t be read. Check permissions for Open Health and try again."
            slow -> "No records from $name yet. Check its sharing settings, then sync again."
            else -> "Sync your watch in $name. We’ll check for new records while this screen is open."
        },
        primary = if (pkg != null) "Open $name" else "Open Health Connect",
        onPrimary = { onLeaving(Away.SOURCE) },
        secondary = when {
            failed.isNotEmpty() -> "Review access"
            slow && pkg != null -> "Sharing settings"
            else -> null
        },
        onSecondary = { onLeaving(if (failed.isNotEmpty()) Away.ACCESS else Away.SHARING) },
        extra = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DataKind.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { kind -> KindChip(kind, counts[kind] ?: 0, kind in failed, Modifier.weight(1f)) }
                    }
                }
            }
        },
    )
}

@Composable
private fun KindChip(kind: DataKind, count: Int, failed: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.cardSurface(shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphChip(themeOf(kind), size = 26.dp)
        Spacer(Modifier.width(8.dp))
        Text(kind.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
        if (failed) {
            Icon(Icons.Outlined.Lock, "Check access", tint = Palette.textSecondary, modifier = Modifier.size(18.dp))
        } else if (count > 0) {
            Icon(Icons.Filled.Check, "Arrived", tint = Palette.good, modifier = Modifier.size(18.dp))
        } else {
            ActivityIndicator(Modifier.size(14.dp), color = Palette.textMuted)
        }
    }
}

private fun themeOf(kind: DataKind): CardTheme = when (kind) {
    DataKind.STEPS -> MetricThemes.steps
    DataKind.HEART_RATE -> MetricThemes.heartRate
    DataKind.SLEEP -> MetricThemes.sleep
    DataKind.WORKOUTS -> MetricThemes.workouts
}

/** Success: Atom celebrates and lists what came in this week. */
@Composable
private fun DonePage(state: WatchSetupState, name: String, onDone: () -> Unit, onRetry: () -> Unit) {
    val arrived = state.probe?.let(SetupFlow::arrived).orEmpty()
    Page(
        visual = {
            Atom(size = 92.dp, color = AtomColor.SKY,
                expression = if (state.syncFailed) AtomExpression.CURIOUS else AtomExpression.EXCITED,
                motion = if (state.syncFailed || state.syncing) AtomMotion.IDLE else AtomMotion.CELEBRATE, appear = false)
        },
        title = when {
            state.syncFailed -> "Couldn’t finish syncing"
            state.syncing -> "Syncing your records"
            else -> "You’re connected"
        },
        line = if (state.syncFailed) "We found data from $name but couldn’t import it. Try again."
            else "Shared by $name in the last seven days",
        primary = when {
            state.syncFailed -> "Try again"
            state.syncing -> "Syncing…"
            else -> "Done"
        },
        onPrimary = if (state.syncFailed) onRetry else onDone,
        enabled = !state.syncing,
        extra = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                arrived.forEach { (kind, n) ->
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        Modifier.fillMaxWidth().cardSurface(shape).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlyphChip(themeOf(kind), size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(kind.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(
                            "${ConnectionStatus.grouped(n)} ${if (n == 1) kind.unitOne else kind.unit}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textSecondary,
                        )
                    }
                }
            }
        },
    )
}
