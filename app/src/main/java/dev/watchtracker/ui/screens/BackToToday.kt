package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.theme.Palette

/** Sits in Home's header on any day but today, like the calendar's Today button. Nothing floats over the cards. */
@Composable
internal fun BackToToday(onToday: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    GlassCapsule(
        { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onToday() }, modifier,
        minHeight = 48.dp, padding = PaddingValues(horizontal = 16.dp), gap = 0.dp,
    ) {
        Text("Today", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Palette.accent, maxLines = 1)
    }
}
