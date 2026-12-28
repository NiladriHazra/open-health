package dev.watchtracker.ui.liquid

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.liquiddroid.compose.LiquidIconButton
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import com.kyant.shapes.Capsule

private val LargePadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)
private val SmallPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
private val PlainPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)

/** Ink and ground of the glass around it. On most screens these are the app's own text and page colors. */
internal val glassInk: Color @Composable @ReadOnlyComposable get() = LocalGlassColors.current.content
internal val glassGround: Color @Composable @ReadOnlyComposable
    get() = if (LocalGlassColors.current.isDark) Color(0xFF0F0F0F) else Color(0xFFF7F7FC)

/** The theme's own glass, so a light sheet opened from a dark page can return to it. */
internal val LocalAppGlass = staticCompositionLocalOf<GlassColors?> { null }

/** Matches glass and its ink to the [ground] below it. Sleep, cameras and photos stay dark in a light theme. */
@Composable
internal fun GlassOn(ground: Color, content: @Composable () -> Unit) {
    val dark = ground.luminance() < .2f
    if (dark == LocalGlassColors.current.isDark) return content()
    val colors = if (dark) remember { defaultGlassColors(true) }
        else LocalAppGlass.current?.takeIf { !it.isDark } ?: remember { defaultGlassColors(false) }
    CompositionLocalProvider(
        LocalGlassColors provides colors,
        LocalGlassBackdrop provides rememberCanvasBackdrop(ground),
        LocalContentColor provides colors.content,
        content = content,
    )
}

@Composable
internal fun DarkGlass(ground: Color = Color(0xFF111114), content: @Composable () -> Unit) = GlassOn(ground, content)

/**
 * The one glass capsule behind every labelled button. A [tint] makes it the prominent action.
 * LiquidButton has a fixed height, so this goes straight to its surface and lets labels grow
 * with the reader's text size.
 */
@Composable
internal fun GlassCapsule(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    ink: Color = if (tint != null) glassGround else glassInk,
    shape: Shape = Capsule(),
    minHeight: Dp = 44.dp,
    padding: PaddingValues = LargePadding,
    gap: Dp = 8.dp,
    /** Working on it: ignores taps but keeps its color, so the button doesn't flash to its disabled look. */
    busy: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = LocalGlassColors.current
    val lit = enabled || busy
    // A faint tint asks for a colored label on clear glass, not a filled button.
    val fill = tint?.takeIf { lit && it.alpha > .5f }
    val label = if (lit) ink else colors.content.copy(alpha = .42f)
    CompositionLocalProvider(
        LocalGlassColors provides if (fill != null) colors.copy(prominentContainer = fill) else colors,
    ) {
        GlassSurface(
            modifier = modifier.heightIn(min = minHeight).then(if (busy) Modifier.semantics { disabled() } else Modifier),
            shape = shape,
            emphasis = if (fill != null) GlassEmphasis.Prominent else GlassEmphasis.Regular,
            enabled = lit,
            onClick = if (busy) ({}) else tapFeedback(onClick),
        ) {
            CompositionLocalProvider(LocalContentColor provides label) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, textAlign = TextAlign.Center)) {
                    Row(
                        Modifier.padding(padding),
                        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        content = content,
                    )
                }
            }
        }
    }
}

/** The main action on a screen. */
@Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = glassInk,
    ink: Color = glassGround,
    contentPadding: PaddingValues = LargePadding,
    destructive: Boolean = false,
    busy: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalAlertSlot.current != null) AlertAction(onClick, modifier, enabled, destructive, content)
    else GlassCapsule(onClick, modifier, enabled, tint = tint, ink = ink, padding = contentPadding, gap = 0.dp, busy = busy, content = content)
}

/** A clear glass action, beside [Button] or on its own. */
@Composable
internal fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color = glassInk,
    contentPadding: PaddingValues = LargePadding,
    content: @Composable RowScope.() -> Unit,
) = GlassCapsule(onClick, modifier, enabled, ink = ink, padding = contentPadding, gap = 0.dp, content = content)

/** A button on a row of its own: it hugs its label in the middle instead of stretching across the screen. */
internal fun Modifier.ownRow(): Modifier = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(min = 160.dp)

/** A compact glass action for toolbars, sheet headers and standalone choices. */
@Composable
internal fun GlassTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color = Color.Unspecified,
    contentPadding: PaddingValues = SmallPadding,
    prominent: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = GlassCapsule(
    onClick, modifier, enabled, tint = if (prominent) glassInk else null,
    ink = ink.takeOrElse { if (prominent) glassGround else glassInk },
    minHeight = 38.dp, padding = contentPadding, gap = 0.dp, content = content,
)

/** Borderless text inside content. In an alert it becomes one of the alert's own actions. */
@Composable
internal fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ink: Color = Color.Unspecified,
    contentPadding: PaddingValues = PlainPadding,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalAlertSlot.current != null) {
        AlertAction(onClick, modifier, enabled, destructive, content)
        return
    }
    val color = when {
        !enabled -> Palette.textMuted
        destructive -> Palette.critical
        else -> ink.takeOrElse { LocalGlassColors.current.content }
    }
    CompositionLocalProvider(LocalContentColor provides color) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(textAlign = TextAlign.Center)) {
            Row(
                modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = null, indication = FadeHighlight, enabled = enabled,
                        role = Role.Button, onClick = tapFeedback(onClick),
                    )
                    .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
                    .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/** A borderless icon inside a row or card. */
@Composable
internal fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val ink = if (enabled) LocalContentColor.current else Palette.textMuted
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clickable(
                interactionSource = null, indication = FadeHighlight, enabled = enabled,
                role = Role.Button, onClick = tapFeedback(onClick),
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink, content = content)
    }
}

/** The round glass control used by every header, sheet bar and floating action. */
@Composable
internal fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    size: Dp = 44.dp,
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassColors.current
    val filled = prominent && enabled
    CompositionLocalProvider(
        LocalGlassColors provides if (filled) glass.copy(prominentContainer = glass.content) else glass,
    ) {
        LiquidIconButton(
            onClick = onClick, modifier = modifier.minimumInteractiveComponentSize(),
            enabled = enabled, prominent = prominent, size = size,
        ) {
            val ink = when {
                !enabled -> glass.content.copy(alpha = .42f)
                filled -> glassGround
                else -> glass.content
            }
            CompositionLocalProvider(LocalContentColor provides ink, content = content)
        }
    }
}
