package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import dev.watchtracker.ui.components.TrendTrace
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun AtomGraphic(visual: AtomVisual, tint: Color) {
    val surface = Palette.surface
    val shape = RoundedCornerShape(22.dp)
    val ink = lerp(tint, Palette.textPrimary, if (Palette.isDark) .2f else .28f)
    var viewing by remember(visual) { mutableStateOf(false) }
    var selected by remember(visual) { mutableIntStateOf((visual as? AtomChart)?.initial ?: 0) }
    Column(
        Modifier.fillMaxWidth().cardSurface().padding(horizontal = 14.dp).padding(top = 4.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(visual.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                modifier = Modifier.weight(1f).semantics { heading() })
            IconButton({ viewing = true }, Modifier.size(48.dp)) {
                Icon(Icons.Outlined.OpenInFull, "Expand ${visual.title}", Modifier.size(21.dp), tint = ink)
            }
        }
        when (visual) {
            is AtomChart -> key(visual) { InteractiveChart(visual, ink, selected) { selected = it } }
            is AtomSketch -> {
                SketchPlot(visual, ink)
                Text(visual.alt, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
    }
    if (viewing) AtomVisualViewer(visual, ink, selected, { selected = it }) { viewing = false }
}

@Composable
private fun InteractiveChart(chart: AtomChart, ink: Color, selected: Int, select: (Int) -> Unit) {
    val cursor by animateFloatAsState(
        selected.toFloat(), tween(if (rememberReduceMotion()) 0 else 180), label = "Chart selection",
    )
    val foreground = Palette.textPrimary
    Text(chart.valueText(selected), style = MaterialTheme.typography.headlineSmall, color = foreground,
        fontWeight = FontWeight.SemiBold)
    Text(chart.labels[selected], style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = chart.labels.size
        val width = maxOf(maxWidth, 50.dp * count)
        val scroll = rememberScrollState()
        // Start with the latest reading visible, even on a compact phone.
        val viewport = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
        LaunchedEffect(scroll.maxValue, viewport) {
            val overflow = scroll.maxValue
            if (overflow in 1 until Int.MAX_VALUE && selected == chart.initial) {
                val center = (chart.initial + .5f) * (viewport + overflow) / count
                scroll.scrollTo((center - viewport / 2).toInt().coerceIn(0, overflow))
            }
        }
        Column(Modifier.horizontalScroll(scroll).width(width)) {
            AtomChartPlot(chart, ink, selected, cursor, Modifier.fillMaxWidth().height(132.dp).pointerInput(chart) {
                detectTapGestures { point -> select(chart.nearest(point.x / size.width)) }
            })
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                chart.labels.forEachIndexed { i, label ->
                    val active = i == selected
                    val spoken = "$label, ${chart.valueText(i)}"
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) ink.copy(.13f) else Color.Transparent)
                            .selectable(active, role = Role.RadioButton) { select(i) }
                            .semantics { contentDescription = spoken }
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (active) foreground else Palette.textSecondary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    ChartNote("Explore values", "Tap a ${if (chart.bars) "bar" else "point"} or its label to see the value above the chart.")
}

@Composable
internal fun AtomChartPlot(
    chart: AtomChart, ink: Color, selected: Int, cursor: Float, modifier: Modifier,
) {
    val grid = Palette.textPrimary.copy(alpha = .09f)
    val surface = Palette.surface
    val currentIndex = androidx.compose.runtime.rememberUpdatedState(selected)
    val currentCursor = androidx.compose.runtime.rememberUpdatedState(cursor)
    Spacer(modifier.drawWithCache {
        val count = chart.labels.size
        val step = size.width / count
        val margin = 10.dp.toPx()
        fun x(index: Float) = step * (index + .5f)
        fun y(value: Double) = size.height - margin - chart.fraction(value) * (size.height - 2 * margin)
        val baseline = if (chart.bars) y(0.0) else size.height - margin
        val points = chart.values.mapIndexed { i, reading -> reading?.let { Offset(x(i.toFloat()), y(it)) } }
        val trace = if (chart.bars) null else TrendTrace(points, ink, margin, baseline, 2.5.dp.toPx())
        val barWidth = min(step * .52f, 36.dp.toPx())
        val barInk = if (!chart.bars) emptyList() else points.map { point ->
            point?.let {
                Brush.horizontalGradient(
                    listOf(lerp(ink, surface, .25f), ink, lerp(ink, Color.Black, .13f)),
                    it.x - barWidth / 2, it.x + barWidth / 2,
                )
            }
        }
        onDrawBehind {
            val active = currentIndex.value
            val markerX = x(currentCursor.value)
            for (i in 0..3) {
                val level = margin + (size.height - margin * 2) * i / 3
                drawLine(grid, Offset(0f, level), Offset(size.width, level), 1.dp.toPx())
            }
            if (chart.bars) drawLine(grid, Offset(0f, baseline), Offset(size.width, baseline), 1.dp.toPx())
            trace?.draw(this)
            drawLine(ink.copy(.27f), Offset(markerX, 0f), Offset(markerX, size.height), 1.dp.toPx())
            points.forEachIndexed { i, point ->
                if (point == null) return@forEachIndexed
                if (chart.bars) {
                    val height = abs(point.y - baseline)
                    if (height == 0f) {
                        drawLine(ink, point - Offset(barWidth / 2, 0f), point + Offset(barWidth / 2, 0f), 2.dp.toPx())
                    } else {
                        drawRoundRect(checkNotNull(barInk[i]), Offset(point.x - barWidth / 2, min(point.y, baseline)),
                            Size(barWidth, height), CornerRadius(min(6.dp.toPx(), height / 2)),
                            alpha = if (i == active) 1f else .68f)
                    }
                } else {
                    drawCircle(ink, 3.dp.toPx(), point)
                    drawCircle(surface, 1.6.dp.toPx(), point)
                }
            }
            points[active]?.let { focus ->
                drawCircle(Brush.radialGradient(listOf(ink.copy(.58f), ink.copy(0f)), focus, 12.dp.toPx()),
                    12.dp.toPx(), focus)
                drawCircle(surface, 6.dp.toPx(), focus)
                drawCircle(ink, 4.dp.toPx(), focus)
            }
        }
    })
}

@Composable
internal fun SketchPlot(sketch: AtomSketch, ink: Color) {
    val foreground = Palette.textPrimary
    val measurer = rememberTextMeasurer()
    // Shapes and labels share a fixed coordinate system. The caption respects system text scaling.
    val labels = remember(sketch, measurer, foreground, ink) {
        sketch.marks.mapNotNull { mark ->
            val text = mark.text ?: return@mapNotNull null
            val (x, y) = mark.points
            val box = sketch.marks.filter { it.kind == MarkKind.BOX || it.kind == MarkKind.OVAL }
                .filter { (x - it.points[0]) in 0f..it.points[2] && (y - it.points[1]) in 0f..it.points[3] }
                .minByOrNull { it.points[2] * it.points[3] }
            val width = box?.let { (it.points[2] - 10f).toInt().coerceIn(32, 336) } ?: SKETCH_WIDTH.toInt()
            val lines = if (box != null && box.points[3] >= 40f) 2 else 1
            fun measure(size: Int) = measurer.measure(
                text, style = TextStyle(fontFamily = Body, fontSize = size.sp, lineHeight = (size + 2).sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    color = if (mark.accent) ink else foreground),
                density = Density(1f), maxLines = lines, constraints = Constraints(maxWidth = width),
            )
            val fit = (16 downTo 13).asSequence().map { measure(it) }.firstOrNull { !it.hasVisualOverflow }
            mark to (fit ?: measurer.measure(text, style = TextStyle(fontFamily = Body,
                fontSize = 13.sp, fontWeight = FontWeight.Medium, color = foreground), density = Density(1f)))
        }
    }
    Canvas(Modifier.fillMaxWidth().aspectRatio(SKETCH_WIDTH / SKETCH_HEIGHT).clip(RoundedCornerShape(12.dp))) {
        scale(size.width / SKETCH_WIDTH, pivot = Offset.Zero) {
            sketch.marks.forEach { mark ->
                drawMark(mark, if (mark.accent) ink else foreground.copy(.64f))
            }
            labels.forEach { (mark, layout) ->
                val (x, y) = mark.points
                drawText(layout, topLeft = Offset(
                    (x - layout.size.width / 2f).coerceIn(0f, max(0f, SKETCH_WIDTH - layout.size.width)),
                    (y - layout.size.height / 2f).coerceIn(0f, max(0f, SKETCH_HEIGHT - layout.size.height)),
                ))
            }
        }
    }
}

private fun DrawScope.drawMark(mark: SketchMark, color: Color) {
    if (mark.kind == MarkKind.TEXT) return
    val (x, y, a, b) = mark.points
    val origin = Offset(x, y)
    val fill = color.copy(alpha = if (mark.accent) .16f else .05f)
    val outline = Stroke(width = if (mark.accent) 2f else 1.6f)
    if (mark.accent && (mark.kind == MarkKind.BOX || mark.kind == MarkKind.OVAL)) {
        val bounds = Rect(origin, Size(a, b))
        val path = Path().apply {
            if (mark.kind == MarkKind.BOX) addRoundRect(RoundRect(bounds, CornerRadius(12f)))
            else addOval(bounds)
        }
        clipPath(path) {
            var start = x - b
            while (start < x + a) {
                drawLine(color.copy(.18f), Offset(start, y + b), Offset(start + b, y), .8f)
                start += 6f
            }
        }
    }
    when (mark.kind) {
        MarkKind.BOX -> {
            drawRoundRect(fill, origin, Size(a, b), CornerRadius(12f))
            drawRoundRect(color, origin, Size(a, b), CornerRadius(12f), style = outline)
        }
        MarkKind.OVAL -> {
            drawOval(fill, origin, Size(a, b))
            drawOval(color, origin, Size(a, b), style = outline)
        }
        MarkKind.LINE, MarkKind.ARROW -> {
            val end = Offset(a, b)
            drawLine(color, origin, end, 1.8f, StrokeCap.Round)
            if (mark.kind == MarkKind.ARROW) {
                val direction = end - origin
                val tail = direction * min(.4f, 7f / direction.getDistance())
                val wing = Offset(-tail.y, tail.x) * .65f
                drawLine(color, end - tail + wing, end, 1.8f, StrokeCap.Round)
                drawLine(color, end - tail - wing, end, 1.8f, StrokeCap.Round)
            }
        }
        MarkKind.TEXT -> Unit
    }
}
