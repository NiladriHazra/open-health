@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.GlassOn
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.emptyBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioSheetState
import io.github.neoruaa.glasmio.ui.GlasmioSheetValue
import io.github.neoruaa.glasmio.ui.rememberGlasmioSheetState
import kotlinx.coroutines.launch

/** Share the app's existing save guards with the native sheet state. Only pure predicates belong
 * here, since Glasmio checks if dismissal is allowed when a drag starts. */
@Composable
internal fun rememberOpenHealthSheetState(
    skipPartiallyExpanded: Boolean = false,
    confirmValueChange: (SheetValue) -> Boolean = { true },
): GlasmioSheetState = rememberGlasmioSheetState(
    skipPartiallyExpanded = skipPartiallyExpanded, dragEnabled = true, showsGrabber = false) { target ->
    confirmValueChange(when (target) {
        GlasmioSheetValue.Hidden -> SheetValue.Hidden
        GlasmioSheetValue.Medium -> SheetValue.PartiallyExpanded
        GlasmioSheetValue.Large -> SheetValue.Expanded
    })
}

/** iOS draws a 36 by 5 point grabber, five points from the top. Tapping it closes a sheet with one height
 * and moves one with two heights between them. */
@Composable
private fun Grabber(state: GlasmioSheetState, color: Color, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    Box(modifier.size(76.dp, 20.dp).clickable(interactionSource = null, indication = null, role = Role.Button) {
        scope.launch {
            when {
                !state.hasMediumDetent -> state.hide()
                state.currentValue == GlasmioSheetValue.Large -> state.partialExpand()
                else -> state.expand()
            }
        }
    }.semantics { contentDescription = "Sheet grabber" }.drawBehind {
        val bar = Size(36.dp.toPx(), 5.dp.toPx())
        drawRoundRect(color, Offset((size.width - bar.width) / 2f, 5.dp.toPx()), bar, CornerRadius(bar.height / 2f))
    })
}

/** Glasmio owns dragging, nested scrolling, IME and system insets. Pass the existing
 * ColumnScope through so weighted bodies keep their footer visible and short menus fit. With [underGrabber] the content
 * starts at the very top, so a header picture fills the rounded corners behind the grabber. */
@Composable
internal fun OpenHealthBottomSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color,
    sheetState: GlasmioSheetState = rememberOpenHealthSheetState(),
    contentColor: Color = contentColorFor(containerColor),
    backgroundBrush: Brush? = null,
    underGrabber: Boolean = false,
    /** A long list runs to the very bottom and pads its own last row past the home bar. */
    toBottomEdge: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = containerColor == Palette.background || containerColor == Palette.surface
    val usesBackdrop = LocalGlassAppearance.current.usesBackdrop
    val opaque = backgroundBrush != null || (!base && containerColor.alpha >= 1f)
    val outerBlur = LocalBlurBackdrop.current
    CompositionLocalProvider(LocalBlurBackdrop provides if (opaque) emptyBackdrop() else outerBlur) {
        GlasmioBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            skipPartiallyExpanded = sheetState.skipPartiallyExpanded,
            fitContent = sheetState.skipPartiallyExpanded,
            title = "Bottom sheet",
            contentNavigationBarInsets = { if (toBottomEdge) WindowInsets(0) else WindowInsets.navigationBars },
            // A bar of no height puts the content behind the grabber instead of below it.
            topBar = if (!underGrabber) null else ({
                Box(Modifier.fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Bottom, unbounded = true), Alignment.TopCenter) {
                    Grabber(sheetState, Color.White.copy(alpha = .62f), Modifier)
                }
            }),
            // Preserve custom palettes such as the dark sleep screens, even in a light app theme.
            contentBackground = {
                when {
                    backgroundBrush != null -> Box(Modifier.matchParentSize().background(backgroundBrush))
                    // The blurred page shows through at the sheet's edge. Under the content it is held back,
                    // or bright artwork behind smears around the labels and buttons.
                    base && usesBackdrop ->
                        Box(Modifier.matchParentSize().background(containerColor.copy(alpha = if (Palette.isDark) .9f else .82f)))
                    base -> {}
                    else -> Box(Modifier.matchParentSize().background(containerColor))
                }
                if (!underGrabber) Grabber(sheetState, contentColor.copy(alpha = .28f), Modifier.align(Alignment.TopCenter))
            },
        ) {
            val sheet = this
            GlassOn(containerColor) {
                CompositionLocalProvider(
                    LocalContentColor provides contentColor,
                    LocalBlurBackdrop provides outerBlur,
                ) { sheet.content() }
            }
        }
    }
}
