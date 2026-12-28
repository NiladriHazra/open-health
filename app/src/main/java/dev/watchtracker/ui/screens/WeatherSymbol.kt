package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.sin

private typealias WeatherLayer = DrawScope.() -> Unit

/** MET symbol codes. The enclosing chip or forecast row supplies the spoken condition. */
@Composable
internal fun WeatherSymbol(symbol: String, modifier: Modifier = Modifier) {
    val dark = Palette.isDark
    Spacer(modifier.size(28.dp).drawWithCache {
        val code = symbol.lowercase()
        val kind = code.substringBefore('_')
        val clear = kind == "clearsky"
        val fair = kind == "fair"
        val sky = clear || fair || kind == "partlycloudy" || "showers" in kind
        val storm = "thunder" in kind
        val wet = storm || "rain" in kind || "snow" in kind || "sleet" in kind
        val fog = kind == "fog"
        val twilight = clear && code.endsWith("_polartwilight")
        val large = size.minDimension >= 48.dp.toPx()
        val unit = size.minDimension / 100f
        val skyLayer = when {
            !sky -> null
            code.endsWith("_night") -> weatherMoon(large)
            else -> weatherSun(large, dark)
        }
        val cloud = if (clear) null else weatherCloud(large, dark, wet && (!sky || storm))
        val shower = if (wet) weatherShower(kind, dark) else null
        val haze = if (fog || twilight) weatherHaze(dark) else null
        val cloudWidth = when {
            fair -> .79f
            wet && sky -> .94f
            else -> 1f
        }
        val cloudTop = when {
            wet && sky -> 18f
            wet || fog -> 7f
            fair -> 45f
            sky -> 35f
            else -> 23f
        }
        onDrawBehind {
            translate((size.width - 100f * unit) / 2f, (size.height - 100f * unit) / 2f) {
                scale(unit, unit, Offset.Zero) {
                    if (skyLayer != null) {
                        val factor = when {
                            twilight -> .60f
                            clear -> 1f
                            wet -> .54f
                            fair -> .69f
                            else -> .62f
                        }
                        val left = when {
                            twilight -> 20f
                            clear -> 0f
                            else -> 99f - 100f * factor
                        }
                        translate(left, if (twilight) 8f else 0f) {
                            scale(factor, factor, Offset.Zero) { skyLayer() }
                        }
                    }
                    if (cloud != null) {
                        translate(if (sky) 3f else 5f, cloudTop) {
                            scale(cloudWidth, cloudWidth, Offset.Zero) { cloud() }
                        }
                    }
                    if (shower != null) translate(0f, cloudTop + 52f * cloudWidth) { shower() }
                    haze?.invoke(this)
                }
            }
        }
    })
}

private fun weatherSun(large: Boolean, dark: Boolean): WeatherLayer {
    val face = Brush.radialGradient(
        0f to Color(0xFFFFF8B6), .5f to Color(0xFFFFD540),
        .83f to Color(0xFFFFA314), 1f to Color(0xFFF7781C),
        center = Offset(39f, 34f), radius = 47f,
    )
    val rim = Brush.verticalGradient(listOf(Color(0xFFFFDC59), Color(0xFFE96612)), 21f, 79f)
    val rays = Brush.verticalGradient(
        listOf(if (dark) Color(0xFFFFE479) else Color(0xFFFFB629), Color(0xFFFF891F)), 3f, 97f,
    )
    val spokes = List(8) { i ->
        val angle = i * Math.PI / 4
        val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        Offset(50f, 50f) + direction * 35f to Offset(50f, 50f) + direction * 44f
    }
    val glint = Path().apply {
        moveTo(28f, 46f)
        cubicTo(29f, 34f, 42f, 24f, 54f, 28f)
        cubicTo(42f, 29f, 34f, 36f, 28f, 46f)
    }
    return {
        for ((inner, outer) in spokes) drawLine(rays, inner, outer, if (large) 6f else 8f, StrokeCap.Round)
        drawCircle(rim, 28f, Offset(50f, 50f))
        drawCircle(face, 26.5f, Offset(50f, 49f))
        if (large) drawPath(glint, Color(0xBFFFFFF0))
    }
}

private fun weatherMoon(large: Boolean): WeatherLayer {
    val moon = Path().apply {
        moveTo(52f, 8f)
        cubicTo(28f, 5f, 8f, 26f, 8f, 50f)
        cubicTo(8f, 74f, 27f, 92f, 51f, 92f)
        cubicTo(70f, 92f, 87f, 79f, 92f, 61f)
        cubicTo(76f, 69f, 58f, 64f, 49f, 49f)
        cubicTo(41f, 36f, 42f, 20f, 52f, 8f)
        close()
    }
    val light = Brush.radialGradient(
        0f to Color(0xFFE3F7FF), .53f to Color(0xFFAAC9FF), 1f to Color(0xFF7479CE),
        center = Offset(29f, 31f), radius = 62f,
    )
    val star = Path().apply {
        moveTo(0f, -14f)
        quadraticTo(2f, -2f, 12f, 0f)
        quadraticTo(2f, 2f, 0f, 14f)
        quadraticTo(-2f, 2f, -12f, 0f)
        quadraticTo(-2f, -2f, 0f, -14f)
        close()
    }
    val edge = Stroke(if (large) 1.5f else 2.8f, join = StrokeJoin.Round)
    return {
        drawPath(moon, light)
        drawPath(moon, Color(0x886571B8), style = edge)
        translate(70f, 26f) { drawPath(star, Color(0xFFFFBA39)) }
        if (large) translate(86f, 45f) {
            scale(.52f, .52f, Offset.Zero) { drawPath(star, Color(0xFF91B6EC)) }
        }
    }
}

/** A single 90 × 52 silhouette. Soft highlights model the lobes without seams between circles. */
private fun weatherCloud(large: Boolean, dark: Boolean, storm: Boolean): WeatherLayer {
    val shape = Path().apply {
        moveTo(19f, 52f)
        cubicTo(-5f, 52f, -7f, 19f, 17f, 16f)
        cubicTo(23f, -6f, 55f, -6f, 63f, 13f)
        cubicTo(79f, 9f, 90f, 20f, 90f, 33f)
        cubicTo(90f, 44f, 82f, 52f, 70f, 52f)
        close()
    }
    val top = if (storm) Color(0xFFD4E8FC) else Color(0xFFF0FAFF)
    val mid = when {
        storm -> Color(0xFF94AEDA)
        dark -> Color(0xFFC8E3FF)
        else -> Color(0xFFB5D4F7)
    }
    val bottom = if (storm) Color(0xFF566C9E) else Color(0xFF779BCC)
    val body = Brush.verticalGradient(0f to top, .53f to mid, 1f to bottom, startY = 0f, endY = 54f)
    val right = Brush.radialGradient(
        0f to top, .7f to mid, 1f to mid.copy(alpha = 0f), center = Offset(68f, 18f), radius = 30f,
    )
    val left = Brush.radialGradient(
        0f to top, .62f to mid, 1f to mid.copy(alpha = 0f), center = Offset(13f, 23f), radius = 26f,
    )
    val contour = Path().apply {
        moveTo(21f, 18f)
        cubicTo(25f, 4f, 41f, -1f, 53f, 8f)
        cubicTo(40f, 3f, 30f, 9f, 21f, 18f)
    }
    val edge = Stroke(if (large) 1.2f else 2.6f, join = StrokeJoin.Round)
    val ground = Brush.radialGradient(
        listOf(Color(0x46516B9B), Color(0x00516B9B)), center = Offset(45f, 53f), radius = 43f,
    )
    return {
        if (large) scale(1f, .15f, Offset(45f, 53f)) {
            drawOval(ground, Offset(2f, 10f), Size(86f, 86f))
        }
        drawPath(shape, body)
        clipPath(shape) {
            drawCircle(right, 30f, Offset(68f, 18f))
            drawCircle(left, 26f, Offset(13f, 23f))
            if (large) drawPath(contour, Color(0xB8FFFFFF))
        }
        drawPath(shape, if (dark) Color(0x4498B3D5) else Color(0x776580B3), style = edge)
    }
}

private fun weatherShower(kind: String, dark: Boolean): WeatherLayer {
    val thunder = "thunder" in kind
    val snow = "snow" in kind
    val sleet = "sleet" in kind
    val count = when {
        thunder || sleet || kind.startsWith("light") -> 2
        kind.startsWith("heavy") && !snow -> 4
        else -> 3
    }
    val drops = List(count) { i ->
        val x = 50f + (i - (count - 1) / 2f) * when {
            thunder -> 54f
            count == 2 -> 32f
            count == 3 -> 24f
            else -> 18f
        }
        val y = if (count == 3 && i == 1 || count == 4 && i in 1..2) 21f else 15f
        Offset(x, y)
    }
    val ice = if (dark) Color(0xFF8BDCFF) else Color(0xFF448CD1)
    val water = Brush.verticalGradient(
        listOf(if (dark) Color(0xFF73EBFF) else Color(0xFF42C7FA), Color(0xFF3270DE)), 7f, 28f,
    )
    val flash = Path().apply {
        moveTo(49f, -6f)
        lineTo(38f, 13f)
        lineTo(48f, 13f)
        lineTo(43f, 30f)
        lineTo(64f, 6f)
        lineTo(53f, 6f)
        lineTo(59f, -6f)
        close()
    }
    val amber = Brush.verticalGradient(listOf(Color(0xFFFFE479), Color(0xFFFF8A15)), -5f, 27f)
    val outline = Stroke(2.4f, join = StrokeJoin.Round)
    return {
        for ((i, point) in drops.withIndex()) {
            if (snow || sleet && i == 1) {
                translate(point.x, point.y) {
                    drawLine(ice, Offset(0f, -8f), Offset(0f, 8f), 4.7f, StrokeCap.Round)
                    drawLine(ice, Offset(-7f, -4f), Offset(7f, 4f), 4.7f, StrokeCap.Round)
                    drawLine(ice, Offset(-7f, 4f), Offset(7f, -4f), 4.7f, StrokeCap.Round)
                }
            } else {
                drawLine(water, point + Offset(3f, -6f), point + Offset(-3f, 6f), 7.5f, StrokeCap.Round)
            }
        }
        if (thunder) {
            drawPath(flash, Color(0xFFEA8A1C), style = outline)
            drawPath(flash, amber)
        }
    }
}

private fun weatherHaze(dark: Boolean): WeatherLayer {
    val mist = Brush.horizontalGradient(
        listOf(if (dark) Color(0xFFB4D1EF) else Color(0xFF779BCC), Color(0xFF6079AC)), 10f, 90f,
    )
    return {
        drawLine(mist, Offset(11f, 68f), Offset(77f, 68f), 6.7f, StrokeCap.Round)
        drawLine(mist, Offset(28f, 80f), Offset(90f, 80f), 6.7f, StrokeCap.Round)
        drawLine(mist, Offset(17f, 92f), Offset(60f, 92f), 6.7f, StrokeCap.Round)
    }
}
