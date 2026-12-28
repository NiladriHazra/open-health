package dev.watchtracker.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

/**
 * Android can briefly measure a dialog at 0 × 0 while switching activities.
 * Do not subcompose the detents until the dialog has a real viewport. This
 * also preserves the previous drag anchors across a transient empty frame.
 * Applied to the Glasmio window in app/build.gradle.kts.
 */
internal fun guardSheetWindow(modifier: Modifier): Modifier = modifier.layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight ||
        constraints.maxWidth == 0 || constraints.maxHeight == 0
    ) {
        layout(constraints.minWidth, constraints.minHeight) {}
    } else {
        val child = measurable.measure(constraints)
        layout(child.width, child.height) { child.place(0, 0) }
    }
}
