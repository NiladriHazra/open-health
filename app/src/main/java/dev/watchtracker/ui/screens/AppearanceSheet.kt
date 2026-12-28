package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.watchtracker.UiState
import dev.watchtracker.data.ThemeMode
import dev.watchtracker.ui.components.Backdrop
import dev.watchtracker.ui.components.BackdropArt
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.widget.WidgetArt
import dev.watchtracker.widget.WidgetSnapshot
import dev.watchtracker.widget.WidgetStyle
import dev.watchtracker.widget.WidgetSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val ILLUSTRATED = "illustrated_home"

@Composable
private fun appearancePrefs(): SharedPreferences {
    val app = LocalContext.current.applicationContext
    return remember(app) { app.getSharedPreferences("settings", Context.MODE_PRIVATE) }
}

/** Home stays at its current date and scroll position while a background change is applied. */
@Composable
internal fun HomeAppearanceBackdrop() {
    val prefs = appearancePrefs()
    var illustrated by remember(prefs) { mutableStateOf(prefs.getBoolean(ILLUSTRATED, false)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == null || key == ILLUSTRATED) illustrated = store.getBoolean(ILLUSTRATED, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (illustrated) {
        val base = Palette.background
        Box(Modifier.fillMaxWidth().height(490.dp)) {
            Backdrop(BackdropArt.SKY, Palette.isDark, height = 490.dp, fadeTo = base)
            // The pinned date bar uses a solid mask. Ease the sky in below its edge.
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to base, .3f to base, .53f to Color.Transparent),
            ))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppearanceSheet(
    state: UiState,
    onTheme: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
    preview: Boolean = false,
) {
    val app = LocalContext.current.applicationContext
    val scope = LocalLifecycleOwner.current.lifecycleScope
    val prefs = if (preview) null else appearancePrefs()
    var illustrated by rememberSaveable(preview) {
        mutableStateOf(prefs?.getBoolean(ILLUSTRATED, false) ?: true)
    }
    var widget by rememberSaveable(preview) {
        mutableStateOf(if (preview) WidgetSync.DEFAULT_STYLE else WidgetSync.style(app))
    }
    var gallery by rememberSaveable { mutableStateOf(false) }
    val mode = state.themeMode
    val scroll = rememberScrollState()
    if (LocalSettingsStart.current.widgets) LaunchedEffect(scroll) {
        snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
        scroll.scrollTo(scroll.maxValue)
    }

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
        contentColor = Palette.textPrimary,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(onDismiss, Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", Modifier.size(28.dp), tint = Palette.textPrimary)
                }
                Text("Appearance", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary)
            }
            HorizontalDivider(color = Palette.divider)
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)) {
                AppearanceGroup("App theme") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK).forEach { theme ->
                            PreviewOption(theme.label, theme == mode, { onTheme(theme) }, Modifier.weight(1f)) {
                                RingThumbnail(theme, Modifier.fillMaxWidth().aspectRatio(1.16f))
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = Palette.divider)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .selectable(mode == ThemeMode.AUTO, role = Role.RadioButton, onClick = { onTheme(ThemeMode.AUTO) })
                        .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(21.dp), tint = Palette.textSecondary)
                        Column(Modifier.weight(1f)) {
                            Text("Auto", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text("Switch with the time of day", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        if (mode == ThemeMode.AUTO) Icon(Icons.Filled.CheckCircle, null, tint = Palette.textPrimary)
                    }
                }
                AppearanceGroup("Today background") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(true, false).forEach { art ->
                            PreviewOption(if (art) "Illustrated" else "Minimal", illustrated == art, {
                                illustrated = art
                                prefs?.edit()?.putBoolean(ILLUSTRATED, art)?.apply()
                            }, Modifier.weight(1f)) {
                                Box(Modifier.fillMaxWidth().height(124.dp).background(Palette.background)) {
                                    if (art) Backdrop(BackdropArt.SKY, Palette.isDark, height = 124.dp, fadeTo = Palette.background)
                                    RingThumbnail(if (Palette.isDark) ThemeMode.DARK else ThemeMode.LIGHT, Modifier.matchParentSize(), home = true)
                                }
                            }
                        }
                    }
                }
                LauncherChoice(preview)
                AppearanceGroup("Widget theme", group = false) {
                    WidgetStylePicker(widget) { choice ->
                        if (widget != choice) {
                            widget = choice
                            if (!preview) scope.launch { WidgetSync.setStyle(app, choice) }
                        }
                    }
                    WidgetShowcase(widget)
                    TextButton(onClick = { gallery = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("View all widgets", style = MaterialTheme.typography.titleSmall)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                    }
                }
            }
        }
        if (gallery) WidgetPinSheet(preview, initial = widget, onStyleChanged = { widget = it }) {
            gallery = false
        }
    }
}

@Composable
internal fun WidgetStylePicker(selected: WidgetStyle, onSelect: (WidgetStyle) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth < 288.dp * fontScale.coerceAtLeast(1f)) 2 else 4
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetStyle.entries.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { style ->
                        PreviewOption(style.label, selected == style, { onSelect(style) }, Modifier.weight(1f)) {
                            WidgetThumbnail(style)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetShowcase(style: WidgetStyle) {
    val examples = remember {
        listOf(GalleryWidget.TODAY, GalleryWidget.SLEEP, GalleryWidget.ACTIVITY, GalleryWidget.HEALTH)
    }
    val pager = rememberPagerState { examples.size }
    val sample = remember { GallerySample() }
    val scope = rememberCoroutineScope()
    val reduced = rememberReduceMotion()
    fun move(delta: Int) {
        val page = (pager.currentPage + delta).coerceIn(examples.indices)
        scope.launch {
            if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page)
        }
    }
    HorizontalDivider(Modifier.padding(top = 4.dp), color = Palette.divider)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton({ move(-1) }, enabled = pager.currentPage > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous widget preview")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(examples[pager.currentPage].title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("Sample data · ${pager.currentPage + 1} of ${examples.size}",
                style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        }
        GlassIconButton({ move(1) }, enabled = pager.currentPage < examples.lastIndex) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next widget preview")
        }
    }
    HorizontalPager(state = pager, pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { page ->
        WidgetArtwork(sample, examples[page], style)
    }
    Text("One style for all widgets", Modifier.fillMaxWidth().padding(vertical = 4.dp),
        textAlign = TextAlign.Center, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun AppearanceGroup(title: String, group: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Column(Modifier.fillMaxWidth().then(if (group) Modifier.selectableGroup() else Modifier).clip(RoundedCornerShape(20.dp))
            .background(Palette.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun PreviewOption(label: String, chosen: Boolean, select: () -> Unit, modifier: Modifier, art: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val edge by animateColorAsState(if (chosen) Palette.textPrimary else Palette.hairline, label = "appearance selection")
    Column(modifier.pressSquish().clip(shape).border(if (chosen) 1.6.dp else .7.dp, edge, shape)
        .selectable(chosen, role = Role.RadioButton, onClick = select).padding(3.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))) {
            art()
            if (chosen) Icon(Icons.Filled.CheckCircle, null,
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp).background(Palette.surface, RoundedCornerShape(50)),
                tint = Palette.textPrimary)
        }
        Text(label, Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 7.dp),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
            color = if (chosen) Palette.textPrimary else Palette.textSecondary)
    }
}

@Composable
private fun LauncherChoice(preview: Boolean) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var current by rememberSaveable(preview) { mutableStateOf<LauncherStyle?>(if (preview) LauncherStyle.WOVEN else null) }
    var pending by rememberSaveable(preview) { mutableStateOf<LauncherStyle?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(context, preview) {
        if (!preview) {
            current = withContext(Dispatchers.IO) { runCatching { LauncherStyle.current(context) }.getOrNull() }
            error = current == null
        }
    }

    AppearanceGroup("App icon") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LauncherStyle.entries.forEach { choice ->
                PreviewOption(choice.alias, current == choice, {
                    if (!saving && choice != current) pending = choice
                }, Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                        LauncherMark(choice, Modifier.size(60.dp))
                    }
                }
            }
        }
        if (error) Text("Couldn’t update the icon. Try again.", style = MaterialTheme.typography.bodyMedium,
            color = Palette.textPrimary)
    }

    pending?.let { choice ->
        AlertDialog(
            onDismissRequest = { if (!saving) pending = null },
            icon = { LauncherMark(choice, Modifier.size(64.dp)) },
            title = { Text("Use the ${choice.alias} icon?") },
            text = { Text(if (preview) "This preview won’t change your home screen."
                else "Your launcher may move the shortcut or apply its own colors.") },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    if (preview) {
                        current = choice
                        pending = null
                    } else {
                        saving = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching { choice.applyTo(context) }
                            }
                            if (result.isSuccess) current = choice
                            error = result.isFailure
                            pending = null
                            saving = false
                        }
                    }
                }) { Text(if (preview) "Preview" else "Change icon") }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { pending = null }) { Text("Cancel") } })
    }
}

/** Preview the same 72 dp viewport Android uses inside a 108 dp adaptive icon. */
@Composable
internal fun LauncherMark(style: LauncherStyle, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(29))) {
        val layer = Modifier.matchParentSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }
        style.background?.let { Image(painterResource(it), null, layer) }
        Image(painterResource(style.strap), null, layer)
    }
}

@Composable
private fun RingThumbnail(mode: ThemeMode, modifier: Modifier, home: Boolean = false) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun panel(dark: Boolean) {
            val bg = if (dark) Color(0xFF111217) else Color(0xFFF4F5F9)
            val card = if (dark) Color(0xFF25262D) else Color.White
            val line = if (dark) Color.White.copy(.24f) else Color.Black.copy(.14f)
            val radius = CornerRadius(w * .055f)
            if (!home) {
                drawRect(bg)
                drawRoundRect(line, Offset(.08f * w, .12f * h), Size(.39f * w, .045f * h), radius)
                drawCircle(line, .047f * w, Offset(.87f * w, .14f * h))
            }
            val y = h * if (home) .34f else .26f
            val bar = if (home) h * .36f else h * .46f
            drawRoundRect(card, Offset(.06f * w, y), Size(.88f * w, bar), radius)
            val ring = minOf(.19f * w, .65f * bar)
            val stroke = Stroke(ring * .13f, cap = StrokeCap.Round)
            listOf(Color(0xFFFF9C47), Color(0xFF43C492), Color(0xFF9583EF)).forEachIndexed { i, color ->
                val c = Offset((.217f + .283f * i) * w, y + bar / 2f)
                drawCircle(line, ring / 2, c, style = stroke)
                drawArc(color, -90f, 132f + i * 74f, false, c - Offset(ring, ring) / 2f, Size(ring, ring), style = stroke)
            }
            drawRoundRect(card, Offset(.06f * w, h * .77f), Size(.88f * w, h * .16f), radius)
            drawRoundRect(line, Offset(.13f * w, h * .83f), Size(.55f * w, h * .03f), radius)
        }
        if (mode == ThemeMode.SYSTEM) {
            clipRect(right = w / 2) { panel(false) }
            clipRect(left = w / 2) { panel(true) }
        } else panel(mode == ThemeMode.DARK)
    }
}

/** Use the real widget renderer with an isolated sample, including the transparent style. */
@Composable
private fun WidgetThumbnail(style: WidgetStyle) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<ImageBitmap?>(null, context, style) {
        value = withContext(Dispatchers.Default) {
            val sample = WidgetSnapshot(date = LocalDate.now(), recovery = 78, strain = 9.2, sleepPerformance = 86,
                sleepMinutes = 424, hrv = 52, restingHr = 58, steps = 8521, updatedAtMillis = 0L)
            WidgetArt.today(context, 220f, 156f, sample, style).asImageBitmap()
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1.16f)
        .background(Brush.linearGradient(listOf(Color(0xFF7C87A0), Color(0xFF344567)))).padding(3.dp),
        contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, null, Modifier.fillMaxWidth()) }
    }
}
