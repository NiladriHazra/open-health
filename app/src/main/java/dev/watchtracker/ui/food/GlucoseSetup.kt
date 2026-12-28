package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioSheetValue
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BloodGlucoseRecord
import dev.watchtracker.R
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

/** Only Health Connect populates charts. A sensor selection is a temporary setup hint. */
internal enum class GlucosePage { MANAGE, SENSOR, SOURCE, SHARE, INSTRUCTIONS, ACCESS, DEXCOM }

internal data class GlucoseConnection(
    val allowed: Boolean,
    val latest: String?,
    val refreshing: Boolean,
    val failed: Boolean,
    val declined: Boolean = false,
    val unavailable: Boolean = false,
) {
    val status: String get() = when {
        !allowed -> if (declined) "Access declined" else "Read access is off"
        refreshing -> "Checking readings…"
        failed -> "Sync incomplete"
        latest != null -> "Last reading · $latest"
        else -> "No readings imported"
    }
}

@Composable
internal fun GlucoseSetup(
    allowed: Boolean, latest: String?, refreshing: Boolean, failed: Boolean, tint: Color,
    settings: (() -> Unit)?, refresh: (() -> Unit)?, initialPage: GlucosePage, close: () -> Unit,
) {
    var declined by rememberSaveable(allowed) { mutableStateOf(false) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    val permission = HealthPermission.getReadPermission(BloodGlucoseRecord::class)
    val request = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        declined = permission !in it
        if (!declined) refresh?.invoke()
    }
    val sharing = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refresh?.invoke()
    }
    GlucoseConnectionSheet(
        connection = GlucoseConnection(allowed, latest, refreshing, failed, declined, unavailable),
        tint = tint, initialPage = initialPage,
        onManage = settings, onRefresh = refresh,
        onRequest = if (settings == null) null else ({
            unavailable = runCatching { request.launch(setOf(permission)) }.isFailure
        }),
        onSharing = if (settings == null) null else ({
            unavailable = runCatching { sharing.launch(HealthConnectSource.settingsIntent()) }.isFailure
        }),
        dexcom = { artwork ->
            if (settings != null && refresh != null) HostedDexcomPreview(artwork)
            else DexcomPreviewContent(artwork, DexcomStage.OFFLINE)
        },
        close = close,
    )
}

private val sensors = linkedMapOf(
    "Dexcom G6" to R.drawable.cgm_sensor_g6,
    "Dexcom G7" to R.drawable.cgm_sensor_g7,
    "Dexcom Stelo" to R.drawable.cgm_sensor_stelo,
    "Lingo" to R.drawable.cgm_sensor_lingo,
    "FreeStyle Libre 2" to R.drawable.cgm_sensor_libre_2,
    "FreeStyle Libre 3" to R.drawable.cgm_sensor_libre_3,
    "Other" to null,
)

private val sharingSteps = listOf(GlucosePage.SHARE, GlucosePage.INSTRUCTIONS, GlucosePage.ACCESS)

/** The permissions and provider launchers live outside the presentation so offline previews cannot invoke them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlucoseConnectionSheet(
    connection: GlucoseConnection,
    tint: Color,
    initialPage: GlucosePage,
    initialSensor: String? = null,
    sensorReveal: State<Float>? = null,
    onManage: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onRequest: (() -> Unit)? = null,
    onSharing: (() -> Unit)? = null,
    dexcom: (@Composable (Int) -> Unit)? = null,
    close: () -> Unit,
) {
    val first = initialPage
    var page by rememberSaveable { mutableStateOf(first) }
    var sensor by rememberSaveable { mutableStateOf(initialSensor) }
    var accessFrom by rememberSaveable {
        mutableStateOf(if (initialSensor == null) GlucosePage.SENSOR else GlucosePage.INSTRUCTIONS)
    }
    fun checkAccess(from: GlucosePage) {
        accessFrom = from
        page = GlucosePage.ACCESS
    }
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    var presented by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(sheet.currentValue, page) {
        if (page == GlucosePage.SENSOR && sheet.currentValue == GlasmioSheetValue.Large) presented = true
    }
    val reducedMotion = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = sensorReveal ?: if (reducedMotion) rememberUpdatedState(1f) else animateFloatAsState(
        if (presented) 1f else 0f, tween(560, delayMillis = 120), label = "Sensor reveal",
    )
    val busy = connection.refreshing
    val active = connection.allowed
    val app = sensor?.takeUnless { it == "Other" }?.let { "your $it app" } ?: "your sensor app"
    val artwork = sensor?.let { sensors[it] } ?: R.drawable.art_glucose
    fun back() {
        page = when (page) {
            GlucosePage.MANAGE -> return close()
            GlucosePage.SENSOR -> if (first == GlucosePage.SENSOR) return close() else GlucosePage.MANAGE
            GlucosePage.SOURCE -> GlucosePage.SENSOR
            GlucosePage.DEXCOM -> GlucosePage.SOURCE
            GlucosePage.SHARE -> GlucosePage.SOURCE
            GlucosePage.INSTRUCTIONS -> GlucosePage.SHARE
            GlucosePage.ACCESS -> accessFrom
        }
    }
    OpenHealthBottomSheet(
        onDismissRequest = close, sheetState = sheet,
        containerColor = Palette.background,
    ) {
        // The dialog has its own back dispatcher. Keep system Back in step with the toolbar.
        val root = page == GlucosePage.MANAGE || (page == GlucosePage.SENSOR && first == GlucosePage.SENSOR)
        BackHandler(enabled = !root, onBack = ::back)
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.graphicsLayer {
                alpha = if (page == GlucosePage.SENSOR) sensorContentAlpha(reveal.value) else 1f
            }, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = ::back) {
                    Icon(if (root) Icons.Outlined.Close else Icons.AutoMirrored.Filled.ArrowBack,
                        if (root) "Close setup" else "Back", tint = Palette.textPrimary)
                }
                Text(if (page == GlucosePage.MANAGE) "Manage CGM" else "Connect CGM",
                    Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (root) Spacer(Modifier.width(48.dp))
                else GlassIconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close setup", tint = Palette.textPrimary) }
            }
            if (page in sharingSteps) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sharingSteps.forEach { step ->
                        Spacer(Modifier.weight(1f).height(4.dp).background(if (page >= step) tint else Palette.track, CircleShape))
                    }
                }
            }
            AnimatedContent(page, modifier = Modifier.weight(1f), label = "Glucose setup") { stage ->
                if (stage == GlucosePage.SENSOR) {
                    SensorChooser(reveal, select = {
                        sensor = it
                        page = GlucosePage.SOURCE
                    }) {
                        sensor = null
                        checkAccess(GlucosePage.SENSOR)
                    }
                    return@AnimatedContent
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (stage) {
                        GlucosePage.MANAGE -> {
                            Text("Data source", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            SourceCard(connection)
                            if (active) {
                                Explanation("Readings may arrive late. To disconnect, turn off blood glucose read access for Open Health.")
                                GlassTextButton(onClick = { onManage?.invoke() }, enabled = onManage != null) {
                                    Text("Manage access")
                                }
                                Option("Sensor setup", illustration = R.drawable.art_glucose) { page = GlucosePage.SENSOR }
                            } else {
                                Explanation("Check whether your sensor app can share blood glucose with Health Connect.")
                            }
                        }
                        GlucosePage.SENSOR -> Unit // The chooser has its own scrolling hero.
                        GlucosePage.DEXCOM -> if (page == stage && dexcom != null) dexcom(artwork)
                        GlucosePage.SOURCE -> {
                            val offerPreview = dexcom != null && sensor?.startsWith("Dexcom ") == true
                            Spacer(Modifier.height(20.dp))
                            Image(painterResource(artwork), null, Modifier.size(if (offerPreview) 130.dp else 166.dp))
                            Heading(if (offerPreview) "Choose a source" else "Import glucose readings")
                            Spacer(Modifier.height(10.dp))
                            Option("Health Connect", detail = "Import shared readings into charts.") {
                                page = GlucosePage.SHARE
                            }
                            if (offerPreview) DexcomPreviewOption(artwork) { page = GlucosePage.DEXCOM }
                            Explanation("Keep your sensor paired with its app.")
                            TextButton({ checkAccess(GlucosePage.SOURCE) }) {
                                Text("Already sharing? Check access", color = tint)
                            }
                        }
                        GlucosePage.SHARE -> {
                            Spacer(Modifier.height(42.dp))
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Image(painterResource(artwork), null, Modifier.size(96.dp))
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
                                SourceLogo(74.dp)
                            }
                            Spacer(Modifier.height(14.dp))
                            Heading("Share with Health Connect")
                            Explanation("First, enable sharing in $app if available. Then give Open Health permission to read glucose.")
                            Spacer(Modifier.height(24.dp))
                            Explanation("Already sharing?")
                            GlassTextButton({ checkAccess(GlucosePage.SHARE) }) {
                                Text("Check access")
                            }
                        }
                        GlucosePage.INSTRUCTIONS -> {
                            Heading("Set up sharing")
                            Step(1, "Find sharing in $app.", artwork, tint)
                            Step(2, "If Health Connect is listed, turn on blood glucose sharing.", R.drawable.logo_health_connect, tint)
                            Step(3, "In Health Connect, check that $app can write blood glucose.", null, tint)
                            if (sensor == "Dexcom G6") {
                                var expanded by remember { mutableStateOf(false) }
                                TextButton(onClick = { expanded = !expanded }) {
                                    Text(if (expanded) "Hide US Dexcom G6 steps" else "Show US Dexcom G6 steps", color = tint)
                                }
                                if (expanded) Explanation("In the US Dexcom G6 app for Android (1.11.0 or later), " +
                                    "open Settings → Health Connect and turn on sharing. Glucose readings are delayed by three hours.")
                            }
                            Explanation("Only readings shared with Health Connect can appear here.")
                            TextButton(onClick = { onSharing?.invoke() }, enabled = onSharing != null) {
                                Text("Open Health Connect", color = tint)
                            }
                        }
                        GlucosePage.ACCESS -> {
                            SourceLogo(62.dp)
                            Heading("Open Health access")
                            SourceCard(connection)
                            Explanation(when {
                                !active && connection.declined -> "Read access is still off. Select Blood glucose in Open Health’s read permissions."
                                !active -> "Allow Open Health to read blood glucose alongside your meal log."
                                busy -> "Checking Health Connect for readings."
                                connection.failed -> "Check sharing in your sensor app and try again."
                                connection.latest == null -> "Read access is on. No readings have been imported yet."
                                else -> "Imported readings appear beside your meals in Nutrition."
                            })
                            if (active || !connection.declined) GlassTextButton(onClick = { onManage?.invoke() }, enabled = onManage != null) {
                                Text(if (active) "Manage access" else "Review permissions")
                            }
                        }
                    }
                    if (connection.unavailable && stage != GlucosePage.DEXCOM) Explanation("Open Health Connect from your phone’s settings.")
                }
            }
            when (page) {
                GlucosePage.MANAGE -> if (active) {
                    PrimaryButton(if (busy) "Checking…" else "Refresh readings", enabled = !busy && onRefresh != null) { onRefresh?.invoke() }
                } else {
                    PrimaryButton("Connect CGM") { page = GlucosePage.SENSOR }
                }
                GlucosePage.SENSOR, GlucosePage.SOURCE -> Unit
                GlucosePage.DEXCOM -> TextButton(onClick = { page = GlucosePage.SHARE }, modifier = Modifier.fillMaxWidth()) {
                    Text("Set up Health Connect", color = tint)
                }
                GlucosePage.SHARE -> PrimaryButton("Show sharing steps") { page = GlucosePage.INSTRUCTIONS }
                GlucosePage.INSTRUCTIONS -> PrimaryButton("Check access") { checkAccess(GlucosePage.INSTRUCTIONS) }
                GlucosePage.ACCESS -> when {
                    !active && (connection.declined || connection.unavailable) ->
                        PrimaryButton("Review permissions", enabled = onManage != null) { onManage?.invoke() }
                    !active -> PrimaryButton("Allow access", enabled = !busy && onRequest != null) { onRequest?.invoke() }
                    busy -> PrimaryButton("Checking…", enabled = false) {}
                    connection.failed || connection.latest == null ->
                        PrimaryButton("Refresh readings", enabled = onRefresh != null) { onRefresh?.invoke() }
                    else -> PrimaryButton("Done", onClick = close)
                }
            }
        }
    }
}

@Composable
internal fun SensorIcon(size: Dp) {
    Image(painterResource(R.drawable.art_glucose), null, Modifier.size(size))
}

private fun sensorContentAlpha(reveal: Float) = ((reveal - .28f) / .72f).coerceIn(0f, 1f)

@Composable
private fun SensorChooser(reveal: State<Float>, select: (String) -> Unit, checkAccess: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val art = minOf(maxWidth * .54f, maxHeight * .3f, 190.dp)
        val inset = minOf(76.dp, maxHeight * .11f)
        // The header and its gap take up 60 dp. Begin at the center of the full sheet.
        val travel = (maxHeight / 2f - 30.dp - inset - art / 2f).coerceAtLeast(0.dp)
        val visible by remember(reveal) { derivedStateOf { reveal.value > .28f } }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = visible)
                .padding(top = inset, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.graphicsLayer {
                translationY = (1f - reveal.value) * travel.toPx()
                scaleX = 1f + .15f * (1f - reveal.value)
                scaleY = scaleX
            }) { SensorIcon(art) }
            if (visible) {
                Column(Modifier.fillMaxWidth().graphicsLayer {
                    alpha = sensorContentAlpha(reveal.value)
                    translationY = (1f - reveal.value) * 28.dp.toPx()
                }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Heading("Choose your sensor")
                    Spacer(Modifier.height(4.dp))
                    sensors.forEach { (name, drawable) ->
                        Option(name, illustration = drawable) { select(name) }
                    }
                    TextButton(checkAccess, Modifier.fillMaxWidth()) {
                        Text("Already sharing? Check access", color = Palette.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceLogo(size: Dp) {
    Image(painterResource(R.drawable.logo_health_connect), null, Modifier.size(size).clip(RoundedCornerShape(26)))
}

@Composable
private fun SourceCard(connection: GlucoseConnection) {
    Row(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SourceLogo(40.dp)
        Column(Modifier.weight(1f)) {
            Text("Health Connect", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(connection.status, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (connection.refreshing) ActivityIndicator(Modifier.size(18.dp))
    }
}

@Composable
internal fun DexcomPreviewOption(artwork: Int, onClick: () -> Unit) {
    Option("Dexcom preview", illustration = artwork, detail = "View one reading without importing.", onClick = onClick)
}

@Composable
private fun Option(label: String, illustration: Int? = R.drawable.logo_health_connect,
    detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp), 1.dp).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (illustration == R.drawable.logo_health_connect) SourceLogo(30.dp)
        else if (illustration != null) Image(painterResource(illustration), null, Modifier.size(36.dp))
        Column(Modifier.weight(1f).padding(vertical = if (detail == null) 0.dp else 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textSecondary)
    }
}

@Composable
private fun Heading(label: String) {
    Text(label, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary, textAlign = TextAlign.Center)
}

@Composable
private fun Explanation(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
}

@Composable
private fun Step(number: Int, text: String, artwork: Int?, tint: Color) {
    Row(Modifier.fillMaxWidth().softCard().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.sizeIn(minWidth = 28.dp, minHeight = 28.dp).background(tint.copy(.12f), CircleShape),
            contentAlignment = Alignment.Center) {
            Text(number.toString(), color = tint, style = MaterialTheme.typography.titleSmall)
        }
        Text(text, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
        when (artwork) {
            R.drawable.logo_health_connect -> SourceLogo(34.dp)
            null -> Icon(Icons.Outlined.Settings, null, Modifier.size(31.dp), tint = Palette.textSecondary)
            else -> Image(painterResource(artwork), null, Modifier.size(40.dp))
        }
    }
}
