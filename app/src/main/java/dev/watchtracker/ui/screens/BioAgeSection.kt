package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.layout.fillMaxSize
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.AgeGroup
import dev.watchtracker.domain.AgeGroupResult
import dev.watchtracker.domain.AgeMarker
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.drawChartPill
import dev.watchtracker.ui.components.avgLabel
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Younger reads green, older reads amber, everywhere on this screen. */
internal object AgeInk {
    val younger = Color(0xFF2BC48A)
    val youngerDeep = Color(0xFF138A5E)
    val older = Color(0xFFFF9330)
    val olderDeep = Color(0xFFC75300)
    fun of(years: Double): Color = if (years <= 0) younger else older
    fun text(years: Double): Color = when {
        abs(years) < 0.05 -> Palette.textSecondary
        Palette.isDark -> of(years)
        years < 0 -> Color(0xFF086944)
        else -> olderDeep
    }
}

private val asOf = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
private val dayFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val axisFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

internal fun ageDifference(y: Double): String {
    val v = abs(y)
    if (v < 0.05) return "No age difference"
    val amount = "%.1f".format(Locale.US, v)
    val unit = if (amount == "1.0") "year" else "years"
    return "$amount $unit " + if (y < 0) "younger" else "older"
}

internal fun signed(y: Double): String = when {
    abs(y) < 0.05 -> "0.0"
    y > 0 -> "+%.1f".format(Locale.US, y)
    else -> "%.1f".format(Locale.US, y)
}

/** The top of Biology: the age, the gauge against chronological age and the confidence. */
@Composable
internal fun BioAgeHero(report: BioAgeReport, onChange: () -> Unit = {}, onConfidence: () -> Unit) {
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = rememberReveal(report.biological)
    LaunchedEffect(reveal) { if (!reduced) reveal.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val ink = AgeInk.text(report.delta)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().heightIn(min = 372.dp)) {
            AgeGauge(report, reveal.value, Modifier.fillMaxWidth().height(372.dp).align(Alignment.BottomCenter))
            Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 175.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Biological Age", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp), color = Palette.textPrimary)
                Text("As of ${report.asOf.format(asOf)}", style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
                Spacer(Modifier.height(14.dp))
                val shown = report.chronological + (report.biological - report.chronological) * reveal.value
                Text(
                    "%.1f".format(Locale.US, shown),
                    style = TextStyle(
                        fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 64.sp, letterSpacing = (-1.5).sp,
                        brush = Brush.verticalGradient(0f to Palette.textPrimary, .58f to Palette.textPrimary, 1f to AgeInk.of(report.delta)),
                    ),
                )
                Text(ageDifference(report.delta), style = MaterialTheme.typography.titleMedium, color = ink)
                val before = report.weekAgo
                if (before == null) {
                    TextButton(onClick = onChange) { Text("View history", color = Palette.textPrimary) }
                } else {
                    val change = report.biological - before
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.shadow(3.dp, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.08f)).clip(RoundedCornerShape(50)).background(Palette.surface).border(1.dp, Palette.hairline.copy(alpha = 0.6f), RoundedCornerShape(50))
                            .clickable(role = Role.Button, onClickLabel = "What changed since last week", onClick = onChange).pressSquish()
                            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (abs(change) >= 0.05) {
                            Triangle(up = change > 0, color = AgeInk.text(change))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (abs(change) < 0.05) "Same as last week" else "${signed(change)} from last week",
                            style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Spacer(Modifier.width(2.dp))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Palette.textMuted)
                    }
                }
            }
        }
        Text("Based on the last 30 days", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(16.dp))
        ConfidenceCard(report.confidence, onConfidence)
    }
}

/**
 * The change marker in the week pill: a small, truly rounded triangle (corner-rounded fill, not a
 * stroke), shaded top to bottom, that pops in and settles.
 */
@Composable
private fun Triangle(up: Boolean, color: Color) {
    val pop = rememberReveal(up)
    LaunchedEffect(up) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f)) }
    Canvas(
        Modifier.size(11.dp, 10.dp).graphicsLayer {
            scaleX = pop.value; scaleY = pop.value
            translationY = (1f - pop.value) * (if (up) 4.dp.toPx() else -4.dp.toPx())
        },
    ) {
        val w = size.width
        val h = size.height
        val path = android.graphics.Path().apply {
            if (up) { moveTo(w / 2, 0f); lineTo(w, h); lineTo(0f, h) } else { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w / 2, h) }
            close()
        }
        val top = color.copy(red = (color.red + 0.08f).coerceAtMost(1f), green = (color.green + 0.08f).coerceAtMost(1f))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
            pathEffect = android.graphics.CornerPathEffect(2.2.dp.toPx())
            shader = android.graphics.LinearGradient(0f, 0f, 0f, h, top.toArgb(), color.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        }
        drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
    }
}

/**
 * A wide arc around the number: a bordered capsule track with fine year ticks, chronological age
 * at the bottom as a white marker, biological age as a ringed dot, and the stretch
 * between them lit with a gradient that brightens toward the dot.
 */
@Composable
internal fun AgeGauge(report: BioAgeReport, t: Float, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 12.sp, color = Palette.textMuted)
    val dark = Palette.isDark
    Canvas(modifier) {
        val r = minOf(size.width / 2 - 30.dp.toPx() - 9.sp.toPx(), 172.dp.toPx()).coerceAtLeast(1f)
        val c = Offset(size.width / 2, 150.dp.toPx())
        val span = if (abs(report.delta) > 10.0) 15.0 else 10.0
        val lo = report.chronological - span
        val hi = report.chronological + span
        fun angle(v: Double) = (160.0 - (v - lo) / (hi - lo) * 140.0)
        fun at(a: Double, rr: Float) = Offset(c.x + rr * cos(Math.toRadians(a)).toFloat(), c.y + rr * sin(Math.toRadians(a)).toFloat())
        val box = Offset(c.x - r, c.y - r)
        val boxSize = Size(r * 2, r * 2)
        val track = 28.dp.toPx()

        // Track edges like a pressable button: a small drop shadow under the capsule and a
        // 3dp inset highlight along its inner (top) edge, no border.
        listOf(1.dp to 0.20f, 2.5.dp to 0.10f).forEach { (dy, alpha) ->
            drawArc(
                Color.Black.copy(alpha = if (dark) alpha * 2.2f else alpha), 10f, 160f, false,
                box.copy(y = box.y + dy.toPx()), boxSize, style = Stroke(track, cap = StrokeCap.Round),
            )
        }
        drawArc(
            if (dark) Color(0xFF202227) else Color(0xFFF0F2F6),
            10f, 160f, false, box, boxSize, style = Stroke(track, cap = StrokeCap.Round),
        )
        val inset = r - track / 2 + 1.5.dp.toPx()
        drawArc(
            Color.White.copy(alpha = if (dark) 0.14f else 0.95f), 11f, 158f, false,
            Offset(c.x - inset, c.y - inset), Size(inset * 2, inset * 2), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )

        val bio = report.chronological + (report.biological - report.chronological) * t
        val a0 = angle(report.chronological.toDouble())
        val a1 = angle(bio.coerceIn(lo, hi))
        val ink = AgeInk.of(report.delta)
        val litFrom = minOf(a0, a1)
        val litTo = maxOf(a0, a1)

        // Year ticks inside the track; the ones under the lit stretch fade out.
        for (y in 0..(span * 4).toInt()) {
            val v = lo + y * 0.5
            val a = angle(v)
            val major = y % 2 == 0
            val under = a in litFrom..litTo
            val len = (if (major) 6 else 4).dp.toPx()
            drawLine(
                Palette.textMuted.copy(alpha = (if (major) 0.42f else 0.22f) * (if (under) 0.25f else 1f)),
                at(a, r - len), at(a, r + len), 1.dp.toPx(), cap = StrokeCap.Round,
            )
        }

        // Lit stretch: neutral at the chronological end and full colour at the dot.
        if (litTo - litFrom > 0.3) {
            val neutral = if (dark) Color.White.copy(alpha = 0.55f) else Color(0xFFE7E9EE)
            val (startC, endC) = if (a1 >= a0) neutral to ink else ink to neutral
            val sweep = Brush.sweepGradient(
                (litFrom / 360f).toFloat() to startC,
                (litTo / 360f).toFloat() to endC,
                center = c,
            )
            drawArc(sweep, litFrom.toFloat(), (litTo - litFrom).toFloat(), false, box, boxSize, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
        }

        // Chronological marker: white disc with a soft shadow and a hairline.
        val chrono = at(a0, r)
        drawCircle(Color.Black.copy(alpha = if (dark) 0.35f else 0.10f), 8.dp.toPx(), chrono.copy(y = chrono.y + 1.5.dp.toPx()))
        drawCircle(Color.White, 7.dp.toPx(), chrono)
        drawCircle(Color(0xFFD5D9E0), 7.dp.toPx(), chrono, style = Stroke(1.dp.toPx()))

        // Biological dot: a white ring and the coloured core with a highlight.
        val bioAt = at(a1, r)
        drawCircle(Color.Black.copy(alpha = if (dark) 0.35f else 0.12f), 10.dp.toPx(), bioAt.copy(y = bioAt.y + 1.5.dp.toPx()))
        drawCircle(Color.White, 10.dp.toPx(), bioAt)
        drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = 0.85f), ink), bioAt.copy(x = bioAt.x - 2.dp.toPx(), y = bioAt.y - 2.dp.toPx()), 8.dp.toPx()), 6.5.dp.toPx(), bioAt)
        drawCircle(Color.White.copy(alpha = 0.55f), 1.8.dp.toPx(), Offset(bioAt.x - 2.dp.toPx(), bioAt.y - 2.dp.toPx()))

        listOf(lo to 160.0, hi to 20.0).forEach { (v, a) ->
            val txt = measurer.measure("%.1f".format(Locale.US, v), labelStyle)
            val p = at(a + (if (a > 90) 6 else -6), r + 28.dp.toPx())
            rotate(degrees = (a - 90).toFloat(), pivot = p) {
                drawText(txt, topLeft = Offset(p.x - txt.size.width / 2, p.y - txt.size.height / 2))
            }
        }
        val ct = measurer.measure("${report.chronological}", TextStyle(fontSize = 13.sp, color = Palette.textSecondary, fontWeight = FontWeight.Medium))
        drawText(ct, topLeft = Offset(chrono.x - ct.size.width / 2, chrono.y + 20.dp.toPx()))
    }
}

/**
 * How sure the estimate is: a seal, the percentage, a segmented bar of the data behind it and a
 * round arrow button that nudges forward on press.
 */
@Composable
private fun ConfidenceCard(confidence: Int, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    val band = coverageBand(confidence)
    val ink = band.ink
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val nudge by animateFloatAsState(if (pressed) 4f else 0f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "nudge")
    Row(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(ink)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("$confidence% confidence", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = ink)
            Text(
                "${band.label} data coverage",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Palette.textSecondary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(34.dp).offset(x = nudge.dp).clip(CircleShape).background(Palette.surfaceHigh),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "See what's behind it", Modifier.size(16.dp), tint = Palette.textPrimary) }
    }
}

/** A scalloped seal with a tick, drawn rather than an icon font; it pops in once. */
@Composable
private fun Badge(color: Color) {
    val pop = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) }
    Canvas(Modifier.size(28.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
        val c = center
        val p = Path()
        val n = 10
        val outer = size.minDimension / 2 * 0.86f
        for (i in 0..n * 2) {
            val a = Math.PI * i / n
            val rr = if (i % 2 == 0) outer else outer * 0.86f
            val pt = Offset(c.x + rr * cos(a).toFloat(), c.y + rr * sin(a).toFloat())
            if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
        }
        p.close()
        drawPath(p, color)
        val tick = Path().apply { moveTo(size.width * 0.33f, size.height * 0.52f); lineTo(size.width * 0.45f, size.height * 0.64f); lineTo(size.width * 0.69f, size.height * 0.38f) }
        drawPath(tick, Palette.background, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

internal fun AgeGroup.icon(): ImageVector = when (this) {
    AgeGroup.SLEEP -> Icons.Outlined.Bedtime
    AgeGroup.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsRun
    AgeGroup.FITNESS -> Icons.Outlined.FavoriteBorder
    AgeGroup.LIFESTYLE -> Icons.Outlined.WbSunny
    AgeGroup.BLOOD -> Icons.Outlined.Bloodtype
}

/** A group row that opens in place to show each marker on its scale. */
@Composable
internal fun AgeGroupCard(group: AgeGroupResult, expanded: Boolean = false, onLabs: (() -> Unit)? = null, onMarker: (AgeMarker) -> Unit) {
    var open by rememberSaveable(group.group) { mutableStateOf(expanded) }
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "chev")
    val shape = RoundedCornerShape(if (open) 26.dp else 40.dp)
    val ink = AgeInk.text(group.years)
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) "Collapse" else "Expand") { open = !open }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupRing(group, Modifier.size(58.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(group.group.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(if (group.markers.isEmpty()) "No data available" else ageDifference(group.years), style = MaterialTheme.typography.titleSmall, color = ink)
            }
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(22.dp).rotate(turn - 90f + 90f), tint = Palette.textMuted)
            Spacer(Modifier.width(8.dp))
        }
        AnimatedVisibility(open, enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                group.markers.forEach { m -> MarkerRow(m) { onMarker(m) } }
                group.group.unavailable(group.markers).takeIf { it.isNotEmpty() }?.let {
                    Text("Not measured yet: " + it.joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                if (group.group == AgeGroup.BLOOD) {
                    if (onLabs != null) TextButton(onClick = onLabs) {
                        Text("Open lab results", color = Palette.accent)
                    } else if (group.markers.isEmpty()) Text("No eligible lab results", color = Palette.textSecondary)
                }
            }
        }
    }
}

/** Ring showing how much of the group pulls younger (green) versus older (amber), icon inside. */
@Composable
internal fun GroupRing(group: AgeGroupResult, modifier: Modifier) {
    val younger = group.markers.filter { it.years < 0 }.sumOf { -it.years }
    val older = group.markers.filter { it.years > 0 }.sumOf { it.years }
    val total = (younger + older).takeIf { it > 0 } ?: 1.0
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val sweep = rememberReveal(group.group.name)
    LaunchedEffect(sweep) { if (!reduced) sweep.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = 5.dp.toPx()
            val tl = Offset(w / 2, w / 2)
            val sz = Size(size.width - w, size.height - w)
            drawArc(Palette.track, 0f, 360f, false, tl, sz, style = Stroke(w))
            val g = (younger / total * 360).toFloat() * sweep.value
            val o = (older / total * 360).toFloat() * sweep.value
            // Two arcs with a small gap between them, so neither cap covers the other.
            val gap = if (o > 0 && g > 0) 16f else 0f
            val arc = Stroke(w, cap = StrokeCap.Round)
            if (o > gap) drawArc(AgeInk.older, -90f + gap / 2, o - gap, false, tl, sz, style = arc)
            if (g > gap) drawArc(AgeInk.younger, -90f + o + gap / 2, g - gap, false, tl, sz, style = arc)
        }
        Box(Modifier.fillMaxSize(.69f).clip(CircleShape).background((if (group.markers.isEmpty()) Palette.textSecondary else AgeInk.of(group.years)).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(group.group.icon(), null, Modifier.size(20.dp), tint = if (group.markers.isEmpty()) Palette.textSecondary else AgeInk.text(group.years))
        }
    }
}

@Composable
internal fun MarkerRow(m: AgeMarker, onOpen: () -> Unit) {
    val ink = AgeInk.text(m.years)
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.name + if (m.estimated) " (est.)" else "", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                TickScale(m, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(58.dp)) {
                Text(signed(m.years), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp), color = ink)
                Text("years", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
    }
}

/**
 * The scale under each marker: a row of small rounded ticks, the good range tinted, a thicker
 * tick at the user's value with the value above it and the ends labelled.
 */
@Composable
internal fun TickScale(m: AgeMarker, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val ink = AgeInk.of(m.years)
    val grow = rememberReveal(m.key)
    LaunchedEffect(m.key) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val end = TextStyle(fontSize = 12.sp, color = Palette.textMuted)
    val valueStyle = TextStyle(fontSize = 13.sp, color = Palette.textPrimary, fontWeight = FontWeight.Medium)
    Canvas(modifier.height(44.dp)) {
        val n = 38
        val gap = size.width / n
        val tickTop = 24.dp.toPx()
        val h = 14.dp.toPx()
        fun frac(v: Double) = ((v - m.min) / (m.max - m.min)).coerceIn(0.0, 1.0).toFloat()
        val valueX = frac(m.value) * (size.width - gap) + gap / 2
        for (i in 0 until n) {
            val x = i * gap + gap / 2
            val v = m.min + (m.max - m.min) * (i + 0.5) / n
            val good = v >= m.goodFrom && v <= m.goodTo
            val c = if (good) ink.copy(alpha = 0.55f + 0.45f * grow.value) else Palette.track
            drawRoundRect(c, Offset(x - 1.5.dp.toPx(), tickTop), Size(3.dp.toPx(), h), CornerRadius(1.5.dp.toPx()))
        }
        // The value marker.
        val mx = valueX
        drawRoundRect(ink.copy(alpha = 0.25f), Offset(mx - 4.dp.toPx(), tickTop - 4.dp.toPx()), Size(8.dp.toPx(), h + 8.dp.toPx()), CornerRadius(4.dp.toPx()))
        drawRoundRect(ink, Offset(mx - 2.5.dp.toPx(), tickTop - 3.dp.toPx()), Size(5.dp.toPx(), h + 6.dp.toPx()), CornerRadius(2.5.dp.toPx()))
        // The value sits above its marker; an end label it would run into steps aside.
        val vt = measurer.measure(m.display, valueStyle)
        val vx = (mx - vt.size.width / 2).coerceIn(0f, size.width - vt.size.width)
        val pad = 6.dp.toPx()
        val lo = measurer.measure(m.minLabel, end)
        if (lo.size.width + pad < vx) drawText(lo, topLeft = Offset(0f, 0f))
        if (m.maxLabel.isNotEmpty()) {
            val hi = measurer.measure(m.maxLabel, end)
            if (size.width - hi.size.width > vx + vt.size.width + pad) drawText(hi, topLeft = Offset(size.width - hi.size.width, 0f))
        }
        drawText(vt, topLeft = Offset(vx, -1.dp.toPx()))
    }
}

/** One marker in full: value and years for the scrubbed day, a chart against its average, its scale. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgeMarkerSheet(report: BioAgeReport, initial: AgeMarker, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(initial.key) }
    val m = report.markers.firstOrNull { it.key == key } ?: initial
    val siblings = report.groups.first { g -> g.markers.any { it.key == m.key } }.markers
    var focus by remember(m.key) { mutableStateOf<Pair<LocalDate, Double>?>(null) }
    val shown = focus ?: m.daily.lastOrNull()
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = false), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text(m.name, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(shown?.let { fmtValue(m, it.second) } ?: m.display, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp), color = Palette.textPrimary)
                    Text(shown?.first?.format(dayFmt) ?: "", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                Text("${signed(m.years)} years", style = MaterialTheme.typography.titleMedium, color = AgeInk.of(m.years))
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(siblings, key = { it.key }) { s ->
                    val on = s.key == m.key
                    FilterChip(on, { key = s.key }, { Text(s.name) })
                }
            }
            Spacer(Modifier.height(12.dp))
            if (m.daily.size >= 2) MarkerChart(m, onFocus = { focus = it }, modifier = Modifier.fillMaxWidth().height(280.dp).padding(horizontal = 12.dp))
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.surfaceHigh).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = Palette.textSecondary)
                Spacer(Modifier.width(8.dp))
                Text(m.reference, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            Spacer(Modifier.height(18.dp))
            val shape = dev.watchtracker.ui.components.CardShape
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().cardSurface(shape).padding(16.dp)) {
                TickScale(m, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text(
                    buildAnnotatedString {
                        append("${m.name}: ")
                        withStyle(SpanStyle(color = AgeInk.of(m.years))) { append(if (m.years < -0.05) "Younger" else if (m.years > 0.05) "Older" else "Neutral") }
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary,
                )
                Text(
                    if (m.years <= 0) "Takes ${"%.1f".format(Locale.US, abs(m.years))} years off your age"
                    else "Adds ${"%.1f".format(Locale.US, m.years)} years, the green range removes it",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun fmtValue(m: AgeMarker, v: Double): String = when (m.key) {
    "asleep" -> { val mm = (v * 60).roundToInt(); "${mm / 60}h ${mm % 60}m" }
    "steps" -> "%,d".format(Locale.US, v.roundToInt())
    "consistency" -> "${v.roundToInt()}%"
    "z23", "z45" -> "${v.roundToInt()} min"
    "strength" -> "${v.roundToInt()} min"
    "fat" -> "%.1f%%".format(Locale.US, v)
    "stress" -> "%.1f".format(Locale.US, v)
    "rhr" -> "${v.roundToInt()} bpm"
    "hrv" -> "${v.roundToInt()} ms"
    else -> "${v.roundToInt()}"
}

/**
 * The marker's history: amber where it sits on the ageing side of the user's average and green on
 * the younger side, a dotted average line with its value in a pill, the last stretch filled, and a
 * scrub line that reports the touched day.
 */
@Composable
private fun MarkerChart(m: AgeMarker, onFocus: (Pair<LocalDate, Double>?) -> Unit, modifier: Modifier) {
    val pts = remember(m) {
        // Weekly averages read better than raw days over months.
        val raw = m.daily.sortedBy { it.first }
        if (raw.size > 45) raw.groupBy { it.first.toEpochDay() / 7 }.map { (_, v) -> v.last().first to v.map { it.second }.average() } else raw
    }
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(m.key) { reveal.snapTo(0f); reveal.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    var scrub by remember(m.key) { mutableStateOf<Int?>(null) }
    val avg = pts.map { it.second }.average()
    val axis = TextStyle(fontSize = 10.sp, color = Palette.textMuted)
    Canvas(
        modifier.pointerInput(m.key) {
            detectDragGestures(onDragStart = { o ->
                val w = size.width - 40.dp.toPx()
                val i = ((o.x / w) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
                scrub = i; onFocus(pts[i])
            }) { change, _ ->
                val w = size.width - 40.dp.toPx()
                val i = ((change.position.x / w) * (pts.size - 1)).roundToInt().coerceIn(0, pts.lastIndex)
                if (i != scrub) { scrub = i; onFocus(pts[i]); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
        },
    ) {
        val gutter = 40.dp.toPx()
        val bottom = 26.dp.toPx()
        val w = size.width - gutter
        val h = size.height - bottom
        val lo = pts.minOf { it.second }
        val hi = pts.maxOf { it.second }
        val pad = (hi - lo).coerceAtLeast(1e-6) * 0.15
        val y0 = lo - pad
        val y1 = hi + pad
        fun x(i: Int) = if (pts.size == 1) w / 2 else w * i / (pts.size - 1)
        fun y(v: Double) = (h - (v - y0) / (y1 - y0) * h).toFloat()
        // Grid and right axis.
        for (k in 0..3) {
            val v = y0 + (y1 - y0) * k / 3
            val yy = y(v)
            drawLine(Palette.grid, Offset(0f, yy), Offset(w, yy), 1f)
            val t = measurer.measure(compact(v, m), axis)
            drawText(t, topLeft = Offset(w + 8.dp.toPx(), yy - t.size.height / 2))
        }
        val good = { v: Double -> if (m.higherIsBetter) v >= avg else v <= avg }
        clipRect(right = w * reveal.value + 6.dp.toPx()) {
            // Fill under the most recent stretch, in the colour of where it ended.
            val last = pts.lastIndex
            val first = (last - 2).coerceAtLeast(0)
            val fillPath = Path().apply {
                moveTo(x(first), h)
                for (i in first..last) lineTo(x(i), y(pts[i].second))
                lineTo(x(last), h); close()
            }
            val endInk = if (good(pts.last().second)) AgeInk.younger else AgeInk.older
            drawPath(fillPath, Brush.verticalGradient(listOf(endInk.copy(alpha = 0.22f), endInk.copy(alpha = 0.0f)), startY = 0f, endY = h))
            for (i in 1 until pts.size) {
                val a = Offset(x(i - 1), y(pts[i - 1].second))
                val b = Offset(x(i), y(pts[i].second))
                val ca = if (good(pts[i - 1].second)) AgeInk.younger else AgeInk.older
                val cb = if (good(pts[i].second)) AgeInk.younger else AgeInk.older
                drawLine(Brush.linearGradient(listOf(ca, cb), a, b), a, b, 2.4.dp.toPx(), cap = StrokeCap.Round)
            }
            if (pts.size <= 40) pts.forEachIndexed { i, p ->
                val c = Offset(x(i), y(p.second))
                drawCircle(Palette.background, 3.6.dp.toPx(), c)
                drawCircle(if (good(p.second)) AgeInk.younger else AgeInk.older, 3.6.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
            }
        }
        // Average line with its pill.
        val ay = y(avg)
        drawLine(AgeInk.older.copy(alpha = 0.8f), Offset(0f, ay), Offset(w, ay), 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        drawChartPill(measurer, avgLabel(compact(avg, m)), w * 0.42f, ay, AgeInk.older)
        // Dates.
        for (k in 0 until 5) {
            val i = (pts.lastIndex * k / 4)
            val t = measurer.measure(pts[i].first.format(axisFmt), axis)
            drawText(t, topLeft = Offset((x(i) - t.size.width / 2).coerceIn(0f, w - t.size.width), h + 8.dp.toPx()))
        }
        // Focus.
        val fi = scrub ?: pts.lastIndex
        val fc = Offset(x(fi), y(pts[fi].second))
        val fink = if (good(pts[fi].second)) AgeInk.younger else AgeInk.older
        if (scrub != null) drawLine(Palette.textSecondary, Offset(fc.x, 0f), Offset(fc.x, h), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
        drawCircle(fink.copy(alpha = 0.25f), 11.dp.toPx(), fc)
        drawCircle(Color.White, 5.5.dp.toPx(), fc)
        drawCircle(fink, 4.dp.toPx(), fc)
    }
}

private fun compact(v: Double, m: AgeMarker): String = when (m.key) {
    "steps" -> if (v >= 1000) "%.1fk".format(Locale.US, v / 1000) else "${v.roundToInt()}"
    "asleep" -> "%.1fh".format(Locale.US, v)
    "fat", "stress" -> "%.1f".format(Locale.US, v)
    else -> "${v.roundToInt()}"
}

/**
 * What the confidence rests on, in the same geometric style as the breakdowns: the number, one
 * line on how to raise it, then a row of day squares for each kind of data (filled when the
 * watch recorded it) and the measures used.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConfidenceSheet(
    report: BioAgeReport,
    onLabs: () -> Unit,
    initialInfo: Boolean = false,
    onDismiss: () -> Unit,
) {
    var info by rememberSaveable { mutableStateOf(initialInfo) }
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = remember(report, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reveal) { if (!reduced) reveal.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    val surface = Palette.surface
    val mainScroll = rememberScrollState()
    val infoScroll = rememberScrollState()
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        androidx.activity.compose.BackHandler(enabled = info) { info = false }
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = { if (info) info = false else onDismiss() }) {
                    Icon(Icons.Filled.Close, if (info) "Close explanation" else "Close",
                        Modifier.size(22.dp),
                        tint = Palette.textPrimary)
                }
                Text(if (info) "How confidence works" else "Confidence level", Modifier.weight(1f),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (info) Spacer(Modifier.width(48.dp)) else GlassIconButton({ info = true }) {
                    Icon(Icons.Outlined.Info, "How confidence works",
                        Modifier.size(22.dp),
                        tint = Palette.textPrimary)
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false)
                .verticalScroll(if (info) infoScroll else mainScroll).padding(bottom = 24.dp)) {
                if (!info) ConfidenceDial(report) { reveal.value }
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (info) ConfidenceGuide(report)
                    else {
                        if (report.coverage.isNotEmpty()) {
                            Text("Last 30 days", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                report.coverage.forEach { CoverageRow(it, reveal.value) }
                            }
                        }
                        AgeCoverageDetails(report, onLabs)
                        Text("For information only · Not a medical test", style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium, color = Palette.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfidenceGuide(report: BioAgeReport) {
    ConfidenceScale(report.confidence)
    Text("Blood biomarkers", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(22.dp))) {
        GuideItem(GuideArt.RESULT, "Included", "Latest result under a year old with a reference limit.")
        GuideDivider()
        GuideItem(GuideArt.MISSING, "Unavailable", "No recent result with a reference limit.")
    }
    Text("Physiology and lifestyle", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(22.dp))) {
        GuideItem(GuideArt.DAYS, "Recorded days", "Sleep, resting heart rate and steps each count over 30 days.")
        GuideDivider()
        GuideItem(GuideArt.MEASURES, "Measures", "Up to nine measures count, including eligible blood tests.")
        GuideDivider()
        GuideItem(GuideArt.AVERAGE, "How it adds up", "The four coverage rates are averaged, rounded and capped at 99%.")
    }
}

@Composable
private fun GuideDivider() {
    Box(Modifier.padding(start = 74.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(Palette.divider))
}

private enum class GuideArt { RESULT, MISSING, DAYS, MEASURES, AVERAGE }

@Composable
private fun GuideItem(art: GuideArt, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoverageIllustration(art)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(detail, style = MaterialTheme.typography.bodyLarge, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Medium, color = Palette.textSecondary)
        }
    }
}

/** A report with a signed seal, calendar, measurement grid and calculation, drawn on a 48-unit grid. */
@Composable
private fun CoverageIllustration(art: GuideArt) {
    val accent = when (art) {
        GuideArt.RESULT -> Color(0xFF33769E)
        GuideArt.MISSING -> Color(0xFF69758B)
        GuideArt.DAYS -> Color(0xFF7763C4)
        GuideArt.MEASURES -> Color(0xFF398CA0)
        GuideArt.AVERAGE -> Color(0xFF526EBE)
    }
    val dark = Palette.isDark
    val paper = if (dark) Color(0xFF404452) else Color(0xFFFCFDFF)
    val ink = if (dark) androidx.compose.ui.graphics.lerp(accent, Color.White, .47f) else accent
    Canvas(Modifier.size(48.dp)) {
        val unit = size.width / 48f
        scale(unit, unit, Offset.Zero) {
            val corner = CornerRadius(6f)
            val origin = Offset(6f, 5f)
            val sheet = Size(33f, 38f)
            drawRoundRect(accent.copy(.18f), Offset(6f, 7f), sheet, corner)
            drawRoundRect(paper, origin, sheet, corner)
            drawRoundRect(ink.copy(.26f), origin, sheet, corner, style = Stroke(1.1f))
            fun line(x: Float, y: Float, end: Float, alpha: Float = .5f) {
                drawLine(ink.copy(alpha), Offset(x, y), Offset(end, y), 2.6f, StrokeCap.Round)
            }
            when (art) {
                GuideArt.RESULT, GuideArt.MISSING -> {
                    line(12f, 13f, 23f, .90f)
                    line(12f, 20f, 31f)
                    line(12f, 26f, 23f)
                    line(12f, 32f, 19f)
                    val stamp = Offset(35f, 34f)
                    drawCircle(paper, 12.5f, stamp)
                    drawCircle(Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(accent, Color.White, .30f),
                        accent), Offset(29f, 24f), Offset(40f, 44f)), 10.7f, stamp)
                    if (art == GuideArt.RESULT) {
                        drawLine(Color.White, Offset(30f, 34f), Offset(33.5f, 37.5f), 2.5f, StrokeCap.Round)
                        drawLine(Color.White, Offset(33.5f, 37.5f), Offset(40f, 30.5f), 2.5f, StrokeCap.Round)
                    } else drawLine(Color.White, Offset(31f, 34f), Offset(39f, 34f), 2.5f, StrokeCap.Round)
                }
                GuideArt.DAYS, GuideArt.MEASURES -> {
                    if (art == GuideArt.DAYS) {
                        line(11f, 14f, 34f, .72f)
                        for (x in listOf(15f, 30f)) drawLine(ink, Offset(x, 3f), Offset(x, 8f), 3f, StrokeCap.Round)
                    }
                    repeat(9) { i ->
                        val calendar = art == GuideArt.DAYS
                        val y = if (calendar) 19f + i / 3 * 7 else 11f + i / 3 * 10
                        val cell = if (calendar) 4.5f else 6f
                        drawRoundRect(ink.copy(if (calendar && i % 4 == 0) .22f else .85f),
                            Offset(11f + i % 3 * 8.5f, y), Size(cell, cell), CornerRadius(1.4f))
                    }
                }
                GuideArt.AVERAGE -> {
                    line(12f, 13f, 32f)
                    for (i in 0..3) {
                        val h = when (i) { 0 -> 11f; 1 -> 18f; 2 -> 9f; else -> 14f }
                        drawRoundRect(ink.copy(.74f), Offset(11f + i * 6.5f, 37f - h), Size(4f, h), CornerRadius(2f))
                    }
                    line(9f, 24f, 36f, 1f)
                }
            }
        }
    }
}

/** What was recorded, one upright key a day (or a measure), raised where there is data. */
@Composable
private fun CoverageRow(c: dev.watchtracker.domain.Coverage, reveal: Float) {
    val (icon, color) = when (c.label.lowercase()) {
        "sleep" -> Icons.Outlined.Bedtime to Color(0xFF7B6CF0)
        "heart" -> Icons.Outlined.FavoriteBorder to Color(0xFFE8556A)
        "steps" -> Icons.AutoMirrored.Outlined.DirectionsRun to AgeInk.younger
        else -> Icons.Outlined.WbSunny to Color(0xFF3E8BF7)
    }
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        dev.watchtracker.ui.workout.GlyphTile(icon, if (c.have == 0) Palette.textMuted else color, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)) { append("${c.have}") }
                    append(" of ${c.of}" + if (c.days.size > 12) " days" else "")
                }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            Spacer(Modifier.height(7.dp))
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val n = c.days.size.coerceAtLeast(1)
                val step = size.width / n
                val key = Size(step - minOf(step * .36f, 5.dp.toPx()), size.height - 1.6.dp.toPx())
                val radius = minOf(key.width / 2, 5.dp.toPx())
                c.days.forEachIndexed { i, on ->
                    val at = Offset(i * step, 0f)
                    val lit = on && reveal * (n + 6) - i > 0f
                    with(dev.watchtracker.ui.workout.KeyArt) { if (lit) raised(color, at, key, radius) else slot(at, key, radius) }
                }
            }
        }
    }
}
