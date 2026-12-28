package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.watchtracker.domain.EnergySource
import dev.watchtracker.ui.food.Macro
import dev.watchtracker.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.fadingEdges
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.domain.AiPlan
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.widget.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Match the grid requested in each provider XML. The launcher controls the final dimensions. */
internal enum class GallerySize(val columns: Int, val rows: Int, val width: Float, val height: Float) {
    SQUARE(2, 2, 170f, 170f),
    STRIP(4, 1, 350f, 82f),
    WIDE(4, 2, 350f, 170f);

    val label = "$columns × $rows"
    val spoken = "$columns by $rows"
    val shape = RoundedCornerShape(if (rows == 1) 28 else 15)
}

internal enum class GalleryWidget(
    val title: String,
    val receiver: Class<out OpenWatchReceiver>,
    val size: GallerySize = GallerySize.SQUARE,
) {
    TODAY("Today", TodayWidgetReceiver::class.java, GallerySize.WIDE),
    HEALTH("Health monitor", HealthWidgetReceiver::class.java, GallerySize.WIDE),
    STRESS("Stress", StressWidgetReceiver::class.java),
    BANK("Energy Bank", MorningEnergyWidgetReceiver::class.java),
    WATER("Hydration", HydrationWidgetReceiver::class.java),
    ENERGY("Today’s food", EnergyWidgetReceiver::class.java, GallerySize.WIDE),
    GOALS("Nutrition goals", NutritionGoalsWidgetReceiver::class.java, GallerySize.WIDE),
    NET("Net energy", NetWidgetReceiver::class.java),
    MACROS("Macro balance", MacroWidgetReceiver::class.java),
    SLEEP("Sleep", SleepWidgetReceiver::class.java),
    RECOVERY("Recovery", RecoveryWidgetReceiver::class.java),
    STATS("Stats", StatsWidgetReceiver::class.java, GallerySize.STRIP),
    ACTIVITY("Activity", ActivityWidgetReceiver::class.java),
    QUICK("Quick log", QuickLogWidgetReceiver::class.java, GallerySize.STRIP),
    MEDICINE("Medicine", MedicineWidgetReceiver::class.java),
    ATOM("Atom", AtomWidgetReceiver::class.java, GallerySize.STRIP),
    AGE("Biological age", BioAgeWidgetReceiver::class.java),
}

internal enum class WidgetGroup(val label: String, vararg groups: List<GalleryWidget>) {
    DAY("Daily",
        listOf(GalleryWidget.TODAY),
        listOf(GalleryWidget.BANK, GalleryWidget.WATER),
        listOf(GalleryWidget.HEALTH)),
    FOOD("Food",
        listOf(GalleryWidget.ENERGY),
        listOf(GalleryWidget.MACROS, GalleryWidget.NET),
        listOf(GalleryWidget.GOALS)),
    BODY("Body",
        listOf(GalleryWidget.ACTIVITY, GalleryWidget.RECOVERY),
        listOf(GalleryWidget.STATS),
        listOf(GalleryWidget.SLEEP, GalleryWidget.STRESS)),
    MORE("More",
        listOf(GalleryWidget.QUICK),
        listOf(GalleryWidget.MEDICINE, GalleryWidget.AGE),
        listOf(GalleryWidget.ATOM));

    val rows = groups.toList()
    val widgets = rows.flatten()
}

internal enum class WidgetExample(val title: String) {
    FULL("Full day"), PARTIAL("Partial day"), EMPTY("No readings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WidgetPinSheet(
    preview: Boolean,
    initial: WidgetStyle? = null,
    onStyleChanged: ((WidgetStyle) -> Unit)? = null,
    initialExample: WidgetExample = WidgetExample.FULL,
    initialWidget: GalleryWidget? = null,
    initialWide: Boolean = false,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    val scope = LocalLifecycleOwner.current.lifecycleScope
    var pin by remember(preview) { mutableStateOf(!preview && manager.isRequestPinAppWidgetSupported) }
    var style by rememberSaveable(preview, initial) {
        mutableStateOf(initial ?: if (preview) WidgetSync.DEFAULT_STYLE else WidgetSync.style(context))
    }
    var example by rememberSaveable(initialExample) { mutableStateOf(initialExample) }
    val sample = remember(example) { GallerySample(example) }
    var group by rememberSaveable(initialWidget) {
        mutableStateOf(WidgetGroup.entries.firstOrNull { initialWidget != null && initialWidget in it.widgets } ?: WidgetGroup.DAY)
    }
    var customizing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(initialWidget, initialWide) {
        mutableStateOf(initialWidget.takeIf { initialWide })
    }
    var expanded by rememberSaveable(initialWidget, initialWide) {
        mutableStateOf(initialWide && initialWidget != null && initialWidget.size != GallerySize.WIDE)
    }
    val actions = remember { BringIntoViewRequester() }
    LaunchedEffect(selected, expanded, pin) {
        if (selected != null) {
            withFrameNanos { }
            actions.bringIntoView()
        }
    }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.background,
        contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Widgets", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    Text(if (pin) "Sample data · Tap for options" else "Sample data", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                GlassTextButton({ customizing = !customizing; selected = null }, prominent = true) {
                    Text(if (customizing) "Done" else "Style")
                }
                GlassIconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Close widgets", tint = Palette.textPrimary) }
            }
            RubberSegment(WidgetGroup.entries.map { it.label }, group.ordinal, {
                group = WidgetGroup.entries[it]
                selected = null
            }, Modifier.fillMaxWidth().padding(vertical = 10.dp), height = 40.dp)
            key(group) {
                val first = selected?.let { tile -> group.rows.indexOfFirst { tile in it } } ?: 0
                val scroll = rememberLazyListState(initialFirstVisibleItemIndex = if (customizing) 0 else first.coerceAtLeast(0))
                LaunchedEffect(customizing) {
                    if (customizing) scroll.scrollToItem(0)
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f).fadingEdges(scroll, 18.dp), state = scroll,
                    contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (customizing) item("style") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Style for all widgets", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            WidgetStylePicker(style) { choice ->
                                if (style != choice) {
                                    style = choice
                                    onStyleChanged?.invoke(choice)
                                    if (!preview) scope.launch { WidgetSync.setStyle(context.applicationContext, choice) }
                                }
                            }
                            Text("Preview data", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            RubberSegment(WidgetExample.entries.map { it.title }, example.ordinal,
                                { example = WidgetExample.entries[it] }, Modifier.fillMaxWidth(), height = 42.dp)
                        }
                    }
                    items(group.rows, key = { it.first().name }) { row ->
                        val active = selected?.takeIf { it in row }
                        val enlarged = active != null && expanded
                        Column(Modifier.widthIn(max = 350.dp).fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { widget ->
                                    if (!enlarged || widget == active) key(widget) {
                                        val size = if (enlarged) GallerySize.WIDE else widget.size
                                        val open = widget == active
                                        val action = if (open) "Hide" else "Show"
                                        val outline = if (open) Modifier.border(2.dp, Palette.accent, size.shape) else Modifier
                                        Box(Modifier.weight(1f).then(outline).clip(size.shape)
                                            .semantics { stateDescription = if (open) "Options shown" else "Options hidden" }
                                            .clickable(role = Role.Button, onClickLabel = "$action ${widget.title} options") {
                                                selected = if (open) null else widget
                                                expanded = false
                                            }) {
                                            WidgetArtwork(sample, widget, style, size)
                                        }
                                    }
                                }
                            }
                            if (active != null) {
                                WidgetOptions(active, enlarged, pin, Modifier.bringIntoViewRequester(actions),
                                    onResize = { expanded = !expanded },
                                    onPin = {
                                        val accepted = try {
                                            manager.requestPinAppWidget(ComponentName(context, active.receiver), null, null)
                                        } catch (_: IllegalStateException) {
                                            false
                                        } catch (_: SecurityException) {
                                            false
                                        }
                                        if (accepted) onDismiss() else pin = false
                                    })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetOptions(
    widget: GalleryWidget,
    enlarged: Boolean,
    pin: Boolean,
    modifier: Modifier,
    onResize: () -> Unit,
    onPin: () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(widget.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(if (enlarged) "4 × 2 preview" else widget.size.label,
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            if (widget.size != GallerySize.WIDE) {
                IconButton(onResize) {
                    Icon(if (enlarged) Icons.Outlined.CloseFullscreen else Icons.Outlined.OpenInFull,
                        if (enlarged) "Restore ${widget.size.spoken} preview" else "Preview ${widget.title} at 4 by 2",
                        tint = Palette.textPrimary)
                }
            }
            if (pin) TextButton(onClick = onPin) { Text("Add to Home", color = Palette.accent) }
        }
        if (!pin) Text("Hold your Home screen and tap Widgets.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodySmall)
        if (enlarged) Text("Resize from ${widget.size.label} on your Home screen.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        if (widget == GalleryWidget.ENERGY) Text("Log with photo, barcode, text or search.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

// Texture decodes a full background for each launcher rendering. Bound work during tab/style changes.
private val previewDispatcher = Dispatchers.Default.limitedParallelism(2)
private val textureDispatcher = previewDispatcher.limitedParallelism(1)

@Composable
internal fun WidgetArtwork(
    sample: GallerySample,
    widget: GalleryWidget,
    style: WidgetStyle,
    size: GallerySize = GallerySize.WIDE,
) {
    val app = LocalContext.current.applicationContext
    val image by key(app, widget, style, size, sample) {
        produceState<ImageBitmap?>(null) {
            val renderer = if (style == WidgetStyle.TEXTURE) textureDispatcher else previewDispatcher
            value = withContext(renderer) {
                sample.draw(app, widget, style, size).also { it.prepareToDraw() }.asImageBitmap()
            }
        }
    }
    val backdrop = if (style == WidgetStyle.CLEAR) {
        Modifier.background(Brush.linearGradient(listOf(Color(0xFF536289), Color(0xFF203B55), Color(0xFF33445C))))
    } else Modifier.background(Palette.chip)
    Box(Modifier.fillMaxWidth().aspectRatio(size.width / size.height)
        .clip(size.shape).then(backdrop)
        .semantics { contentDescription = "${widget.title} widget preview, ${size.spoken}, ${style.label}" },
        contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

/** Uses the launcher renderers with fixed examples. Never read a personal health or medication store here. */
internal class GallerySample(private val example: WidgetExample = WidgetExample.FULL) {
    private val day = LocalDate.now()
    private val zone = ZoneId.systemDefault()
    private val wake = day.atTime(7, 0).atZone(zone).toInstant()
    private val stages = listOf(StageBlock(0, 50, "LIGHT"), StageBlock(50, 125, "DEEP"),
        StageBlock(125, 190, "LIGHT"), StageBlock(190, 235, "REM"), StageBlock(235, 300, "LIGHT"),
        StageBlock(300, 325, "DEEP"), StageBlock(325, 385, "LIGHT"), StageBlock(385, 450, "REM"))
    private val stress = listOf(.3, .5, .4, .9, 1.3, 1.8, 1.6, 1.3, .8, 1.0, 1.5, 1.4, 1.2, .8, .7, .9)
        .mapIndexed { i, level -> StressDot(420 + i * 15 + (if (i >= 9) 210 else 0), level, i in 4..6) }
    private val full = WidgetSnapshot(day, 78, 9.2, 86, 450, 52, 58, 8521, System.currentTimeMillis(),
        morning = MorningHistory(EnergySource.ESTIMATE, listOf(62, 77, 58, 67, 84, 72, 79)),
        sleepStartMillis = wake.minusSeconds(450 * 60L).toEpochMilli(), sleepEndMillis = wake.toEpochMilli(),
        stageMinutes = mapOf("DEEP" to 100L, "LIGHT" to 240L, "REM" to 110L), hypnogram = stages,
        stressNow = stress.last().level, stressLine = stress, stressAvg = 1.1,
        stressAtMillis = wake.plusSeconds(435 * 60L).toEpochMilli(), distanceM = 6040.0, activeKcal = 406.0,
        vitals = listOf(VitalSnap("Breath", "rpm", 14.2, 14.0, .4, 1), VitalSnap("RHR", "bpm", 58.0, 56.0, 2.0, 0),
            VitalSnap("HRV", "ms", 52.0, 55.0, 6.0, 0), VitalSnap("SpO2", "%", 98.0, 97.0, .5, 0),
            VitalSnap("Temp", "°C", .1, .0, .2, 1), VitalSnap("Sleep", "h", 7.5, 7.2, .5, 1)))
    private val snapshot = when (example) {
        WidgetExample.FULL -> full
        WidgetExample.PARTIAL -> full.copy(recovery = null, restingHr = null, hrv = null,
            stressLine = stress.take(3), stressNow = stress[2].level, stressAvg = null,
            stressAtMillis = wake.plusSeconds(1800).toEpochMilli(), calibrating = true,
            morning = MorningHistory(EnergySource.ESTIMATE, listOf(null, 60, null, null, 81, null, 73)),
            vitals = full.vitals.map { if (it.label != "Sleep") it.copy(value = null) else it })
        WidgetExample.EMPTY -> WidgetSnapshot(day, null, null, null, null, null, null, null, 0L,
            vitals = full.vitals.map { it.copy(value = null) })
    }
    private val plan = AiPlan(headline = "An afternoon walk and an early night", strainTarget = null, strainWhy = null,
        bedtime = LocalTime.of(23, 0), wakeTime = LocalTime.of(7, 0), sleepWhy = null,
        recoveryInsight = null, strainInsight = null, sleepInsight = null, stressInsight = null,
        focus = listOf("Walk for 20 minutes", "Wind down at 10:30 pm"), healthFlags = emptyList())

    fun draw(c: Context, tile: GalleryWidget, s: WidgetStyle, size: GallerySize = tile.size): Bitmap {
        val h = size.height
        val w = size.width
        val empty = example == WidgetExample.EMPTY
        val food = if (empty) null else FoodTotals(1480.0, 80.0, 155.0, 60.0, 0.0, 0.0, 0.0)
        val burn = if (example == WidgetExample.FULL) 1725.0 else null
        return when (tile) {
            GalleryWidget.TODAY -> WidgetArt.today(c, w, h, snapshot, s)
            GalleryWidget.HEALTH -> MoreWidgetArt.health(c, w, h, snapshot.vitals, s)
            GalleryWidget.SLEEP -> DailyWidgetArt.sleep(c, w, h, snapshot, s)
            GalleryWidget.STRESS -> DailyWidgetArt.stress(c, w, h, snapshot, s)
            GalleryWidget.RECOVERY -> WidgetArt.recovery(c, w, h, snapshot, s)
            GalleryWidget.STATS -> WidgetArt.stats(c, w, h, snapshot, s, 10000)
            GalleryWidget.ACTIVITY -> DailyWidgetArt.activity(c, w, h, snapshot, 10000, s)
            GalleryWidget.BANK -> MorningEnergyArt.draw(c, w, h, snapshot, s)
            GalleryWidget.GOALS -> {
                val week = listOf(1740.0, 1520.0, null, 2150.0, 1840.0, 1710.0, 1480.0)
                    .map { kcal -> kcal?.let { food?.copy(kcal = it) } }
                val goals = if (example == WidgetExample.FULL) NutritionTargets(2100,
                    mapOf(Macro.FAT to 55, Macro.CARBS to 240, Macro.PROTEIN to 110))
                else NutritionTargets(0, emptyMap())
                NutritionGoalsArt.draw(c, w, h, s, day, week, goals)
            }
            GalleryWidget.ENERGY -> MoreWidgetArt.energy(c, w, h, food?.kcal ?: 0.0, burn, s, food)
            GalleryWidget.MACROS, GalleryWidget.NET -> {
                val metric = if (tile == GalleryWidget.NET) NutritionTile.NET else NutritionTile.MACROS
                metric.draw(c, w, h, s, food, burn)
            }
            GalleryWidget.WATER -> MoreWidgetArt.hydration(c, w, h, if (empty) 0.0 else 1250.0, 2300.0, if (empty) 0 else 5, s).also {
                val inset = if (s == WidgetStyle.CLEAR) 9f else 11f
                it.shortcut(c, R.drawable.widget_add_water, w - inset - 32f, inset, 32f, w)
            }
            GalleryWidget.QUICK -> DailyWidgetArt.quickLog(c, w, h, if (empty) 0.0 else 1250.0, 2300.0,
                if (empty) 0.0 else 150.0, wake.takeUnless { empty }, s).also {
                val inset = if (s == WidgetStyle.CLEAR) 12f else 14f
                it.shortcut(c, R.drawable.widget_add_water, w / 2 - inset - 34f, h / 2 - 17f, 34f, w)
                it.shortcut(c, R.drawable.widget_add_caffeine, w - inset - 34f, h / 2 - 17f, 34f, w)
            }
            GalleryWidget.MEDICINE -> DailyWidgetArt.medicine(c, w, h, if (empty) DailyWidgetArt.Meds.None else DailyWidgetArt.Meds.AllDone(2, 2, null), s)
            GalleryWidget.ATOM -> DailyWidgetArt.atom(c, w, h, plan.takeUnless { empty }, s)
            GalleryWidget.AGE -> if (empty) Ink(c, w, h, s).calm("Biological age", Tints.bio, "No readings yet") else BioAgeArt.draw(c, w, h, BioSnap(34, 31.6, 31.9, 74, day,
                listOf("Sleep" to -1.2, "Activity" to -.9, "Fitness" to -.4, "Lifestyle" to .1)), s)
        }
    }

    /** Glance supplies these icons separately on Home. A sample never installs their log actions. */
    private fun Bitmap.shortcut(context: Context, icon: Int, x: Float, y: Float, side: Float, widthDp: Float) {
        val surface = Canvas(this)
        val scale = width / widthDp
        context.getDrawable(icon)?.apply {
            setBounds((x * scale).toInt(), (y * scale).toInt(), ((x + side) * scale).toInt(), ((y + side) * scale).toInt())
            draw(surface)
        }
    }
}
