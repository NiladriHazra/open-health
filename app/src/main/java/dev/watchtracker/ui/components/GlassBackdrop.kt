package dev.watchtracker.ui.components

import android.app.ActivityManager
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.liquiddroid.compose.GlassSettings
import dev.liquiddroid.compose.LiquidDroidApp
import dev.liquiddroid.liquid.GlassAppearance as LiquidAppearance
import dev.watchtracker.ui.liquid.LocalAppGlass
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.NavigationGlassMaterial
import io.github.neoruaa.glasmio.glass.glassBackdropSource
import io.github.neoruaa.glasmio.glass.navigationGlassBackground
import io.github.neoruaa.glasmio.glass.rememberCrossWindowBackdrop
import io.github.neoruaa.glasmio.glass.rememberNavigationInnerShadows
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition

internal class GlassBackdrop(val layer: LayerBackdrop)
internal val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }
internal val LocalPageBackdropOwned = compositionLocalOf { false }
internal val LocalPageBackdrop = compositionLocalOf<GlassBackdrop?> { null }

@Composable
internal fun AppGlassTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lowEffects = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true ||
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true ||
            runCatching {
                Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) != 0
            }.getOrDefault(false)
    }
    val reduced = lowEffects || !LocalView.current.isHardwareAccelerated || rememberReduceMotion()
    LiquidDroidApp(
        GlassSettings(
            appearance = if (Palette.isDark) LiquidAppearance.Dark else LiquidAppearance.Light,
            reducedTransparency = reduced,
        ),
    ) {
        // The app's own ink and type sit inside LiquidDroid's theme, so its controls wear them.
        GlasmioTheme(
            isDark = Palette.isDark,
            colorScheme = MaterialTheme.colorScheme,
            typography = MaterialTheme.typography,
            appearance = GlassAppearance(reduceTransparency = reduced),
        ) {
            // Inline controls sample the base. Separate modal windows sample the rendered page,
            // either captured here or delegated to the active page layer in MainActivity.
            GlasmioBackdropHost(sampledColor = Palette.background, modifier = Modifier.fillMaxSize()) { base ->
                val owned = LocalPageBackdropOwned.current
                val page = rememberGlassBackdrop(!reduced && !owned)
                CompositionLocalProvider(LocalBlurBackdrop provides (page?.layer ?: base), LocalAppGlass provides LocalGlassColors.current) {
                    Box(Modifier.fillMaxSize().recordGlassBackdrop(page)) { content() }
                }
            }
        }
    }
}

/** Ordinary Android dialogs have a separate Compose owner. Glasmio sheets map windows themselves. */
@Composable
internal fun GlassDialogContent(content: @Composable () -> Unit) {
    GlasmioBackdropProvider(rememberCrossWindowBackdrop(LocalBlurBackdrop.current), content)
}

@Composable
internal fun rememberGlassBackdrop(enabled: Boolean): GlassBackdrop? {
    if (!enabled || !LocalGlassAppearance.current.usesBackdrop) return null
    val layer = rememberLayerBackdrop()
    return remember(layer) { GlassBackdrop(layer) }
}

@Composable
internal fun ProvideBlurBackdrop(source: GlassBackdrop?, content: @Composable () -> Unit) {
    val fallback = LocalBlurBackdrop.current
    CompositionLocalProvider(LocalBlurBackdrop provides (source?.layer ?: fallback), content = content)
}

/** Reuse one display list for the visible content and its capture. No CPU bitmap readback. */
internal fun Modifier.recordGlassBackdrop(source: GlassBackdrop?): Modifier =
    if (source == null) this else glassBackdropSource(source.layer).trackBackdropPosition(source.layer)

/** Cover transparent list gutters as well as content when the dock samples the page. */
@Composable
internal fun Modifier.dockSource(source: GlassBackdrop?): Modifier =
    if (source == null) this else fillMaxSize().recordGlassBackdrop(source).background(Palette.background)

/** Only the pixels under the controls need blur. Keep text and icons at native resolution. */
@Composable
internal fun Modifier.dockGlass(shape: CornerBasedShape, fill: Color): Modifier {
    val source = LocalGlassBackdrop.current
    val appearance = LocalGlassAppearance.current
    if (source == null || !appearance.usesBackdrop) return clip(shape).background(fill).hairline(shape)
    val dark = Palette.isDark
    val tint = remember(fill, dark) {
        Brush.verticalGradient(listOf(
            fill.copy(alpha = if (dark) .91f else .89f),
            fill.copy(alpha = if (dark) .85f else .81f),
        ))
    }
    val refract = appearance.usesRefraction
    return drawBackdrop(
        backdrop = source.layer,
        shape = { shape },
        samplingScale = { _, _ -> .5f },
        effects = {
            blur(14.dp.toPx())
            if (refract) lens(5.dp.toPx(), 1.5.dp.toPx())
        },
        shadow = null,
        highlight = null,
        onDrawSurface = { drawRect(tint) },
    ).clip(shape).hairline(shape, .7f)
}

/** Composer and preview sample independent siblings. Content stays outside the effect. */
@Composable
internal fun Modifier.frostedGlass(shape: CornerBasedShape, fill: Color): Modifier {
    val source = LocalGlassBackdrop.current
    val appearance = LocalGlassAppearance.current
    if (source == null || !appearance.usesBackdrop) return clip(shape).background(fill).hairline(shape)
    val shadows = rememberNavigationInnerShadows(enabled = true, renderScale = .5f)
    return navigationGlassBackground(
        backdrop = source.layer,
        shape = { shape },
        containerColor = fill,
        navigationMaterial = true,
        innerShadows = shadows,
        isDark = Palette.isDark,
        appearance = appearance,
        material = NavigationGlassMaterial.RegularSmall,
        overlayColor = fill.copy(alpha = .12f),
        // The calling control already owns its shadow.
        shadowAlpha = 0f,
    ).clip(shape)
}
