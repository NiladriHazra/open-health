package dev.watchtracker.ui.screens

import androidx.compose.material.icons.outlined.Brush
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.PaddingValues
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.ShareGlyph
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.workout.imageUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.imageIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

@Composable
internal fun DayShare(day: DayMetrics) {
    var open by rememberSaveable(day.date) { mutableStateOf(false) }
    dev.watchtracker.ui.components.PairAction("Share daily summary", { open = true }) {
        Icon(ShareGlyph, null, Modifier.size(23.dp), tint = Palette.textPrimary)
    }
    if (open) DayShareSheet(day) { open = false }
}

internal data class ShareStart(
    val tab: String = "Overview", val choices: ShareChoices? = null, val editing: Boolean = false,
    val lower: Boolean = false,
    val sampleSave: (suspend (Bitmap) -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayShareSheet(day: DayMetrics, initial: ShareStart = ShareStart(), close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fixture = homeMealSample()
    val all = fixture ?: remember(context) { FoodStore(context).entries }.collectAsState().value.orEmpty()
    val zone = ZoneId.systemDefault()
    val sections = remember(day, all, zone) { shareSections(day, all, zone) }
    var tab by rememberSaveable(day.date) { mutableStateOf(initial.tab) }
    val section = tab.takeIf { it in sections } ?: sections.keys.firstOrNull().orEmpty()
    val defaults = ShareChoices(Palette.isDark, vertical = true)
    var options by rememberSaveable(day.date) {
        mutableStateOf(initial.choices?.let { mapOf(initial.tab to it) }.orEmpty())
    }
    var draft by rememberSaveable(day.date, section) { mutableStateOf(if (initial.editing) initial.choices else null) }
    val choices = draft ?: options[section] ?: defaults
    val metrics = sections[section].orEmpty()
    val summary = choices.snapshot(section, day.date, metrics)
    val face = remember(context) { runCatching { context.resources.getFont(dev.watchtracker.R.font.inter_semibold) }.getOrNull() }
    val image by produceState<Pair<ShareSummary, Bitmap>?>(null, summary) {
        value = if (summary.fields.isEmpty()) null else summary to withContext(Dispatchers.Default) { summary.render(face) }
    }
    val preview = image?.takeIf { it.first == summary }?.second
    var pending by remember { mutableStateOf<Pair<Bitmap, Int>?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun action(block: suspend () -> Unit) {
        busy = true
        notice = null
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Couldn’t export the image. Please try again." }
            finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val staged = pending
        pending = null
        if (uri != null && staged != null) action {
            withContext(Dispatchers.IO) {
                val bitmap = staged.first.withBackground(staged.second)
                checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))
                }
            }
            notice = "Image saved"
        }
    }
    val backgrounds = listOf(0, 0xffeceef2.toInt(), 0xffd5e3f3.toInt(), 0xffd3e8dd.toInt(), 0xfff2dccd.toInt(), 0xff232429.toInt())
    val pager = rememberPagerState { backgrounds.size }
    val backdrop = backgrounds[pager.settledPage]
    LaunchedEffect(preview) {
        val saveSample = initial.sampleSave
        if (preview != null && fixture != null && saveSample != null) {
            saveSample(preview)
            notice = "Sample image saved"
        }
    }
    val saved = notice in setOf("Image saved", "Image copied", "Sample image saved")
    LaunchedEffect(notice) {
        if (saved) {
            kotlinx.coroutines.delay(3800)
            notice = null
        }
    }
    val enabled = preview != null && pending == null && !busy && !pager.isScrollInProgress && fixture == null
    val editing = draft != null
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        contentColor = Palette.textPrimary, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        BackHandler(enabled = editing) { draft = null }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.93f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton({ if (editing) draft = null else close() }) {
                    Icon(Icons.Outlined.Close, if (editing) "Cancel changes" else "Close")
                }
                if (saved && !editing) {
                    Row(Modifier.weight(1f).clip(CircleShape).background(Palette.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = Palette.textPrimary, modifier = Modifier.size(18.dp))
                        Text(notice.orEmpty(), style = MaterialTheme.typography.labelLarge)
                    }
                } else Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (editing) "Customize" else "Share", style = MaterialTheme.typography.titleMedium)
                    if (!editing) Text("Only what you see is included", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                if (editing) GlassIconButton({ options = options + (section to choices); draft = null },
                    enabled = summary.fields.isNotEmpty()) { Icon(Icons.Outlined.Check, "Apply changes") }
                else Spacer(Modifier.width(48.dp))
            }
            if (sections.isEmpty()) {
                Text("There are no readings to share for this day.", color = Palette.textSecondary)
                return@Column
            }
            val scroll = key(editing) { rememberScrollState() }
            LaunchedEffect(scroll) {
                if (editing && initial.lower) scroll.scrollTo(Int.MAX_VALUE)
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editing) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sections.keys.forEach { name -> ShareTab(name, section == name) { tab = name; notice = null } }
                    }
                }
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                val cardWide = if (editing) 200.dp else 250.dp
                val side = ((maxWidth - cardWide) / 2).coerceAtLeast(0.dp)
                HorizontalPager(pager, Modifier.fillMaxWidth().height(cardWide * 1.48f), contentPadding = PaddingValues(horizontal = side),
                    pageSpacing = 28.dp, userScrollEnabled = !editing && !busy) { page ->
                    val background = backgrounds[page]
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).drawWithCache {
                        val square = 24.dp.toPx()
                        onDrawBehind {
                            if (background != 0) drawRect(Color(background)) else {
                                drawRect(Color(0xff6d6e74))
                                for (x in 0..(size.width / square).toInt()) for (y in 0..(size.height / square).toInt()) {
                                    if ((x + y) % 2 == 0) drawRect(Color(0xff74757b),
                                        androidx.compose.ui.geometry.Offset(x * square, y * square), androidx.compose.ui.geometry.Size(square, square))
                                }
                            }
                        }
                    }, contentAlignment = Alignment.Center) {
                        if (background == 0) Text("TRANSPARENT", Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
                            color = Color.White.copy(alpha = .55f), style = MaterialTheme.typography.labelSmall)
                        if (preview != null) Image(preview.asImageBitmap(),
                            section + summary.fields.joinToString { " ${it.label} ${it.value}" },
                            Modifier.fillMaxSize(.82f))
                        else if (summary.fields.isNotEmpty()) ActivityIndicator()
                    }
                }
                }
                if (!editing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        backgrounds.indices.forEach { i ->
                            Box(Modifier.size(7.dp).background(if (i == pager.currentPage) Palette.textPrimary else Palette.track, CircleShape))
                        }
                    }
                    Row(Modifier.padding(top = 2.dp, bottom = 4.dp).pressSquish(.96f).cardSurface(CircleShape, 8.dp)
                        .clickable(role = Role.Button) { notice = null; draft = choices }
                        .heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Outlined.Brush, null, Modifier.size(19.dp), tint = Palette.textPrimary)
                        Text("Customize", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    }
                } else {
                    ShareChoice("Layout", "Horizontal", "Vertical", choices.vertical) { draft = choices.copy(vertical = it) }
                    ShareChoice("Mode", "Light", "Dark", choices.dark) { draft = choices.copy(dark = it) }
                    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp)) {
                        metrics.forEach { field ->
                            val on = field.label !in choices.hidden
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(field.label, Modifier.weight(1f))
                                Text(field.value, Modifier.padding(end = 12.dp), color = Palette.textSecondary)
                                Switch(on, {
                                    draft = choices.copy(hidden = if (it) choices.hidden - field.label else choices.hidden + field.label)
                                }, enabled = !on || summary.fields.size > 1)
                            }
                        }
                        HorizontalDivider(color = Palette.divider)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Date", Modifier.weight(1f))
                            Switch(choices.date, { draft = choices.copy(date = it) })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (!editing) {
                HorizontalDivider(color = Palette.divider)
                val status = notice.takeUnless { saved } ?: if (fixture != null) "Sample preview · Export is off" else null
                if (status != null) Text(status, Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = TextAlign.Center,
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp)) {
                    ShareAction("Save image", Icons.Outlined.Download, enabled) {
                        pending = preview?.let { it to backdrop }
                        try { save.launch("Open Health - $section.png") }
                        catch (_: Exception) { pending = null; notice = "Couldn’t open the file picker." }
                    }
                    ShareAction("Copy image", Icons.Outlined.ContentCopy, enabled) {
                        preview?.let { bitmap -> action {
                            val clip = withContext(Dispatchers.IO) {
                                val uri = imageUri(context, bitmap.withBackground(backdrop))
                                ClipData.newUri(context.contentResolver, "Open Health", uri).apply {
                                    description.extras = android.os.PersistableBundle().apply {
                                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                                    }
                                }
                            }
                            checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
                            notice = "Image copied"
                        } }
                    }
                    ShareAction("Share", ShareGlyph, enabled) {
                        preview?.let { bitmap -> action {
                            val intent = withContext(Dispatchers.IO) { imageIntent(context, bitmap.withBackground(backdrop), "Share daily summary") }
                            context.startActivity(intent)
                        } }
                    }
                }
            }
        }
    }
}

/** The saved picture is the tall card you saw in the preview, at the same proportions. */
private fun Bitmap.withBackground(color: Int): Bitmap {
    if (color == 0) return this
    val wide = 1440f
    val tall = wide * 1.48f
    val scale = .82f * minOf(wide / width, tall / height)
    val x = (wide - width * scale) / 2
    val y = (tall - height * scale) / 2
    return Bitmap.createBitmap(wide.toInt(), tall.toInt(), Bitmap.Config.ARGB_8888).also {
        val canvas = Canvas(it)
        canvas.drawColor(color)
        canvas.drawBitmap(this, null, android.graphics.RectF(x, y, wide - x, tall - y),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    }
}

/** A section of the day: black when it's the one shown, pale grey otherwise. */
@Composable
private fun ShareTab(label: String, on: Boolean, choose: () -> Unit) = Box(
    Modifier.heightIn(min = 40.dp).clip(CircleShape).background(if (on) Palette.textPrimary else Palette.surfaceHigh.copy(alpha = .7f))
        .selectable(on, role = Role.Tab, onClick = choose).padding(horizontal = 17.dp, vertical = 9.dp),
    contentAlignment = Alignment.Center,
) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.background else Palette.textSecondary) }

@Composable
private fun ShareChoice(label: String, left: String, right: String, selected: Boolean, choose: (Boolean) -> Unit) {
    Text(label, Modifier.fillMaxWidth(), color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(left, right).forEachIndexed { index, name ->
            val on = selected == (index == 1)
            FilterChip(on, { choose(index == 1) }, { Text(name) }, Modifier.weight(1f).heightIn(min = 48.dp),
                trailingIcon = if (on) ({ Icon(Icons.Outlined.Check, null, Modifier.size(17.dp)) }) else null)
        }
    }
}

@Composable
private fun RowScope.ShareAction(label: String, icon: ImageVector, enabled: Boolean, act: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(enabled, role = Role.Button, onClick = act)
        .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val tint = if (enabled) Palette.textPrimary else Palette.textSecondary
        Box(Modifier.padding(4.dp).size(54.dp).cardSurface(CircleShape, 8.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Text(label, textAlign = TextAlign.Center, color = tint, style = MaterialTheme.typography.labelMedium)
    }
}
