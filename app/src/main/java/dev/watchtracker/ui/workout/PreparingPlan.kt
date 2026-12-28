package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.TrainingSplit
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

/**
 * Shown the moment a split is tapped, while Atom writes the plan: what it's doing step by step,
 * and the outline of the session filling in underneath, so the wait reads as work, not a spinner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PreparingPlanSheet(request: String, recovery: Int?, onHide: () -> Unit, onCancel: () -> Unit) {
    val split = TrainingSplit.entries.firstOrNull { it.ask == request }
    val steps = listOf(
        if (recovery != null) "Reading your recovery ($recovery%)" else "Reading your recovery",
        "Checking what you trained this week",
        "Picking exercises for ${split?.label?.lowercase() ?: "your session"}",
        "Setting sets, reps and rest",
    )
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        // Timed to the usual few seconds Atom takes; the last step waits for the real plan.
        for (wait in listOf(700L, 1400L, 2200L)) { delay(wait); step++ }
    }
    OpenHealthBottomSheet(onDismissRequest = onHide, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Atom(size = 40.dp, color = AtomColor.SKY, expression = AtomExpression.THINKING, motion = AtomMotion.TYPING, appear = false)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Preparing your plan",
                        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp, letterSpacing = (-0.4).sp),
                        color = Palette.textPrimary,
                    )
                    Text(split?.label ?: request.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                steps.forEachIndexed { i, label -> StepRow(label, done = i < step, active = i == step) }
            }
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { i -> SkeletonRow(i, visible = step >= 2) }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Keeps going if you close this",
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = Palette.textSecondary,
                maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Stop writing",
                Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onCancel).padding(horizontal = 18.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelLarge,
                color = Palette.textSecondary,
            )
        }
    }
}

@Composable
private fun StepRow(label: String, done: Boolean, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = when { done -> 2; active -> 1; else -> 0 },
                transitionSpec = { (scaleIn(initialScale = 0.4f) + fadeIn()) togetherWith fadeOut() },
                label = "step",
            ) { s ->
                when (s) {
                    2 -> Box(Modifier.size(22.dp).clip(CircleShape).background(Palette.good), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = Palette.background)
                    }
                    1 -> ActivityIndicator(Modifier.size(18.dp), color = Palette.textPrimary)
                    else -> Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.track))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (done || active) Palette.textPrimary else Palette.textMuted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** A placeholder exercise row with a soft shimmer, faded in once Atom is picking exercises. */
@Composable
private fun SkeletonRow(index: Int, visible: Boolean) {
    val pulse by rememberInfiniteTransition(label = "sk").animateFloat(
        0.45f, 1f, infiniteRepeatable(tween(900, delayMillis = index * 120), RepeatMode.Reverse), label = "skA",
    )
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = if (visible) pulse else 0.25f }.clip(shape).background(Palette.surface).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(Palette.surfaceHigh))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Box(Modifier.fillMaxWidth(0.55f - index * 0.06f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(Palette.surfaceHigh))
            Spacer(Modifier.height(7.dp))
            Box(Modifier.fillMaxWidth(0.3f).height(9.dp).clip(RoundedCornerShape(6.dp)).background(Palette.surfaceHigh))
        }
    }
}
