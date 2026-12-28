package dev.watchtracker.ui.liquid

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioMenuSeparator

private val MenuWidth = 250.dp
private val MenuPadding = 20.dp
private val LocalMenuLayer = compositionLocalOf<Backdrop?> { null }

/**
 * LiquidDroid's glass menu, anchored to the box it is placed in. The library sizes its panel
 * from a row count, so rows are measured out of sight first and a menu can hold anything.
 */
@Composable
internal fun GlassMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var alive by remember { mutableStateOf(false) }
    if (expanded && !alive) alive = true
    if (!alive) return

    var anchor by remember { mutableStateOf<Rect?>(null) }
    var height by remember { mutableStateOf<Dp?>(null) }
    val density = LocalDensity.current
    Layout(
        content = {
            Column(Modifier.width(MenuWidth).onSizeChanged { height = with(density) { it.height.toDp() } }, content = content)
        },
        modifier = Modifier.onGloballyPositioned { val box = it.parentLayoutCoordinates ?: return@onGloballyPositioned
            // Unclipped, so a menu opened while its sheet is still rising follows the button.
            anchor = Rect(box.positionInWindow(), box.size.toSize()) },
    ) { rows, _ ->
        // Measured, never placed, so this copy is neither drawn nor read aloud.
        rows.forEach { it.measure(androidx.compose.ui.unit.Constraints()) }
        layout(0, 0) {}
    }
    val bounds = anchor ?: return
    val rows = height ?: return
    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = { if (!it) onDismissRequest() },
        itemCount = 1,
        externalAnchorBounds = bounds,
        menuWidth = MenuWidth,
        heightOverride = rows + MenuPadding,
        morphFromAnchor = false,
        anchorEnabled = false,
        onClosed = { alive = false },
        anchor = {},
    ) { layer, _ ->
        CompositionLocalProvider(LocalMenuLayer provides layer) {
            val scroll = rememberScrollState()
            Column(Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0), content = content)
        }
    }
}

/** Pass [selected] for every row of a choice so the labels line up beside the checkmark. */
@Composable
internal fun GlassMenuItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = Color.Unspecified,
    subtitle: String? = null,
    selected: Boolean? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = LocalGlassColors.current
    GlasmioMenuItem(
        title = title,
        onClick = tapFeedback(onClick),
        checked = selected,
        modifier = modifier,
        subtitle = subtitle,
        destructive = destructive,
        enabled = enabled,
        backdrop = LocalMenuLayer.current ?: LocalGlassBackdrop.current,
        icon = icon?.let {
            { Icon(it, null, Modifier.size(21.dp), tint = iconTint.takeOrElse { if (destructive) colors.destructive else colors.content }) }
        },
    )
}

@Composable
internal fun GlassMenuSeparator() = GlasmioMenuSeparator()
