package dev.watchtracker.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.kyant.shapes.Capsule
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioAlertButton
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog

internal enum class AlertSlot { Confirm, Dismiss }

/** Buttons read this to take the shape of an alert action. */
internal val LocalAlertSlot = compositionLocalOf<AlertSlot?> { null }

/**
 * LiquidDroid's glass alert with the slots the app already uses. Its own alert takes plain
 * strings and button specs, which would drop the fields, pickers and disabled states here.
 */
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    // An alert keeps the theme even over a page that is always dark, since its text does too.
    GlassOn(Palette.surface) {
    GlasmioAlertDialog(
        onDismissRequest = onDismissRequest,
        title = "",
        modifier = modifier,
        buttons = emptyList(),
        properties = properties,
        titleContent = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                icon?.invoke()
                if (title != null) ProvideTextStyle(
                    MaterialTheme.typography.titleSmall.copy(color = LocalGlassColors.current.content), title,
                )
            }
        },
    ) {
        val ink = LocalGlassColors.current.content
        CompositionLocalProvider(LocalContentColor provides ink) {
            if (text != null) Box(
                Modifier.weight(1f, fill = false)
                    // The alert leaves room for its buttons below the title. Copy belongs closer to it.
                    .layout { measurable, constraints ->
                        val lift = 14.dp.roundToPx()
                        val body = measurable.measure(constraints)
                        layout(body.width, (body.height - lift).coerceAtLeast(0)) { body.place(0, -lift) }
                    }
                    .padding(start = 8.dp, end = 8.dp, bottom = 20.dp),
            ) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(color = ink.copy(alpha = .82f)), text)
            }
            AlertActions {
                Box(propagateMinConstraints = true) {
                    if (dismissButton != null) CompositionLocalProvider(LocalAlertSlot provides AlertSlot.Dismiss, dismissButton)
                }
                Box(propagateMinConstraints = true) {
                    CompositionLocalProvider(LocalAlertSlot provides AlertSlot.Confirm, confirmButton)
                }
            }
        }
    }
    }
}

/** Two short actions share a row. Longer ones stack, with the main action on top. */
@Composable
private fun AlertActions(content: @Composable () -> Unit) = Layout(content) { slots, constraints ->
    val gap = 8.dp.roundToPx()
    val width = constraints.maxWidth
    val shown = slots.filter { it.maxIntrinsicWidth(Constraints.Infinity) > 0 }
    val half = (width - gap) / 2
    val stacked = shown.size < 2 || shown.any { it.maxIntrinsicWidth(Constraints.Infinity) > half }
    val each = if (stacked) width else half
    val height = if (stacked || shown.isEmpty()) 0 else shown.maxOf { it.maxIntrinsicHeight(each) }
    val placed = (if (stacked) shown.asReversed() else shown)
        .map { it.measure(Constraints(minWidth = each, maxWidth = each, minHeight = height)) }
    val total = if (stacked) placed.sumOf { it.height } + gap * (placed.size - 1).coerceAtLeast(0) else placed.maxOf { it.height }
    layout(width, total) {
        var x = 0
        var y = 0
        placed.forEach {
            it.placeRelative(x, y)
            if (stacked) y += it.height + gap else x += it.width + gap
        }
    }
}

@Composable
internal fun AlertAction(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    destructive: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    val main = LocalAlertSlot.current == AlertSlot.Confirm && !destructive
    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, textAlign = TextAlign.Center)
    val label: @Composable RowScope.(Color) -> Unit = { ink ->
        CompositionLocalProvider(LocalContentColor provides if (enabled) ink else ink.copy(alpha = .5f), LocalAlertSlot provides null) {
            ProvideTextStyle(style) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content,
                )
            }
        }
    }
    if (!main) {
        GlasmioAlertButton(
            "", tapFeedback(onClick), modifier,
            role = if (destructive) GlasmioAlertButtonRole.Destructive else GlasmioAlertButtonRole.Cancel,
            enabled = enabled,
        ) { label(if (destructive) LocalGlassColors.current.destructive else LocalGlassColors.current.content) }
        return
    }
    // The library's default action is system blue. Use the app's own tint, as an iOS app would.
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(Capsule())
            .background(Palette.textPrimary.copy(alpha = if (enabled) 1f else .35f))
            .clickable(
                interactionSource = null, indication = FadeHighlight, enabled = enabled,
                role = Role.Button, onClick = tapFeedback(onClick),
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) { label(Palette.background) }
}
