package dev.watchtracker.ui.liquid

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.ui.GlasmioActivityIndicator
import io.github.neoruaa.glasmio.ui.GlasmioProgressView

/** The iOS spinner. Size it with the modifier. */
@Composable
internal fun ActivityIndicator(modifier: Modifier = Modifier, color: Color = LocalContentColor.current) =
    GlasmioActivityIndicator(modifier, color)

@Composable
internal fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = Palette.accent,
    trackColor: Color = Palette.track,
) {
    val value = progress()
    GlasmioProgressView(if (value.isFinite()) value else 0f, modifier, progressTintColor = color, trackTintColor = trackColor)
}
