package dev.watchtracker.ui.screens

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.theme.*
import kotlin.math.*

internal fun DayMetrics.stressReading() = stress?.let {
    (if (date == java.time.LocalDate.now()) StressMath.nowLevel(it) else null) ?: StressMath.awakeAverage(it) ?: it.average
}

@Composable
internal fun MetricDial(day: DayMetrics, metric: Detail, diameter: Dp, large: Boolean = false,
                        night: Boolean = Palette.isDark, target: ClosedFloatingPointRange<Double>? = day.recovery?.let(Coach::strainTarget),
                        neutral: Boolean = false) {
    val stress = metric == Detail.STRESS
    val stressValue = if (stress) day.stressReading() else null
    val fraction = when (metric) {
        Detail.SLEEP -> day.sleep?.performance?.div(100f)
        Detail.RECOVERY -> day.recovery?.div(100f)
        Detail.STRAIN -> day.strain?.div(Scoring.MAX_STRAIN)?.toFloat()
        else -> stressValue?.div(3.0)?.toFloat()
    }?.coerceIn(0f, 1f)
    val colors = remember(metric, large) { if (large) when (metric) {
        Detail.RECOVERY -> listOf(Color(0xffeaf200), Color(0xffa1e600), Color(0xff00a700))
        Detail.STRAIN -> listOf(Color(0xffffe477), Color(0xffffad00), Color(0xffff8302))
        Detail.SLEEP -> listOf(Color(0xffafceff), Color(0xff7a85dd), Color(0xff5849d7))
        else -> listOf(Color(0xff21c687), Color(0xff70d600), Color(0xffffdc00), Color(0xffffaa22), Color(0xffff7159))
    } else when (metric) {
        Detail.RECOVERY -> listOf(Color(0xffefef00),Color(0xff97e200),Color(0xff00b30c))
        Detail.STRAIN -> listOf(Color(0xffffe986),Color(0xffffb400),Color(0xffff7612))
        Detail.SLEEP -> listOf(Color(0xffb0d4ff),Color(0xff8398ed),Color(0xff6245da))
        else -> listOf(Color(0xff00caba), Color(0xffbfe900), Color(0xffffc300), Color(0xffff7777))
    } }
    // Fills once. Coming back to the page finds the ring as it was.
    var shown by rememberSaveable { mutableFloatStateOf(0f) }
    val score = remember { Animatable(shown) }
    LaunchedEffect(fraction) {
        val targetScore = fraction ?: 0f
        shown = targetScore
        if (score.value != targetScore) score.animateTo(targetScore, tween(750, easing = FastOutSlowInEasing))
    }
    val face = when {
        large && night -> Color(0xff3d4267)
        large && stress -> Color(0xfff9f9fb)
        night -> (if (neutral) Color(0xff2b2b2e) else Color(0xff393f61))
        else -> Color.White
    }
    val ink = if (night) Color.White else Color(0xff242528)
    val shell = remember(face, large, night, neutral) {
        val bottom = when {
            large && night -> Color(0xff363a5b)
            night -> (if (neutral) Color(0xff1e1e20) else Color(0xff272c49))
            large -> Color.White
            else -> Color(0xfff8f8fa)
        }
        Brush.verticalGradient(listOf(face, bottom))
    }
    Box(Modifier.size(diameter).shadow(if (large) 20.dp else 9.dp, CircleShape, clip = false)
        .background(shell, CircleShape), contentAlignment = Alignment.Center) {
        val finish = if (large) Modifier.clip(CircleShape).grain(.045f) else Modifier
        Box(Modifier.fillMaxSize().then(finish).drawWithCache {
            val d = size.minDimension
            val radius = .405f * d
            val width = .083f * d
            val origin = Offset(d / 2 - radius, d / 2 - radius)
            val extent = Size(2 * radius, 2 * radius)
            val shade = if (night) Color.Black.copy(.32f) else Color(0xff888a9a).copy(.18f)
            val faceBrush = when {
                !large -> Brush.radialGradient(0f to face, .58f to face, .78f to shade, 1f to Color.Transparent, radius = d * .48f)
                stress -> Brush.radialGradient(0f to face, .69f to face, .73f to shade.copy(.08f), 1f to Color.Transparent, radius = d * .5f)
                else -> Brush.radialGradient(
                    .56f to face, .64f to shade, .71f to shade.copy(.08f), .92f to Color.Transparent,
                    radius = d * .5f,
                )
            }
            val groove = if (large && !stress) Brush.radialGradient(
                .70f to if (night) (if (neutral) Color(0xff262629) else Color(0xff333858)) else Color(0xffe9edf3),
                .81f to if (night) (if (neutral) Color(0xff232326) else Color(0xff303553)) else Color(0xfff1f5fb),
                .91f to if (night) (if (neutral) Color(0xff202022) else Color(0xff2c304d)) else Color(0xfff7faff),
                radius = d * .5f,
            ) else null
            val center = size.center
            val track = Stroke(width)
            val glow = Stroke(width * 1.36f, cap = StrokeCap.Round)
            val stroke = Stroke(width, cap = StrokeCap.Round)
            val stop = (fraction ?: 0f).coerceIn(.001f, .9999f)
            val band = if (large && !stress) Brush.sweepGradient(
                0f to colors[0], stop * .52f to colors[1], stop to colors[2], 1f to colors[2],
            ) else null
            var cachedEnd = Float.NaN
            var cachedBrush: Brush? = null
            val innerGlow = Stroke(width * 1.16f, cap = StrokeCap.Round)
            val outerGlow = Stroke(width * 1.78f, cap = StrokeCap.Round)
            val ticks = if (stress) List(81) { i ->
                val t = i / 80f
                val x = t * (colors.lastIndex - .001f)
                val angle = Math.toRadians(-135.0 + 270 * t)
                val axis = Offset(sin(angle).toFloat(), -cos(angle).toFloat())
                Triple(lerp(colors[x.toInt()], colors[x.toInt() + 1], x % 1f),
                    center + axis * (.437f * d), center + axis * (.406f * d))
            } else emptyList()
            val pointer = if (stress && fraction != null) Path().apply {
                if (large) {
                    moveTo(center.x, .066f * d)
                    lineTo(center.x - .016f * d, .15f * d)
                    lineTo(center.x + .016f * d, .15f * d)
                } else {
                    moveTo(center.x, .053f * d)
                    lineTo(center.x - .019f * d, .13f * d)
                    lineTo(center.x + .019f * d, .13f * d)
                }
                close()
            } else null
            // Cache the strain target geometry. The score moves independently of this band.
            val mask = if (metric == Detail.STRAIN && target != null && fraction != null) {
                val a = (target.start / Scoring.MAX_STRAIN * 360).toFloat()
                val b = (target.endInclusive / Scoring.MAX_STRAIN * 360).toFloat()
                Path().apply {
                    arcTo(Rect(center, radius + width / 2), a, b - a, true)
                    arcTo(Rect(center, radius - width / 2), b, a - b, false)
                    close()
                }
            } else null
            val stripeBrush = if (mask != null && d > 0f) {
                val pitch = d / 45f
                val strokeW = d * .006f
                val pPerp = pitch / sqrt(2f)
                val bg = Color.White.copy(if (large) .4f else .58f)
                val fg = Color(0xffffa021)
                val peakAlpha = strokeW.coerceIn(0f, 1f)
                val peak = if (peakAlpha < 1f) fg.copy(alpha = peakAlpha).compositeOver(bg) else fg
                val mid = fg.copy(alpha = peakAlpha * .5f).compositeOver(bg)
                val halfCore = ((strokeW - 1f) / 2f).coerceAtLeast(0f) / pPerp
                val halfEdge = ((strokeW + 1f) / 2f) / pPerp
                val halfMid = (halfCore + halfEdge) * .5f
                val t0 = (.5f - halfEdge).coerceIn(0f, .5f)
                val t1 = (.5f - halfMid).coerceIn(t0, .5f)
                val t2 = (.5f - halfCore).coerceIn(t1, .5f)
                val t3 = (.5f + halfCore).coerceIn(.5f, 1f)
                val t4 = (.5f + halfMid).coerceIn(t3, 1f)
                val t5 = (.5f + halfEdge).coerceIn(t4, 1f)
                // Place stripe centers at t = 0.5 so the repeat seam falls in solid background.
                Brush.linearGradient(
                    0f to bg,
                    t0 to bg,
                    t1 to mid,
                    t2 to peak,
                    t3 to peak,
                    t4 to mid,
                    t5 to bg,
                    1f to bg,
                    start = Offset(-pitch * .25f, pitch * .25f),
                    end = Offset(pitch * .25f, -pitch * .25f),
                    tileMode = TileMode.Repeated,
                )
            } else null
            val boundaries = if (large && mask != null && target != null) Path().apply {
                for (value in listOf(target.start, target.endInclusive)) {
                    val angle = 2 * PI * value / Scoring.MAX_STRAIN
                    val axis = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val a = center + axis * (radius - width / 2)
                    val b = center + axis * (radius + width / 2)
                    moveTo(a.x, a.y)
                    lineTo(b.x, b.y)
                }
            } else null
            val edge = Stroke(width * .12f)
            onDrawBehind {
                val progress = score.value
                drawCircle(faceBrush)
                if (stress) {
                    ticks.forEachIndexed { i, (color, start, end) ->
                        val active = fraction != null && i / 80f <= progress
                        drawLine(color, start, end, d * .01f, alpha = if (active) 1f else .28f)
                    }
                    if (pointer != null) rotate(-135f + 270 * progress) { drawPath(pointer, Color(0xff00afa9)) }
                } else {
                    if (groove != null) drawCircle(groove, radius, style = track)
                    else drawCircle(if (night) (if (neutral) Color(0xff2c2c30) else Color(0xff292f50)) else Color(0xfff0f0f2), radius, style = track)
                    rotate(-90f) {
                        if (progress > 0f) {
                            val end = progress.coerceIn(.01f, .995f)
                            val brush = band ?: cachedBrush?.takeIf { end == cachedEnd } ?: Brush.sweepGradient(
                                0f to colors[0], end * .55f to colors[1], end to colors[2], 1f to colors[0],
                            ).also {
                                cachedEnd = end
                                cachedBrush = it
                            }
                            if (large) {
                                drawArc(brush, 0f, 360f * progress, false, origin, extent, style = outerGlow, alpha = .065f)
                                drawArc(brush, 0f, 360f * progress, false, origin, extent, style = innerGlow, alpha = .23f)
                            }
                            drawArc(brush, 0f, 360f * progress, false, origin, extent, style = glow, alpha = .13f)
                            drawArc(brush, 0f, 360f * progress, false, origin, extent, style = stroke)
                            drawCircle(colors.first(), width / 2, center + Offset(radius, 0f))
                        }
                        if (mask != null && stripeBrush != null) {
                            drawPath(mask, stripeBrush)
                            if (boundaries != null) drawPath(boundaries, face, style = edge)
                        }
                    }
                }
            }
        })
        if (large) {
            HeroReading(metric, diameter, fraction, day.recovery, stressValue, night, face, ink)
        } else {
            Column(Modifier.size(diameter * .625f).shadow(4.dp, CircleShape).background(face, CircleShape),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val font = (diameter.value * .216f).sp
                Text(buildAnnotatedString {
                    append(fraction?.let { (it * 100).roundToInt().toString() } ?: "—")
                    if (!stress && fraction != null) withStyle(SpanStyle(fontSize = font * .65f)) { append("%") }
                }, fontSize = font, fontFamily = Heading, color = ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BoxScope.HeroReading(
    metric: Detail, diameter: Dp, fraction: Float?, recovery: Int?, stress: Double?,
    night: Boolean, face: Color, ink: Color,
) {
    val scale = LocalDensity.current
    val value = fraction?.let { (it * 100).roundToInt() }
    val stressDial = metric == Detail.STRESS
    val zone = recovery?.let { RecoveryZone.of(it) }
    val band = stress?.let { StressBand.of(it) }
    val label = when (metric) {
        Detail.SLEEP -> "Quality"
        Detail.STRAIN -> "Strain"
        Detail.RECOVERY -> when (zone) {
            RecoveryZone.GREEN -> "Recovered"
            RecoveryZone.YELLOW -> "Maintaining"
            RecoveryZone.RED -> "Rest needed"
            null -> "Recovery"
        }
        else -> band?.label ?: "Stress"
    }
    val scoreInk = when {
        night || value == null -> ink
        stressDial -> Color(0xff5e6062)
        metric == Detail.STRAIN -> Color(0xffff7612)
        metric == Detail.RECOVERY -> Color(0xff00b30c)
        else -> Color(0xff6245da)
    }
    val labelInk = when (band) {
        StressBand.CALM -> if (night) Color(0xff5bf4ca) else Color(0xff008673)
        StressBand.BALANCED -> if (night) Color(0xffffea71) else Color(0xffa47e00)
        StressBand.ELEVATED -> if (night) Color(0xffffb660) else Color(0xffb26200)
        StressBand.HIGH -> if (night) Color(0xffffa09a) else Color(0xffc63d37)
        null -> ink.copy(if (night) .62f else .58f)
    }
    // Size the scale to its dial. TalkBack reads the complete value and unit as one control.
    val font = with(scale) { (diameter * .20f).toSp() }
    val caption = with(scale) { (diameter * .074f).toSp() }
    val lip = remember(night, scoreInk) {
        Brush.verticalGradient(listOf(Color.White.copy(if (night) .17f else 1f), scoreInk.copy(.3f)))
    }
    val reading = when {
        value == null -> "No reading"
        stressDial -> "$value out of 100"
        else -> "$value percent"
    }
    Column(
        Modifier.size(diameter * if (stressDial) .70f else .637f)
            .clearAndSetSemantics { contentDescription = "$reading, $label" }
            .shadow(if (stressDial) 1.dp else 6.dp, CircleShape, clip = false)
            .background(lip, CircleShape).padding(.85.dp).background(face, CircleShape),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(buildAnnotatedString {
            append(value?.toString() ?: "—")
            if (!stressDial && value != null) withStyle(SpanStyle(fontSize = font * .65f)) { append("%") }
        }, fontSize = font, lineHeight = font, fontFamily = Heading, color = scoreInk, maxLines = 1)
        if (stressDial) Spacer(Modifier.height(4.dp))
        Text(label, color = labelInk, fontSize = caption, lineHeight = caption * 1.15f, fontFamily = Heading, maxLines = 1)
    }
    if (stressDial) {
        listOf("0" to -.255f, "100" to .255f).forEach { (label, position) ->
            Text(label, Modifier.absoluteOffset(x = diameter * position, y = diameter * .36f).clearAndSetSemantics {},
                fontSize = caption * .82f, fontFamily = Heading, color = ink.copy(.36f), maxLines = 1)
        }
    }
}
