package dev.watchtracker.ui.workout

import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import dev.watchtracker.ui.components.cardSurface
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.R
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.Freshness
import dev.watchtracker.domain.workout.MapRegion
import dev.watchtracker.domain.workout.MuscleLoad
import dev.watchtracker.domain.workout.MuscleStates
import dev.watchtracker.domain.workout.RegionState
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

internal fun Freshness.color(): Color = when (this) {
    Freshness.RECOVERED -> Color(0xFF34C17B)
    Freshness.FATIGUED -> Color(0xFFF2A33A)
    Freshness.DEPLETED -> Color(0xFFE8604C)
}

internal fun MuscleLoad.color(): Color = when (this) {
    MuscleLoad.DETRAINING -> Color(0xFFF2A33A)
    MuscleLoad.MAINTAINING -> Color(0xFF9B8CF0)
    MuscleLoad.BUILDING -> Color(0xFF2FB6A8)
    MuscleLoad.PEAKING -> Color(0xFF3E8BF7)
}

/** What the map colours by. */
internal enum class MuscleView(val label: String) { FRESHNESS("Freshness"), LOAD("Load") }

/** The label image: which region every pixel of the map artwork belongs to (0 is outside the body). */
private class MuscleLabels(val width: Int, val height: Int, val ids: ByteArray) {
    fun at(x: Int, y: Int): Int = if (x in 0 until width && y in 0 until height) ids[y * width + x].toInt() and 0xFF else 0
}

@Composable
private fun rememberLabels(): MuscleLabels? {
    val context = LocalContext.current
    val state = produceState<MuscleLabels?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                val bmp = context.resources.openRawResource(R.raw.muscle_map_labels).use { BitmapFactory.decodeStream(it, null, opts) }!!
                val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
                MuscleLabels(bmp.width, bmp.height, ByteArray(px.size) { (px[it] shr 16 and 0xFF).toByte() })
            }.getOrNull()
        }
    }
    return state.value
}

/**
 * Front and back of the body with every muscle filled by [colorOf] (null leaves it the body's
 * own grey). A [selected] region stands out while the rest soften; tap a muscle to pick it.
 */
@Composable
internal fun MuscleMap(
    colorOf: (MapRegion) -> Color?,
    selected: MapRegion?,
    modifier: Modifier = Modifier,
    onPick: ((MapRegion?) -> Unit)? = null,
) {
    val labels = rememberLabels()
    val dark = Palette.isDark
    val body = if (dark) Color(0xFF586575) else Color(0xFFDCE0E7)
    val key = MapRegion.entries.map { colorOf(it)?.toArgb() } + listOf(selected?.id, if (dark) 1 else 0)
    val bitmap by produceState<ImageBitmap?>(null, labels, key) {
        val l = labels ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val table = IntArray(256) { 0 }
            val bodyArgb = body.toArgb()
            for (id in 1..255) table[id] = bodyArgb
            MapRegion.entries.forEach { r ->
                val c = colorOf(r)
                val shown = when {
                    c == null -> body
                    selected != null && selected != r -> lerpColor(body, c, 0.35f)
                    else -> c
                }
                table[r.id] = shown.toArgb()
            }
            val out = IntArray(l.ids.size) { table[l.ids[it].toInt() and 0xFF] }
            Bitmap.createBitmap(out, l.width, l.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    val haptics = LocalHapticFeedback.current
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1080f / 720f)
            .then(
                if (onPick != null && labels != null) {
                    Modifier.pointerInput(labels) {
                        detectTapGestures { p ->
                            val x = (p.x / size.width * labels.width).roundToInt()
                            val y = (p.y / size.height * labels.height).roundToInt()
                            // A finger is wider than a line between muscles: look around the touch too.
                            val id = listOf(0 to 0, 8 to 0, -8 to 0, 0 to 8, 0 to -8).map { (dx, dy) -> labels.at(x + dx, y + dy) }.firstOrNull { MapRegion.of(it) != null }
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onPick(id?.let { MapRegion.of(it) })
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Crossfade(bitmap, animationSpec = tween(260), label = "map") { b ->
            if (b != null) Image(b, null, Modifier.fillMaxSize())
        }
        Image(
            painterResource(R.drawable.muscle_map_lines),
            null,
            Modifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(if (dark) Color(0xFFDAE3EE) else Color(0xFF697588)),
        )
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f,
)

private fun RegionState.colorFor(view: MuscleView): Color? = when (view) {
    MuscleView.FRESHNESS -> if (lastWorked == null) null else freshness.color()
    MuscleView.LOAD -> load?.color()
}

private fun RegionState.statusFor(view: MuscleView): String = when (view) {
    MuscleView.FRESHNESS -> if (lastWorked == null) "Not worked yet" else freshness.label
    MuscleView.LOAD -> load?.label ?: "Calibrating"
}

/** "Ready in 18h", "Worked 2 days ago" and the like, for a muscle's second line. */
private fun RegionState.detail(now: Instant): String {
    val parts = mutableListOf<String>()
    if (readyInHours > 0) parts += "Ready in ${readyInHours}h"
    lastWorked?.let { t ->
        val h = Duration.between(t, now).toHours()
        parts += when {
            h < 1 -> "Worked just now"
            h < 24 -> "Worked ${h}h ago"
            h < 48 -> "Worked yesterday"
            else -> "Worked ${h / 24} days ago"
        }
    }
    if (weekSets >= 0.5) parts += "${fmtSets(weekSets)} sets this week"
    return parts.joinToString(", ").ifEmpty { "Nothing logged in the last 5 weeks" }
}

private fun fmtSets(v: Double) = if (v % 1.0 == 0.0) "${v.toInt()}" else "%.1f".format(Locale.US, v)

/** One line for the whole body: what needs rest and what's ready. */
private fun summary(states: List<RegionState>): Pair<String, String>? {
    val worked = states.filter { it.lastWorked != null }
    if (worked.isEmpty()) return null
    val rest = worked.filter { it.freshness != Freshness.RECOVERED }.sortedByDescending { it.fatigue }.map { it.region.label }
    val ready = worked.filter { it.freshness == Freshness.RECOVERED }.map { it.region.label }
    return if (rest.isEmpty()) "All recovered" to "Every muscle you've trained is ready" else
        rest.take(2).joinToString(" and ") to (if (rest.size > 2) "and ${rest.size - 2} more need rest" else "need rest") +
            (if (ready.isNotEmpty()) ", ${ready.take(2).joinToString(" and ")} ready" else "")
}

/**
 * Fitness's muscle card: the body front and back coloured by how rested each muscle is, with a
 * line on what needs rest. Opens the full Muscle Groups screen.
 */
@Composable
internal fun MuscleCard(strength: List<StrengthSession>, cardio: List<CardioSession>, onOpen: () -> Unit) {
    val states = remember(strength, cardio) { MuscleStates.compute(strength, cardio) }
    val byRegion = states.associateBy { it.region }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Open muscle groups", onClick = onOpen)
            .pressSquish(0.985f)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Muscles", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted)
        }
        val line = summary(states)
        Text(
            buildAnnotatedString {
                if (line == null) {
                    append("Log a workout to see how each muscle recovers")
                } else {
                    withStyle(SpanStyle(color = Palette.accent, fontWeight = FontWeight.Bold)) { append(line.first) }
                    append(" ${line.second}")
                }
            },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        MuscleMap({ r -> byRegion[r]?.colorFor(MuscleView.FRESHNESS) }, null)
    }
}

/** The page's order: where a muscle sits on the body, not how it scores. */
private enum class BodyPart(val label: String, val regions: List<MapRegion>) {
    UPPER("Upper body", listOf(MapRegion.CHEST, MapRegion.SHOULDERS, MapRegion.REAR_DELTS, MapRegion.TRAPS, MapRegion.UPPER_BACK,
        MapRegion.LATS, MapRegion.BICEPS, MapRegion.TRICEPS, MapRegion.FOREARMS)),
    CORE("Core", listOf(MapRegion.ABS, MapRegion.OBLIQUES, MapRegion.LOWER_BACK)),
    LEGS("Legs", listOf(MapRegion.GLUTES, MapRegion.QUADS, MapRegion.HAMSTRINGS, MapRegion.ADDUCTORS, MapRegion.CALVES)),
}

/**
 * Muscle Groups: the body front and back coloured by freshness or load, then every muscle in
 * three small cards. Tap the map or a muscle to see what worked it. Muscles with nothing logged
 * share one line, so an empty log is a short page rather than a long list of blanks.
 */
@Composable
internal fun MuscleGroupsScreen(
    strength: List<StrengthSession>, cardio: List<CardioSession>, onBack: () -> Unit, onLog: (() -> Unit)? = null,
) {
    BackHandler(onBack = onBack)
    val now = remember { Instant.now() }
    val states = remember(strength, cardio) { MuscleStates.compute(strength, cardio, now) }
    val unmatched = remember(strength, cardio) { MuscleStates.unmatched(strength, cardio, now) }
    val byRegion = states.associateBy { it.region }
    var view by rememberSaveable { mutableStateOf(MuscleView.FRESHNESS) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<MapRegion?>(null) }
    val haptics = LocalHapticFeedback.current
    val worked = states.filter { it.lastWorked != null }
    val statuses = when (view) {
        MuscleView.FRESHNESS -> Freshness.entries.map { it.label to it.color() }
        MuscleView.LOAD -> MuscleLoad.entries.map { it.label to it.color() }
    }.map { (label, color) -> Triple(label, color, worked.count { it.statusFor(view) == label }) }.filter { it.third > 0 }
    fun visible(s: RegionState) = filter == null || s.statusFor(view) == filter
    fun pick(region: MapRegion?) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        picked = if (picked == region) null else region
    }

    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "bar") { ScreenHeader("Muscle groups", onBack) }
            item(key = "map") {
                Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(14.dp)) {
                    dev.watchtracker.ui.components.PillTabs(MuscleView.entries.map { it.label }, view.ordinal, { view = MuscleView.entries[it]; filter = null })
                    Spacer(Modifier.height(10.dp))
                    MuscleMap(
                        colorOf = { r -> byRegion[r]?.takeIf(::visible)?.colorFor(view) },
                        selected = picked,
                        onPick = ::pick,
                    )
                    val (lead, rest) = summary(states) ?: ("Nothing to map yet" to "")
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) { append(lead) }
                            if (rest.isNotEmpty()) append(" $rest")
                        },
                        Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
                    )
                    if (statuses.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                        statuses.forEach { (label, color, count) ->
                            StatusKey("$label $count", color, filter == label) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                filter = if (filter == label) null else label
                            }
                        }
                    }
                }
            }
            if (picked != null) item(key = "picked") { picked?.let { r -> byRegion[r]?.let { PickedMuscle(it, view, now) } } }
            if (unmatched > 0 || worked.isEmpty()) item(key = "missing") {
                MissingExercises(unmatched, worked.isEmpty(), onLog)
            }
            BodyPart.entries.forEach { part ->
                val rows = part.regions.mapNotNull(byRegion::get).filter { it.lastWorked != null && visible(it) }
                if (rows.isNotEmpty()) item(key = part.name) {
                    // Ten hard sets a week is a full bar, so one easy walk never looks like a big week.
                    MusclePart(part.label, rows, view, now, states.maxOf { it.weekSets }.coerceAtLeast(10.0), picked, ::pick)
                }
            }
            val idle = states.filter { it.lastWorked == null }
            if (worked.isNotEmpty() && idle.isNotEmpty() && filter == null) item(key = "idle") {
                Column(Modifier.fillMaxWidth().background(Palette.surfaceHigh, RoundedCornerShape(20.dp)).padding(16.dp)) {
                    Text("Not worked in 5 weeks", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(idle.joinToString(", ") { it.region.label }, Modifier.padding(top = 3.dp),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
            item(key = "how") {
                when (view) {
                    MuscleView.FRESHNESS -> ChartNote("How freshness is estimated",
                        "A set counts fully for the main muscle and half for supporting ones. 20 minutes of running or 40 of walking counts as one set for your legs. It fades over two to three days.")
                    MuscleView.LOAD -> ChartNote("Compared with four weeks",
                        if (states.all { it.load == null }) "Load compares this week with your last four. It needs two weeks of training first."
                        else "Load compares this week’s sets with your weekly average over the last four weeks.")
                }
            }
        }
        StatusBarScrim()
    }
}

/** A colour key for the map that also filters it. */
@Composable
private fun StatusKey(label: String, color: Color, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).semantics { selected = on }
        .clickable(role = Role.Button, onClickLabel = if (on) "Show all" else "Show only these", onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.background(color.copy(alpha = if (on) .26f else .12f), RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(9.dp).drawBehind { slab(color, Offset.Zero, Size(size.width, size.height), size.width * .35f) })
            Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
        }
    }
}

/** Workouts that came in without exercises, and the way to fix that. */
@Composable
private fun MissingExercises(count: Int, empty: Boolean, onLog: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(20.dp)).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlyphTile(Icons.Outlined.FitnessCenter, Color(0xFFF0653A), 40.dp)
        Column(Modifier.weight(1f)) {
            Text(when {
                count == 1 -> "1 workout has no exercises"
                count > 1 -> "$count workouts have no exercises"
                else -> "No sets logged yet"
            }, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(if (empty || count == 0) "Start a workout here and log your sets to colour the map." else "They aren’t on the map. Log your sets here next time.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        if (onLog != null) dev.watchtracker.ui.components.CardPill("Start", onLog)
    }
}

/** One part of the body: its muscles two to a row, each with its state and this week's sets. */
@Composable
private fun MusclePart(
    title: String, rows: List<RegionState>, view: MuscleView, now: Instant, most: Double, picked: MapRegion?, pick: (MapRegion) -> Unit,
) {
    Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(horizontal = 8.dp, vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("${setCount(rows.sumOf { it.weekSets })} this week", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Spacer(Modifier.height(4.dp))
        rows.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { MuscleCell(it, view, now, most, picked == it.region, Modifier.weight(1f)) { pick(it.region) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MuscleCell(s: RegionState, view: MuscleView, now: Instant, most: Double, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = s.colorFor(view) ?: Palette.textMuted
    val share = if (most <= 0) 0f else (s.weekSets / most).toFloat()
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (on) color.copy(alpha = .12f) else Color.Transparent)
        .clickable(role = Role.Button, onClickLabel = "Show ${s.region.label}", onClick = onClick)
        .semantics(mergeDescendants = true) { stateDescription = s.statusFor(view) }.padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.region.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
            Text(s.lastWorked?.let { shortAgo(it, now) }.orEmpty(), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
        }
        ShareKeys(color, share, Modifier.fillMaxWidth().padding(vertical = 6.dp).height(14.dp), keys = 12)
        Text(when {
            view == MuscleView.FRESHNESS && s.readyInHours > 0 -> "Ready in ${s.readyInHours}h"
            else -> s.statusFor(view)
        } + if (s.weekSets >= .5) " · ${setCount(s.weekSets)}" else "",
            style = MaterialTheme.typography.labelMedium, color = lerpColor(color, Palette.textPrimary, .45f), maxLines = 1)
    }
}

private fun setCount(v: Double) = fmtSets(v).let { if (it == "1") "1 set" else "$it sets" }

private fun shortAgo(t: Instant, now: Instant): String {
    val h = Duration.between(t, now).toHours()
    return if (h < 1) "Now" else if (h < 24) "${h}h ago" else "${h / 24}d ago"
}

/** The tapped muscle up close: its state large, when it's ready, and what worked it this week. */
@Composable
private fun PickedMuscle(s: RegionState, view: MuscleView, now: Instant) {
    val color = s.colorFor(view)
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().cardSurface(shape).padding(16.dp)) {
        Text(s.region.label, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Text(
            s.statusFor(view),
            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp, letterSpacing = (-0.5).sp),
            color = color?.let { lerpColor(it, Palette.textPrimary, 0.2f) } ?: Palette.textPrimary,
        )
        Text(s.detail(now), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        if (view == MuscleView.LOAD && s.load != null) {
            Text("${fmtSets(s.weekSets)} sets this week, usually ${fmtSets(s.usualWeekSets)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        }
        if (s.sources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            s.sources.take(4).forEach { (what, sets) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, maxLines = 1)
                    Text("${fmtSets(sets)} sets", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
        }
    }
}
