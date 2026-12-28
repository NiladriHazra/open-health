package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.ShareGlyph
import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.imageIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal fun boundedVisualPan(offset: Offset, size: IntSize, zoom: Float): Offset {
    if (zoom <= 1f || size == IntSize.Zero) return Offset.Zero
    val extra = (zoom - 1f) / 2f
    val x = size.width * extra
    val y = size.height * extra
    return Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
}

@Composable
internal fun AtomVisualViewer(
    visual: AtomVisual, ink: Color, selected: Int, select: (Int) -> Unit, close: () -> Unit,
) {
    Dialog(onDismissRequest = close, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
    )) {
        val context = LocalContext.current
        val sample = isAtomPreview()
        val localCopy = LocalReplyClipboard.current
        val scope = rememberCoroutineScope()
        val image = rememberGraphicsLayer()
        var sharing by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf<String?>(null) }
        var zoom by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var bounds by remember { mutableStateOf(IntSize.Zero) }
        fun transform(scale: Float, pan: Offset = Offset.Zero) {
            val target = (zoom * scale).coerceIn(1f, 5f)
            offset = boundedVisualPan(offset * (target / zoom) + pan, bounds, target)
            zoom = target
        }
        fun reset() {
            zoom = 1f
            offset = Offset.Zero
        }
        val gestures = rememberTransformableState { scale, pan, _ -> transform(scale, pan) }
        fun copy() {
            val copied = if (sample) localCopy?.invoke(visual.plain) == true else runCatching {
                val clip = ClipData.newPlainText("Open Health", visual.plain)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
            }.isSuccess
            status = if (copied) "Copied" else "Couldn’t copy"
        }
        fun share() {
            if (sharing || sample) return
            status = null
            sharing = true
            scope.launch {
                try {
                    val bitmap = image.toImageBitmap().asAndroidBitmap()
                    val chooser = withContext(Dispatchers.IO) { imageIntent(context, bitmap, "Share image") }
                    context.startActivity(chooser)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    status = "Couldn’t share the image. Try again."
                } finally {
                    sharing = false
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = Palette.surface, contentColor = Palette.textPrimary) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close visual") }
                    Spacer(Modifier.weight(1f))
                    GlassIconButton(::copy) {
                        Icon(Icons.Outlined.ContentCopy, if (visual is AtomChart) "Copy chart values" else "Copy description")
                    }
                    if (!sample) GlassIconButton(::share, enabled = !sharing && bounds.width > 0) {
                        if (sharing) ActivityIndicator(Modifier.size(20.dp), color = ink)
                        else Icon(ShareGlyph, "Share full image as PNG")
                    }
                }
                status?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center) {
                    // Record only the untransformed panel. Zoom, controls and chat text stay out of the PNG.
                    Column(Modifier.fillMaxWidth().clipToBounds()
                        .onSizeChanged { bounds = it; offset = boundedVisualPan(offset, it, zoom) }
                        .transformable(gestures, canPan = { zoom > 1f })
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { if (zoom > 1f) reset() else transform(2f) })
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .drawWithContent {
                            image.record { this@drawWithContent.drawContent() }
                            drawLayer(image)
                        }.background(Palette.surface).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(visual.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                        when (visual) {
                            is AtomSketch -> {
                                SketchPlot(visual, ink)
                                Text(visual.alt, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                            }
                            is AtomChart -> {
                                Text("${visual.labels[selected]}  ·  ${visual.valueText(selected)}",
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    style = MaterialTheme.typography.titleMedium)
                                AtomChartPlot(visual, ink, selected, selected.toFloat(), Modifier.fillMaxWidth()
                                    .height(200.dp).pointerInput(visual) {
                                        detectTapGestures { select(visual.nearest(it.x / size.width)) }
                                    })
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(visual.labels.first(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                                    Text(visual.labels.last(), Modifier.weight(1f), textAlign = TextAlign.End,
                                        style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
                if (visual is AtomChart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ select(selected - 1) }, enabled = selected > 0) {
                            Icon(Icons.Outlined.ChevronLeft, "Previous reading")
                        }
                        Text("${selected + 1} of ${visual.labels.size}", style = MaterialTheme.typography.labelLarge)
                        IconButton({ select(selected + 1) }, enabled = selected < visual.labels.lastIndex) {
                            Icon(Icons.Outlined.ChevronRight, "Next reading")
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton({ transform(.5f) }, enabled = zoom > 1f) {
                        Icon(Icons.Outlined.Remove, "Zoom out")
                    }
                    TextButton(::reset, enabled = zoom > 1f) {
                        Text(if (zoom > 1f) "Reset · ${(zoom * 100).roundToInt()}%" else "100%")
                    }
                    GlassIconButton({ transform(2f) }, enabled = zoom < 5f) {
                        Icon(Icons.Outlined.Add, "Zoom in")
                    }
                }
            }
        }
    }
}
