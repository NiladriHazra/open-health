package dev.watchtracker.ui.components

import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import dev.watchtracker.ui.liquid.Slider
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.ui.GlasmioPickerComponent
import io.github.neoruaa.glasmio.ui.GlasmioPickerView
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

@Composable
internal fun PlatformRubberSegment(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, height: Dp,
) {
    GlassSegments(options, selected, onSelect, modifier.fillMaxWidth(), height)
}

@Composable
internal fun PlatformSegmented(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, ground: Color,
) {
    if (options.isEmpty()) return
    // Compact selectors often share a row with a title or a second selector. The lens
    // uses equal slots and needs a bounded width even inside a horizontal scroller.
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val width = remember(options, measurer, style, density) {
        val longest = options.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
        with(density) { maxOf(42.dp, longest.toDp() + 22.dp) * options.size }
    }
    GlassSegments(options, selected, onSelect, modifier.width(width), 36.dp, ground)
}

@Composable
private fun GlassSegments(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier, height: Dp,
    /** What the control sits on. The glass has to show this through it, not the page behind the card. */
    ground: Color = Color.Unspecified,
) {
    if (options.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val under = rememberCanvasBackdrop(ground.takeOrElse { Palette.background })
    GlasmioSegmentedControl(
        items = remember(options) { options.mapIndexed { i, title -> i to title } },
        selected = selected, onSelected = { next ->
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(next)
        }, modifier = modifier, backdrop = if (ground.isSpecified) under else emptyBackdrop(), height = height, deferSelection = true,
    ) { index, active ->
        BasicText(
            options[index], Modifier.padding(horizontal = 4.dp), maxLines = 1,
            style = MaterialTheme.typography.labelLarge.copy(
                color = LocalContentColor.current, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                lineHeight = TextUnit.Unspecified,
            ),
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = if (height > 36.dp) 14.sp else 13.sp),
        )
    }
}

@Composable
internal fun PlatformSquishSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier, color: Color) {
    if (color == Palette.good) {
        val feel = LocalHapticFeedback.current
        GlasmioSwitch(checked, { next ->
            feel.performHapticFeedback(if (next) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(next)
        }, modifier, backdrop = rememberCanvasBackdrop(Palette.surface))
        return
    }
    val haptics = LocalHapticFeedback.current
    GlasmioSwitch(
        checked = checked, onCheckedChange = { next ->
            haptics.performHapticFeedback(if (next) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(next)
        }, modifier = modifier, onTintColor = color, backdrop = rememberCanvasBackdrop(Palette.surface),
    )
}

@Composable
internal fun PlatformGlassSlider(
    value: Float, onValueChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>,
    modifier: Modifier, steps: Int, onValueChangeFinished: (() -> Unit)?,
) = Slider(value, onValueChange, modifier, valueRange = range, steps = steps, onValueChangeFinished = onValueChangeFinished)

/** Keep a column's accessible label and selection callback together when optional wheels change. */
internal class WheelColumn(
    items: List<String>, selected: Int, label: String, weight: Float = 1f, val onSelect: (Int) -> Unit,
) {
    val component = GlasmioPickerComponent(items, selected, label, weight)
}

/** Glasmio owns the single selection stripe and each column's gestures, focus and semantics. */
@Composable
internal fun WheelPicker(columns: List<WheelColumn>, itemHeight: Dp, compact: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val components = columns.map { it.component }
        // Budget once for the whole group so adjacent values never resize while scrolling.
        val unitWidth = maxWidth / components.sumOf { it.weight.toDouble() }.toFloat()
        val sizeLimit = with(LocalDensity.current) { (unitWidth / if (compact) 2.2f else 2.8f).toSp().value }
        val style = MaterialTheme.typography.titleLarge.copy(
            fontSize = minOf(if (compact) 21f else 24f, sizeLimit).sp, fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum", lineHeight = TextUnit.Unspecified, color = Palette.textPrimary,
        )
        GlasmioPickerView(
            components = components,
            onSelectedRowChange = { column, row -> columns[column].onSelect(row) },
            modifier = Modifier.fillMaxWidth(), rowHeight = itemHeight, visibleRowCount = 3,
        ) { _, _, item ->
            BasicText(item, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}
