package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette

/** The tab, pages, seam and front cover share one coordinate system at both sizes. */
@Composable
internal fun AtomFolder(tint: Color, modifier: Modifier, open: Boolean = false) {
    val base = lerp(Color(0xff7992f4), tint, .32f)
    Canvas(modifier) {
        val unit = size.minDimension / 100f
        withTransform({ scale(unit, unit, Offset.Zero) }) {
            val tab = Path().apply {
                moveTo(3f, 25f)
                quadraticTo(3f, 12f, 15f, 12f)
                lineTo(34f, 12f)
                cubicTo(43f, 12f, 45f, 21f, 52f, 21f)
                lineTo(84f, 21f)
                quadraticTo(96f, 21f, 96f, 33f)
                lineTo(96f, 75f)
                quadraticTo(96f, 88f, 83f, 88f)
                lineTo(16f, 88f)
                quadraticTo(3f, 88f, 3f, 75f)
                close()
            }
            drawPath(tab, Brush.linearGradient(listOf(lerp(base, Color.White, .3f), base, lerp(base, Color.Black, .22f)), Offset(8f, 13f), Offset(91f, 86f)))
            val lift = if (open) 6f else 0f
            for (i in 0..1) {
                val y = 29f + 6f * i - lift
                drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xffd6def6)), y, y + 16f),
                    Offset(9f - i, y), Size(81f + 2 * i, 41f), CornerRadius(8f))
            }
            val top = if (open) 47f else 39f
            val flap = Path().apply {
                moveTo(3f, 78f)
                lineTo(if (open) 0f else 3f, top + 11f)
                quadraticTo(1f, top, 13f, top)
                lineTo(87f, top)
                quadraticTo(99f, top, 99f, top + 11f)
                lineTo(96f, 78f)
                quadraticTo(95f, 89f, 84f, 89f)
                lineTo(15f, 89f)
                quadraticTo(4f, 89f, 3f, 78f)
                close()
            }
            drawPath(flap, Brush.verticalGradient(listOf(lerp(base, Color.White, .54f), lerp(base, Color.White, .26f), base), top, 89f))
            drawPath(flap, Color.White.copy(alpha = .44f), style = Stroke(1.4f))
        }
    }
}

@Composable
internal fun FilesIntroduction(tint: Color, dismiss: () -> Unit) {
    Box(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(19.dp)).clip(RoundedCornerShape(19.dp))) {
        AtomFolder(tint, Modifier.align(Alignment.BottomEnd).offset(x = 21.dp, y = 26.dp)
            .size(112.dp).rotate(-9f), open = true)
        Column(Modifier.padding(start = 16.dp, end = 90.dp, top = 16.dp, bottom = 18.dp)) {
            Text("Atom files", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text("Your saved charts, sketches and replies.", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        IconButton(dismiss, Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Outlined.Close, "Dismiss introduction", Modifier.size(18.dp), tint = Palette.textSecondary)
        }
    }
}

@Composable
internal fun SavedFileThumbnail(text: String, tint: Color) {
    val graphic = remember(text) {
        if (text.contains("```")) replyBlocks(text).filterIsInstance<ReplyBlock.Graphic>().firstNotNullOfOrNull { it.visual }
        else null
    }
    val ink = if (Palette.isDark) lerp(tint, Color.White, .42f) else tint
    Box(Modifier.size(40.dp, 44.dp).clearAndSetSemantics {}
        .cardSurface(RoundedCornerShape(6.dp)).padding(4.dp)) {
        when (graphic) {
            is AtomChart -> AtomChartPlot(graphic, ink, graphic.initial, graphic.initial.toFloat(), Modifier.fillMaxSize())
            is AtomSketch -> Canvas(Modifier.fillMaxSize()) {
                val factor = minOf(size.width / SKETCH_WIDTH, size.height / SKETCH_HEIGHT)
                withTransform({ translate(0f, (size.height - SKETCH_HEIGHT * factor) / 2); scale(factor, factor, Offset.Zero) }) {
                    graphic.marks.forEach { mark ->
                        val p = mark.points
                        if (p.size >= 4) when (mark.kind) {
                            MarkKind.BOX -> drawRoundRect(ink, Offset(p[0], p[1]), Size(p[2], p[3]), CornerRadius(8f), style = Stroke(7f))
                            MarkKind.OVAL -> drawOval(ink, Offset(p[0], p[1]), Size(p[2], p[3]), style = Stroke(7f))
                            MarkKind.ARROW, MarkKind.LINE -> drawLine(ink, Offset(p[0], p[1]), Offset(p[2], p[3]), 7f)
                            MarkKind.TEXT -> Unit
                        }
                    }
                }
            }
            null -> Icon(Icons.Outlined.Description, null, Modifier.align(Alignment.Center).size(25.dp), tint = Palette.textSecondary)
        }
    }
}
