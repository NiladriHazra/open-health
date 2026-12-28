package dev.watchtracker.ui.food

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.screens.CoachDraft
import dev.watchtracker.ui.screens.CoachFileSession
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

/** Mounted only from the explicit meal camera action. The photo library and text editor
 * remain available with no camera hardware, a denied grant, or an unavailable provider. */
@Composable
internal fun MealCamera(
    session: CoachFileSession, draft: CoachDraft, replacing: Int?,
    onImport: () -> Unit, describe: () -> Unit, close: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val owner = LocalLifecycleOwner.current
    val capable = remember(app) { app.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    fun granted() = ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var authorized by remember { mutableStateOf(granted()) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        requesting = false
        authorized = it
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { authorized = granted() }
    LaunchedEffect(Unit) {
        if (capable && !authorized && !requested) {
            requested = true
            requesting = true
            runCatching { request.launch(Manifest.permission.CAMERA) }.onFailure { requesting = false }
        }
    }
    val lens = if (capable && authorized && !unavailable) remember(owner, draft, replacing, attempt) {
        MealLens(app, owner, session, draft, replacing)
    } else null
    if (lens != null) {
        DisposableEffect(lens) { onDispose { lens.close() } }
        LaunchedEffect(lens, lens.unavailable, lens.streaming) {
            if (lens.unavailable) unavailable = true
            else if (!lens.streaming) {
                delay(12_000)
                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) unavailable = true
            }
        }
    }
    val busy = lens?.busy == true
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false,
    )) {
        val view = LocalView.current
        val window = (view.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            if (window != null) WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            onDispose {}
        }
        DarkGlass(Color.Black) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            val wide = maxWidth > maxHeight
            val preview: @Composable () -> Unit = {
                if (lens != null) {
                    LiveMealPreview(lens, wide)
                } else if (requesting) {
                    ActivityIndicator(color = Color.White)
                } else {
                    val denied = capable && !authorized
                    Column(Modifier.widthIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (denied) "Camera access is off" else "Camera unavailable",
                            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, color = Color.White)
                        Text("Import a photo or describe your meal.", color = Color.LightGray,
                            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                        if (denied) TextButton({
                            val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null))
                            runCatching { context.startActivity(settings) }.onFailure { unavailable = true }
                        }) { Text("Open app settings", color = Color.White) }
                        else if (capable) GlassTextButton({ attempt++; unavailable = false }) { Text("Try again") }
                    }
                }
            }
            val dismiss: @Composable () -> Unit = {
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close camera", tint = Color.White) }
            }
            val flash: @Composable () -> Unit = {
                if (lens != null && lens.flashAvailable) GlassIconButton(lens::toggleFlash, enabled = lens.streaming && !busy) {
                    Icon(if (lens.flash) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                        if (lens.flash) "Turn flash off" else "Turn flash on",
                        Modifier.size(22.dp),
                        tint = if (lens.flash) Color(0xffffdf77) else Color.White)
                }
            }
            val shutter: @Composable () -> Unit = {
                Shutter(lens?.streaming == true && !busy, busy) { lens?.capture(close) }
            }
            val gallery: @Composable () -> Unit = { CameraAction("Import", Icons.Outlined.PhotoLibrary, !busy, onImport) }
            val editor: @Composable () -> Unit = { CameraAction("Describe", Icons.Outlined.Edit, !busy, describe) }
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.fillMaxHeight().padding(8.dp), verticalArrangement = Arrangement.SpaceBetween) { dismiss(); flash() }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { preview() }
                    Column(Modifier.width(108.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                        gallery(); shutter(); editor()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        dismiss(); flash()
                    }
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { preview() }
                    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { gallery() }
                        shutter()
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { editor() }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun LiveMealPreview(lens: MealLens, wide: Boolean) {
    Box(Modifier.aspectRatio(if (wide) 4f / 3f else 3f / 4f)
        .clip(RoundedCornerShape(22.dp)).background(Color(0xff101010))) {
        AndroidView(
            factory = { context ->
                PreviewView(context).apply {
                    // TextureView respects rounded clipping, the overlay and Compose transitions.
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    lens.attach(this)
                }
            },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Live meal camera preview" },
        )
        if (!lens.streaming) ActivityIndicator(Modifier.align(Alignment.Center).size(30.dp), color = Color.White)
        Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter)
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.74f))))
            .padding(horizontal = 12.dp).padding(top = 42.dp, bottom = if (wide) 8.dp else 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(lens.issue ?: "Take a photo", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            if (!wide) Text("Frame your food or receipt.", color = Color.White,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            if (lens.stops.isNotEmpty()) {
                Spacer(Modifier.height(if (wide) 6.dp else 14.dp))
                Row(Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    lens.stops.forEach { stop ->
                        val active = abs(lens.zoom - stop) < .02f
                        val label = if (stop % 1f == 0f) "${stop.toInt()}×" else String.format(Locale.US, "%.1f×", stop)
                        GlassIconButton({ lens.zoomTo(stop) }, Modifier.semantics { selected = active },
                            enabled = !lens.busy && lens.streaming, prominent = active) {
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Shutter(enabled: Boolean, busy: Boolean, capture: () -> Unit) {
    Box(Modifier.size(78.dp).clip(CircleShape).border(2.dp, Color.White.copy(if (enabled) .82f else .34f), CircleShape)
        .semantics { contentDescription = if (busy) "Taking photo" else "Take photo" }
        .clickable(enabled = enabled, role = Role.Button, onClick = capture).padding(6.dp)
        .background(if (enabled) Color.White else Color.DarkGray, CircleShape), contentAlignment = Alignment.Center) {
        if (busy) ActivityIndicator(Modifier.size(28.dp), color = Color.White)
    }
}

@Composable
private fun CameraAction(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) =
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        DarkGlass { GlassIconButton(onClick, enabled = enabled, size = 52.dp) { Icon(icon, label, Modifier.size(24.dp)) } }
        Text(label, Modifier.clearAndSetSemantics { }, color = if (enabled) Color.White else Color.Gray, style = MaterialTheme.typography.labelMedium)
    }
