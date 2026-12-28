package dev.watchtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.sin

/** These are the report thresholds used by MainViewModel.bioAgeOf. */
internal enum class CoverageBand(val label: String, val start: Int, val end: Int, val from: Color, val to: Color) {
    LOW("Low", 0, 40, Color(0xFFF0705A), Color(0xFFFF8E5C)),
    MODERATE("Moderate", 40, 70, Color(0xFFFF9330), Color(0xFFFFBE3D)),
    HIGH("High", 70, 100, Color(0xFF99CF82), Color(0xFF35AA82));

    val ink get() = when (this) {
        LOW -> if (Palette.isDark) Color(0xFFFFAF92) else Color(0xFFA3401D)
        MODERATE -> if (Palette.isDark) Color(0xFFFFCD70) else Color(0xFFC75300)
        HIGH -> if (Palette.isDark) Color(0xFF7EE7BA) else Color(0xFF16694E)
    }
}

internal fun coverageBand(percent: Int) = CoverageBand.entries.last { percent.coerceIn(0, 100) >= it.start }

@Composable
internal fun ConfidenceDial(report: BioAgeReport, reveal: () -> Float) {
    val score = report.confidence.coerceIn(0, 100)
    val band = coverageBand(score)
    val dark = Palette.isDark
    val face = Palette.surface
    val count = report.markers.size
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, contentAlignment = Alignment.TopCenter) {
        val width = maxWidth.coerceAtMost(440.dp)
        val compact = width / fontScale < 272.dp
        val height = width * .635f
        Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize().clipToBounds()) {
                    val w = size.width
                    val p = Offset(w * .5f, w * .45f)
                    val r = w * .362f
                    val light = band.to
                    drawRect(Brush.radialGradient(listOf(light.copy(if (dark) .32f else .42f), light.copy(0f)),
                        Offset(p.x, w * .24f), w * .48f))
                    drawRect(Brush.verticalGradient(listOf(Palette.background, Palette.background.copy(0f)), endY = w * .10f))
                    val rim = w * .421f
                    drawCircle(Brush.radialGradient(
                        0f to face, .79f to face, .86f to if (dark) Color(0xFF262628) else Color(0xFFFCFBFA),
                        .96f to face, 1f to if (dark) Color(0xFF313033) else Color.White, center = p, radius = rim), rim, p)
                    val origin = p - Offset(r, r)
                    val bounds = Size(r * 2, r * 2)
                    val thick = w * .0275f
                    val start = 160f
                    val span = 220f
                    val active = reveal().coerceIn(0f, 1f)
                    CoverageBand.entries.forEach { segment ->
                        val left = start + span * segment.start / 100f + if (segment.start == 0) 0f else 3f
                        val right = start + span * segment.end / 100f - if (segment.end == 100) 0f else 3f
                        val selected = band == segment
                        val stroke = Stroke(thick, cap = StrokeCap.Round)
                        drawArc(if (dark) Color(0xFF45454A) else Color.White, left, right - left, false,
                            origin + Offset(0f, w * .004f), bounds, style = Stroke(thick * 1.16f, cap = StrokeCap.Round))
                        drawArc(if (dark) Color(0xFF111113) else Color(0xFFE2E2E4), left, right - left,
                            false, origin, bounds, style = stroke)
                        drawArc(if (dark) Color(0xFF262629) else Color(0xFFF3F3F4), left, right - left,
                            false, origin + Offset(0f, w * .002f), bounds, style = Stroke(thick * .90f, cap = StrokeCap.Round))
                        if (selected) {
                            rotate(left, p) {
                                repeat(4) { layer ->
                                    drawArc(segment.to.copy(.065f * active), 0f, right - left, false, origin,
                                        bounds, style = Stroke(thick * (1.2f + layer * .45f), cap = StrokeCap.Round))
                                }
                                drawArc(Brush.sweepGradient(0f to segment.from, (right - left) / 360f to segment.to,
                                    1f to segment.from, center = p), 0f, right - left, false, origin, bounds,
                                    alpha = active, style = stroke)
                            }
                        }
                    }
                    // Light catches the inner lip of the ceramic dial, without adding data ticks.
                    drawArc(Brush.verticalGradient(listOf(Color.White.copy(if (dark) .12f else .95f),
                        Color.Transparent), endY = p.y), start, span, false,
                        origin + Offset(thick, thick), Size(r * 2 - thick * 2, r * 2 - thick * 2),
                        style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
                    val angle = Math.toRadians((start + span * score / 100f).toDouble())
                    val point = p + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * r
                    val lit = androidx.compose.ui.graphics.lerp(band.from, band.to,
                        (score - band.start).toFloat() / (band.end - band.start))
                    val glow = w * .075f
                    drawCircle(Brush.radialGradient(listOf(lit, lit.copy(.34f), lit.copy(0f)), point, glow),
                        glow, point, alpha = active)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(.8f), lit.copy(.34f)),
                        point - Offset(w * .012f, w * .012f), w * .052f), w * .042f, point, alpha = active)
                    drawCircle(if (dark) Color(0xFF272524) else Color.White, w * .026f, point, alpha = active)
                    drawCircle(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(lit, Color.White, .27f),
                        lit, androidx.compose.ui.graphics.lerp(lit, Color.Black, .10f)),
                        startY = point.y - w * .016f, endY = point.y + w * .016f), w * .016f, point, alpha = active)
                    drawRect(Brush.verticalGradient(listOf(Palette.background.copy(0f), Palette.background),
                        startY = size.height * .95f, endY = size.height))
                }
                Column(Modifier.offset(y = width * .073f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (!compact) Text(band.label, Modifier.background(band.to.copy(.15f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelLarge, color = band.ink)
                    Text("$score%", color = Palette.textPrimary, style = TextStyle(fontFamily = Heading,
                        fontSize = minOf(44f, width.value * .175f / fontScale).sp, letterSpacing = (-1.6).sp, fontWeight = FontWeight.SemiBold))
                    if (!compact) Text("Confidence", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
            }
            if (compact) Text("${band.label} confidence", style = MaterialTheme.typography.titleMedium, color = band.ink)
            Row(Modifier.fillMaxWidth().padding(horizontal = width * .12f), verticalAlignment = Alignment.CenterVertically) {
                Text("0", Modifier.clearAndSetSemantics {}, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                Text(if (count == 1) "1 measure included" else "$count measures included",
                    Modifier.weight(1f).padding(horizontal = 8.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Text("100", Modifier.clearAndSetSemantics {}, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** A compact key for the guide. The full dial stays on the report itself. */
@Composable
internal fun ConfidenceScale(percent: Int) {
    val active = coverageBand(percent)
    val accent = if (Palette.isDark) Color(0xFFAFC4FF) else Color(0xFF3859A6)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Data coverage", color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold)
        Text("Confidence measures data coverage. Accuracy can still vary.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge, fontSize = 15.sp,
            lineHeight = 20.sp, fontWeight = FontWeight.Medium)
        Text("$percent% · ${active.label}", color = Palette.textPrimary,
            style = TextStyle(fontFamily = Heading, fontSize = 32.sp, fontWeight = FontWeight.SemiBold))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 284.dp
            val cell = @Composable { band: CoverageBand, modifier: Modifier ->
                val selected = active == band
                val tone = if (selected) accent else Palette.textSecondary
                val weight = if (selected) FontWeight.Bold else FontWeight.Medium
                val range = "${band.start}–${band.end - 1}%"
                if (stacked) {
                    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                        Text(band.label, Modifier.weight(1f), color = tone, style = MaterialTheme.typography.titleSmall, fontWeight = weight)
                        Text(range, color = tone, style = MaterialTheme.typography.labelLarge, fontWeight = weight)
                    }
                } else {
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Spacer(Modifier.fillMaxWidth().height(5.dp).background(if (selected) accent else Palette.divider, CircleShape))
                        Text(band.label, color = tone, style = MaterialTheme.typography.titleSmall, fontWeight = weight)
                        Text(range, color = tone, style = MaterialTheme.typography.labelLarge, fontWeight = weight)
                    }
                }
            }
            if (stacked) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CoverageBand.entries.forEach { cell(it, Modifier.fillMaxWidth()) }
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CoverageBand.entries.forEach { cell(it, Modifier.weight(1f)) }
            }
        }
    }
}
