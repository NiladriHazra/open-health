package dev.watchtracker.ui.workout

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette

// The list extends just under the first control. Only the list fades, never the action labels.
internal val WorkoutActionOverlap = 20.dp

@Composable
internal fun Modifier.workoutListEdge(state: LazyListState): Modifier =
    workoutScrollEdge { state.canScrollForward }

@Composable
internal fun Modifier.workoutListEdge(state: ScrollState): Modifier =
    workoutScrollEdge { state.canScrollForward }

@Composable
private fun Modifier.workoutScrollEdge(canScrollForward: () -> Boolean): Modifier {
    val background = Palette.background
    return drawWithCache {
        val depth = minOf(68.dp.toPx(), size.height * .32f)
        val y = size.height - depth
        val edge = Brush.verticalGradient(
            0f to background.copy(alpha = 0f), .36f to background.copy(alpha = .24f),
            .72f to background.copy(alpha = .9f), .95f to background, startY = y, endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            if (depth > 0 && canScrollForward()) {
                drawRect(edge, topLeft = Offset(0f, y), size = Size(size.width, depth))
            }
        }
    }
}

@Composable
internal fun RecapLinks(
    templateLabel: String,
    onTemplate: (() -> Unit)?,
    onView: () -> Unit,
) {
    val style = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val view = "View activity"
    val first = with(density) { measurer.measure(templateLabel, style).size.width.toDp() } + 14.dp
    val second = with(density) { measurer.measure(view, style).size.width.toDp() } + 14.dp
    @Composable
    fun Action(label: String, click: (() -> Unit)?, modifier: Modifier) {
        val target = if (click == null) modifier else modifier.clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = click).pressSquish()
        Box(target.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(label, style = style, textAlign = TextAlign.Center,
                color = if (click == null) Palette.textSecondary else Palette.textPrimary)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (first + second + 9.dp <= maxWidth) {
            val width = ((maxWidth - 8.dp) / 2).coerceIn(first, maxWidth - second - 8.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(templateLabel, onTemplate, Modifier.width(width))
                Action(view, onView, Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                Action(templateLabel, onTemplate, Modifier.fillMaxWidth())
                Action(view, onView, Modifier.fillMaxWidth())
            }
        }
    }
}
