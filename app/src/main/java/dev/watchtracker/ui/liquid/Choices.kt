package dev.watchtracker.ui.liquid

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.LiquidSlider
import dev.liquiddroid.compose.LiquidSwitch
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioSliderTrackConfiguration

private fun contrast(tint: Color) = if (tint.luminance() > .5f) Color(0xFF0B0D12) else Color.White

/** A glass filter. The chosen one becomes the prominent capsule. */
@Composable
internal fun FilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    tint: Color = Color.Unspecified,
) = GlassCapsule(
    onClick,
    modifier.minimumInteractiveComponentSize().semantics { this.selected = selected },
    enabled,
    tint = if (selected) tint.takeOrElse { glassInk } else null,
    ink = if (!selected) glassInk else if (tint.isSpecified) contrast(tint) else glassGround,
    minHeight = 38.dp,
    padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    gap = 6.dp,
) {
    leadingIcon?.invoke()
    label()
    trailingIcon?.invoke()
}

/** The round iOS selection mark. A null callback leaves the surrounding row in charge. */
@Composable
internal fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) = SelectionMark(
    checked,
    if (onCheckedChange == null) modifier else modifier.minimumInteractiveComponentSize().toggleable(
        checked, interactionSource = null, indication = FadeHighlight, enabled = enabled, role = Role.Checkbox,
        onValueChange = { onCheckedChange(it) },
    ),
    enabled, tint,
)

@Composable
internal fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) = SelectionMark(
    selected,
    if (onClick == null) modifier else modifier.minimumInteractiveComponentSize().selectable(
        selected, interactionSource = null, indication = FadeHighlight, enabled = enabled, role = Role.RadioButton,
        onClick = tapFeedback(onClick),
    ),
    enabled, tint,
)

@Composable
private fun SelectionMark(on: Boolean, modifier: Modifier, enabled: Boolean, tint: Color) {
    val fill by animateColorAsState(if (on) tint.takeOrElse { Palette.textPrimary } else Color.Transparent, tween(160), label = "Mark")
    val check by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "Check")
    val ring = Palette.textMuted.copy(alpha = .7f)
    // A tinted fill keeps a white check. The app's own ink flips with the theme.
    val ink = if (tint == Color.Unspecified || tint == Palette.textPrimary) Palette.background else Color.White
    val path = remember { Path() }
    Canvas(modifier.alpha(if (enabled) 1f else .4f).size(24.dp)) {
        val radius = 11.dp.toPx()
        if (check < 1f) drawCircle(ring, radius - .75.dp.toPx(), style = Stroke(1.5.dp.toPx()), alpha = 1f - check)
        drawCircle(fill, radius)
        if (check > 0f) {
            val u = size.minDimension / 24f
            path.rewind()
            path.moveTo(7.4f * u, 12.4f * u)
            path.lineTo(10.7f * u, 15.7f * u)
            path.lineTo(16.6f * u, 8.8f * u)
            drawPath(path, ink, alpha = check, style = Stroke(2.1f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A null callback shows the state and leaves the tap to the surrounding row. */
@Composable
internal fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (onCheckedChange != null) {
        LiquidSwitch(checked, onCheckedChange, modifier, enabled)
        return
    }
    Box(modifier) {
        LiquidSwitch(checked, {}, Modifier.clearAndSetSemantics { }, enabled)
        // Sits over the switch and consumes nothing, so the row underneath the finger gets the tap.
        Box(Modifier.matchParentSize().pointerInput(Unit) { })
    }
}

/** [steps] follows Compose and counts only the interior stops. LiquidDroid also counts the ends. */
@Composable
internal fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    tint: Color = Color.Unspecified,
) {
    val track = remember(steps) { if (steps > 0) GlasmioSliderTrackConfiguration(numberOfTicks = steps + 2) else null }
    val colors = LocalGlassColors.current
    CompositionLocalProvider(LocalGlassColors provides colors.copy(accent = tint.takeOrElse { Palette.accent })) {
        LiquidSlider(
            value = value, onValueChange = onValueChange, modifier = modifier.fillMaxWidth(), valueRange = valueRange,
            track = track, enabled = enabled, onValueChangeFinished = onValueChangeFinished,
        )
    }
}
