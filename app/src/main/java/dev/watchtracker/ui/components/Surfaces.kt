package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

/** The one card corner in the app. */
val CardShape = RoundedCornerShape(18.dp)
internal val TileShape = RoundedCornerShape(13.dp)
private val TrayShape = RoundedCornerShape(21.dp)

/**
 * A plain card that sits on the page: a wide, faint shadow, a crisp lower edge and a flat fill.
 * The lower edge is what makes it read as an object rather than a white rectangle.
 */
fun Modifier.cardSurface(shape: Shape = CardShape, elevation: Dp = 12.dp): Modifier = this
    .shadow(elevation, shape, clip = false, ambientColor = Color(0xFF1B1E3C).copy(alpha = .10f), spotColor = Color(0xFF1B1E3C).copy(alpha = .15f))
    .lowerEdge(shape)
    .clip(shape)
    .background(Palette.surface)
    .rim(shape)

/** A recessed tray that holds raised [tile]s, for readings that belong together. */
@Composable
internal fun Tray(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth()
        .shadow(4.dp, TrayShape, clip = false, ambientColor = Color(0xFF1B1E3C).copy(alpha = .04f), spotColor = Color(0xFF1B1E3C).copy(alpha = .07f))
        .clip(TrayShape)
        .background(if (Palette.isDark) Color(0xFF151517) else Color(0xFFF3F3F5))
        .drawWithCache {
            val px = 1.5.dp.toPx()
            val outline = TrayShape.createOutline(Size(size.width - px, size.height - px), layoutDirection, this)
            val rim = if (Palette.isDark) Color.White.copy(alpha = .06f) else Color.White
            onDrawWithContent {
                drawContent()
                translate(px / 2, px / 2) { drawOutline(outline, rim, style = Stroke(px)) }
            }
        }
        .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
)

/** A raised tile inside a [Tray]. */
internal fun Modifier.tile(shape: Shape = TileShape): Modifier = cardSurface(shape, 4.dp)

/** The card's thickness: a solid 2 dp wall below it that wraps faintly up both sides, over a hairline all round. */
private fun Modifier.lowerEdge(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val dark = Palette.isDark
    val wall = if (dark) Color(0xFF060607) else Color(0xFFE1E2E6)
    val side = if (dark) Color.White.copy(alpha = .05f) else Color(0xFFECEDF0)
    val px = .75.dp.toPx()
    onDrawBehind {
        drawOutline(outline, side, style = Stroke(px * 2))
        translate(0f, 1.dp.toPx()) { drawOutline(outline, side, style = Stroke(px * 2)) }
        translate(0f, 2.dp.toPx()) { drawOutline(outline, wall) }
    }
}

/** Light cards need no outline; on black a faint even rim keeps the edge readable. */
private fun Modifier.rim(shape: Shape): Modifier = drawWithCache {
    val px = 1.dp.toPx()
    val outline = shape.createOutline(Size(size.width - px, size.height - px), layoutDirection, this)
    val dark = Palette.isDark
    onDrawWithContent {
        drawContent()
        // White on white in light mode: it keeps the lip of the card clean where a chart runs to the edge.
        translate(px / 2, px / 2) { drawOutline(outline, if (dark) Color.White.copy(alpha = .08f) else Color.White, style = Stroke(px)) }
    }
}

/** The quiet arrow at the end of every card that opens something. */
@Composable
internal fun CardArrow(modifier: Modifier = Modifier) =
    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, modifier.size(17.dp), tint = Palette.textMuted)
