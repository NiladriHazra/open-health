package dev.watchtracker.ui.workout

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

/** Replay only the bottom strip through a GPU blur. Controls render separately and stay sharp. */
@Composable
internal fun Modifier.workoutBackdrop(): Modifier {
    val base = Palette.background
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return drawWithCache {
        val wash = Brush.verticalGradient(listOf(Color.Transparent, base.copy(alpha = .92f)),
            startY = size.height - 134.dp.toPx(), endY = size.height)
        onDrawWithContent { drawContent(); drawRect(wash) }
    }
    val content = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    return drawWithCache {
        val strip = IntSize(size.width.toInt(), minOf(size.height.toInt(), 152.dp.roundToPx()))
        val top = size.height - strip.height
        val radius = 9.dp.toPx()
        frost.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        val fade = Brush.verticalGradient(0f to Color.Transparent, .52f to Color.Black, 1f to Color.Black)
        val tint = base.copy(alpha = .38f)
        onDrawWithContent {
            if (strip.width <= 0 || strip.height <= 0) return@onDrawWithContent
            content.record { this@onDrawWithContent.drawContent() }
            drawLayer(content)
            frost.record(size = strip) {
                translate(top = -top) { drawLayer(content) }
                drawRect(tint)
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
            translate(top = top) { drawLayer(frost) }
        }
    }
}
