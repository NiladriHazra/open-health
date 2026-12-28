package dev.watchtracker.ui.screens

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.watchtracker.R
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassOn
import dev.watchtracker.ui.theme.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal fun metricDate(date: LocalDate): String {
    val prefix = when(date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE"))
    }
    return "$prefix, " + date.format(DateTimeFormatter.ofPattern("d MMMM"))
}

@Composable
internal fun Modifier.prismCard(face: Color = Palette.surface): Modifier {
    // Colour only at the rim: a soft light around the edge, never across the card.
    val shape = dev.watchtracker.ui.components.CardShape
    return shadow(14.dp,shape,false,Color(0xff82cecd),Color(0xffec898f))
        .shadow(8.dp,shape,false,Color(0xffe5c750),Color(0xff779cbd))
        .clip(shape).background(face)
}

// Trend cards use the list's 8 dp gap. Give other rows the original 13 dp separation.
internal fun LazyListScope.metricItem(key: String? = null, content: @Composable () -> Unit) {
    item(key = key) {
        Spacer(Modifier.height(5.dp))
        content()
    }
}

/** A review can position the real detail list without duplicating its cards or navigation. */
internal val LocalMetricListState = staticCompositionLocalOf<LazyListState?> { null }

@Composable
internal fun MetricOverview(
    metric: Detail, day: DayMetrics, onBack: () -> Unit, prev: (() -> Unit)?, next: (() -> Unit)?,
    onInfo: () -> Unit, calendar: () -> Unit, insight: String?, target: ClosedFloatingPointRange<Double>?,
    hrvSamples: List<TimedValue> = emptyList(), zone: ZoneId = ZoneId.systemDefault(),
    energy: MetricSpec = MetricSpecs.activeKcal,
    content: LazyListScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    val sleep = metric == Detail.SLEEP
    val dark = sleep || Palette.isDark
    val view = androidx.compose.ui.platform.LocalView.current
    if (sleep && !Palette.isDark) DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val old = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose { if (old != null) controller.isAppearanceLightStatusBars = old }
    }
    val ink = if (dark) Color.White else Color(0xff222326)
    val face = if (sleep) Color(0xff384673) else Palette.surface
    val base = if (sleep) Color(0xff303b5b) else Palette.background
    val title = metric.name.lowercase().replaceFirstChar { it.uppercase() }
    val art = when (metric) {
        Detail.RECOVERY -> R.drawable.recovery_valley
        Detail.STRAIN -> R.drawable.bg_strain
        Detail.SLEEP -> R.drawable.sleep_horizon
        else -> R.drawable.bg_stress
    }
    val goal = target ?: day.recovery?.let(Coach::strainTarget)
    val signals = if (metric == Detail.STRESS) remember(day, hrvSamples, zone) {
        latestStressReadings(day.date, zone, day.hrSamples, hrvSamples, Instant.now())
    } else null
    val stats = remember(metric, day, signals, energy) {
        when (metric) {
            Detail.RECOVERY -> listOf("Resting HRV" to day.hrv?.let { "${it.oneDecimal()} ms" }, "Resting HR" to day.restingHr?.let { "$it bpm" })
            Detail.SLEEP -> listOf("Time in bed" to day.sleep?.inBed?.formatHm(), "Time asleep" to day.sleep?.asleep?.formatHm())
            Detail.STRAIN -> listOf("Duration" to day.workouts.takeIf { it.isNotEmpty() }?.let { "${it.sumOf { w -> w.duration.toMinutes() }}m" },
                energy.label to energy.pick(day)?.let { "${it.roundToInt()} kcal" })
            Detail.STRESS -> {
                val readings = requireNotNull(signals)
                val (label, hrv) = readings.variability(day.hrv)
                listOf(label to hrv?.let { "${it.oneDecimal()} ms" }, "Last HR" to readings.hr?.let { "${it.bpm} bpm" })
            }
            else -> emptyList()
        }
    }
    val summary = remember(day, metric, insight, goal, zone) {
        insight?.takeIf { it.isNotBlank() } ?: when (metric) {
            Detail.RECOVERY -> day.recovery?.let { score ->
                "Recovery is $score%. " + (day.sleep?.let { "You slept ${it.asleep.formatHm()} of the ${it.need.formatHm()} you needed. " } ?: "") +
                    (day.recoveryDetail?.baselineNights?.let { "Your baseline includes $it nights." } ?: "")
            }
            Detail.SLEEP -> day.sleep?.let { "You slept ${it.asleep.formatHm()} of the ${it.need.formatHm()} you needed. That's ${it.performance}% of your sleep need." }
            Detail.STRAIN -> day.strain?.let { "Your strain was ${it.oneDecimal()} out of ${Scoring.MAX_STRAIN.toInt()}. " +
                (goal?.let { "The striped band marks your target of ${it.start.oneDecimal()} to ${it.endInclusive.oneDecimal()}." } ?: "") }
            else -> day.stressOverview(zone)
        }
    }
    // Keep the sky when its row is recycled and prepare the texture off the UI thread.
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    val scenery = key(art, resources) {
        produceState<ImageBitmap?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                android.graphics.BitmapFactory.decodeResource(resources, art)?.apply { prepareToDraw() }?.asImageBitmap()
            }
        }
    }
    val scroll = LocalMetricListState.current ?: rememberLazyListState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    GlassOn(if (dark) Color(0xFF1B2648) else Color.White) {
    Box(Modifier.fillMaxSize().background(base)) {
        LazyColumn(Modifier.fillMaxSize(),state=scroll, contentPadding=PaddingValues(start=20.dp,end=20.dp,
            bottom=WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()+36.dp),
            verticalArrangement=Arrangement.spacedBy(if (sleep) 13.dp else 8.dp)) {
            item("metric") {
                Box(Modifier.fillMaxWidth().pointerInput(day.date,prev,next) {
                    var dx = 0f
                    detectHorizontalDragGestures(onDragStart={ dx=0f }, onDragEnd={
                        if (dx > 64.dp.toPx()) prev?.invoke() else if (dx < -64.dp.toPx()) next?.invoke()
                    }) { _, amount -> dx += amount }
                }) {
                    Box(Modifier.bleed(20.dp).fillMaxWidth().height(top + 376.dp)) {
                        MetricScenery(scenery.value, metric, dark, base)
                    }
                    Column(Modifier.fillMaxWidth().padding(top = top + 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.bleed(20.dp).fillMaxWidth()) {
                            Column(Modifier.align(Alignment.TopCenter).padding(horizontal = 58.dp)
                                .padding(top = 23.dp).pressSquish().clickable(onClick = calendar),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(title, fontSize = 25.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                                    fontFamily = dev.watchtracker.ui.theme.Body, color = ink)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(metricDate(day.date), Modifier.weight(1f, false), fontSize = 17.sp, lineHeight = 23.sp,
                                        fontFamily = dev.watchtracker.ui.theme.Body, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                                        color = ink.copy(.73f))
                                    Icon(Icons.Outlined.KeyboardArrowDown, "Calendar", Modifier.size(21.dp), tint = ink.copy(.55f))
                                }
                            }
                        }
                        Spacer(Modifier.height(26.dp))
                        MetricDial(day, metric, 190.dp, true, dark, goal)
                        Spacer(Modifier.height(18.dp))
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            stats.forEachIndexed { i, (name, value) ->
                                val shape = RoundedCornerShape(16.dp)
                                Column(Modifier.weight(1f).fillMaxHeight().shadow(4.dp, shape, ambientColor = Color.Black.copy(.12f),
                                    spotColor = Color.Black.copy(.14f)).background(face.copy(.96f))) {
                                    Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        val icon = when(name) {
                                            "Time in bed" -> Icons.Outlined.Bed
                                            "Active energy", "Total energy" -> Icons.Outlined.LocalFireDepartment
                                            "Duration", "Time asleep" -> Icons.Outlined.Schedule
                                            else -> if (i == 0) Icons.Outlined.MonitorHeart else Icons.Outlined.Favorite
                                        }
                                        Icon(icon, null, Modifier.size(15.dp), tint = ink.copy(.32f))
                                        Text(name, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium,
                                            fontFamily = dev.watchtracker.ui.theme.Body, color = ink.copy(.61f))
                                    }
                                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(.08f)))
                                    val observed = if (i == 0) signals?.hrv?.time else signals?.hr?.time
                                    Text(buildAnnotatedString {
                                        val parts = value?.split(' ', limit = 2).orEmpty()
                                        append(parts.firstOrNull() ?: "—")
                                        if (parts.size > 1) withStyle(SpanStyle(color = ink.copy(.55f), fontSize = 21.sp)) {
                                            append(" " + parts.last())
                                        }
                                    }, Modifier.padding(start = 15.dp, end = 15.dp, top = 15.dp,
                                        bottom = if (observed == null) 15.dp else 3.dp), fontSize = 25.sp,
                                        lineHeight = 29.sp, fontWeight = FontWeight.Medium, fontFamily = dev.watchtracker.ui.theme.Body, color = ink)
                                    if (observed != null) Text("Recorded ${observed.formatTime(zone)}",
                                        Modifier.padding(start = 15.dp, end = 10.dp, bottom = 13.dp),
                                        style = MaterialTheme.typography.bodySmall, color = ink.copy(.68f))
                                }
                            }
                        }
                    }
                }
            }
            if (summary != null) item("summary") {
                if (!sleep) Spacer(Modifier.height(5.dp))
                var expanded by rememberSaveable(day.date, metric) { mutableStateOf(false) }
                // Whether there is more to read. Short notes have no arrow and don't react to a tap.
                var longer by rememberSaveable(summary) { mutableStateOf(false) }
                val opened = animateFloatAsState(if (expanded) 1f else 0f, spring(dampingRatio = 1f, stiffness = 330f), label = "Summary")
                val cardFace = if (sleep) Color(0xff505a78) else face
                Column(Modifier.fillMaxWidth().prismCard(cardFace)
                    .clickable(enabled = longer || expanded) { expanded = !expanded }.padding(16.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        val (symbol, tint) = when (metric) {
                            Detail.STRAIN -> Icons.Outlined.Bolt to Color(0xffff991e)
                            Detail.SLEEP -> Icons.Outlined.Bedtime to Color(0xffffdf7d)
                            Detail.RECOVERY -> Icons.Outlined.Favorite to Color(0xff56bd74)
                            else -> Icons.Outlined.Spa to Color(0xff14afaa)
                        }
                        Icon(symbol, null, Modifier.size(19.dp), tint = tint)
                        Spacer(Modifier.width(6.dp))
                        Text("$title summary", Modifier.weight(1f), fontFamily = dev.watchtracker.ui.theme.Body, fontWeight = FontWeight.Medium, color = ink, fontSize = 16.sp)
                        if (longer) Icon(Icons.Outlined.KeyboardArrowDown, if (expanded) "Show less" else "Show more",
                            Modifier.size(22.dp).graphicsLayer { rotationZ = 180f * opened.value }, tint = ink.copy(.6f))
                    }
                    Spacer(Modifier.height(5.dp))
                    ReadMore(emphasized(summary.trim(), ink), 5, { opened.value }, { longer = it },
                        TextStyle(fontFamily = dev.watchtracker.ui.theme.Body, fontSize = 16.sp, lineHeight = 21.sp, color = ink), cardFace)
                }
            }
            content()
        }
        // As on iOS, the two buttons never move or change. Only the title folds into the bar.
        val threshold = with(LocalDensity.current) { 46.dp.roundToPx() }
        val pinned by remember(scroll, threshold) {
            derivedStateOf { scroll.firstVisibleItemIndex > 0 || scroll.firstVisibleItemScrollOffset > threshold }
        }
        val bar = animateFloatAsState(if (pinned) 1f else 0f, spring(dampingRatio = 1f, stiffness = 420f), label = "Bar")
        Box(Modifier.fillMaxWidth().drawWithCache {
            val scrim = Brush.verticalGradient(0f to base, .64f to base, .78f to base.copy(.7f),
                .9f to base.copy(.24f), 1f to base.copy(0f))
            onDrawBehind {
                // Solid behind the clock and title, then a long ease out, so rows dissolve instead of being cut.
                val a = bar.value
                if (a > 0f) drawRect(scrim, alpha = a)
            }
        }.padding(top = top + 6.dp, bottom = 34.dp)) {
            GlassIconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart).padding(start = 14.dp)) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Back", Modifier.size(28.dp), tint = ink)
            }
            Column(Modifier.align(Alignment.Center).graphicsLayer {
                val a = bar.value
                alpha = a
                translationY = (1f - a) * 8.dp.toPx()
            }.clickable(enabled = pinned, onClickLabel = "Calendar", onClick = calendar).padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, fontFamily = dev.watchtracker.ui.theme.Body, color = ink)
                Text(metricDate(day.date), fontSize = 12.sp, lineHeight = 15.sp, fontFamily = dev.watchtracker.ui.theme.Body, color = ink.copy(.62f))
            }
            MetricInfoButton(title, onInfo, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp))
        }
    }
    }
}

/** Text folded to [lines]. The words are laid out once and never re-wrap; opening only uncovers them,
 * with the last visible line fading while more is hidden. */
@Composable
private fun ReadMore(text: AnnotatedString, lines: Int, opened: () -> Float, onLonger: (Boolean) -> Unit, style: TextStyle, face: Color) {
    var folded by remember(text) { mutableIntStateOf(-1) }
    Text(text, Modifier.clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val low = folded.takeIf { it >= 0 } ?: placeable.height
        layout(placeable.width, low + ((placeable.height - low) * opened()).roundToInt()) { placeable.place(0, 0) }
    }.drawWithCache {
        val fadeHeight = style.lineHeight.toPx() * 1.4f
        val top = (size.height - fadeHeight).coerceAtLeast(0f)
        val fade = Brush.verticalGradient(listOf(face.copy(alpha = 0f), face), startY = top, endY = size.height)
        onDrawWithContent {
            drawContent()
            val progress = opened()
            if (folded >= 0 && progress < 1f) {
                drawRect(fade, Offset(0f, top), Size(size.width, size.height - top), alpha = 1f - progress)
            }
        }
    }, style = style, onTextLayout = {
        folded = if (it.lineCount > lines) it.getLineBottom(lines - 1).roundToInt() else -1
        onLonger(folded >= 0)
    })
}

@Composable
private fun BoxScope.MetricScenery(bitmap: ImageBitmap?, metric: Detail, dark: Boolean, base: Color) {
    val wash = remember(metric, dark, base) {
        when {
            metric == Detail.STRAIN && !dark -> Brush.verticalGradient(
                0f to Color(0xffc6dfeb), .18f to Color(0xf2d7e8eb), .36f to Color(0xbdeae9dd),
                .53f to Color(0x88ffdabd), .68f to Color(0x66fbd6bf), .84f to Color(0x96d0cbd1), 1f to base)
            metric == Detail.SLEEP -> Brush.verticalGradient(0f to Color(0x30213156),
                .55f to Color.Transparent, .77f to Color.Transparent, 1f to base)
            dark -> Brush.verticalGradient(0f to Color(0xe5121934), .42f to Color(0x98121934),
                .72f to Color(0x55121934), 1f to base)
            else -> Brush.verticalGradient(0f to Color(0x65ffffff), .43f to Color(0x21ffffff),
                .68f to Color.Transparent, .81f to Color.Transparent, 1f to base)
        }
    }
    bitmap?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    Box(Modifier.matchParentSize().grain(.026f).background(wash))
}

@Composable
private fun MetricInfoButton(title: String, onInfo: () -> Unit, modifier: Modifier) {
    GlassIconButton(onInfo, modifier) { Icon(Icons.Outlined.Info, "About $title", Modifier.size(22.dp)) }
}
