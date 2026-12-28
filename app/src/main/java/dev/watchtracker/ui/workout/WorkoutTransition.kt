package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun WorkoutTransition(saving: Boolean, completedSets: Int? = null, savedOnPhone: Boolean = false) {
    val tint = if (savedOnPhone) Palette.good else if (saving) Palette.critical else Palette.accent
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Palette.background, .55f to Palette.background, 1f to tint.copy(alpha = .1f),
    )).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        if (!saving) {
            repeat(3) { index ->
                Row(Modifier.padding(bottom = 6.dp).width(if (index == 1) 182.dp else 166.dp)
                    .background(Palette.surface.copy(alpha = if (index == 1) 1f else .54f), RoundedCornerShape(13.dp))
                    .padding(9.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(23.dp).background(Palette.track, RoundedCornerShape(6.dp)))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.width(82.dp).height(6.dp).background(Palette.divider, RoundedCornerShape(50)))
                        Box(Modifier.width(45.dp).height(5.dp).background(Palette.track, RoundedCornerShape(50)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (savedOnPhone) Icon(Icons.Outlined.CheckCircle, null, Modifier.size(36.dp), tint = Palette.good)
        else ActivityIndicator(Modifier.size(24.dp), color = Palette.textSecondary)
        Spacer(Modifier.height(18.dp))
        Text(if (savedOnPhone) "Saved on this phone" else if (saving) "Ending workout" else "Generating template",
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        StatusText(when {
            savedOnPhone -> "Checking watch confirmation…"
            !saving -> "Matching exercises to your setup."
            completedSets == 1 -> "Saving 1 completed set on this phone."
            completedSets != null && completedSets > 1 -> "Saving $completedSets completed sets on this phone."
            else -> "Saving completed sets on this phone."
        }, style = MaterialTheme.typography.bodyMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            color = Palette.textSecondary)
    }
}
