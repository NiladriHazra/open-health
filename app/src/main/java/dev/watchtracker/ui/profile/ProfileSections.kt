package dev.watchtracker.ui.profile

import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette

private val TileShape = RoundedCornerShape(20.dp)

/** Grain-textured surface with the Klipeo hairline rim; the base for every profile block. */
@Composable
internal fun ProfileCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Box(
        modifier
            .cardSurface(TileShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) { content() }
}

/** Section title with an optional trailing control. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        trailing?.invoke()
    }
}

/** Tappable body fact (age, max HR, sleep need): pixel glyph, value, label and a tiny chevron. */
@Composable
internal fun BodyTile(theme: CardTheme, value: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ProfileCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(theme.fill.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) { PixelGlyph(theme.glyph, theme.fill, size = 14.dp) }
                Spacer(Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.4).sp), color = Palette.textPrimary, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
        }
    }
}

/** Small round icon button with the hairline rim. */
@Composable
internal fun RoundAction(onClick: () -> Unit, label: String, size: Dp = 40.dp, content: @Composable () -> Unit) =
    GlassIconButton(onClick, Modifier.semantics { contentDescription = label }, size = size, content = content)

@Composable
internal fun SyncIcon(spinning: Boolean) {
    if (spinning) {
        ActivityIndicator(Modifier.size(16.dp), color = Palette.textPrimary)
    } else {
        Icon(Icons.Outlined.Sync, "Sync now", tint = Palette.textPrimary, modifier = Modifier.size(17.dp))
    }
}

/** Vivid explainer tile: pastel card with a pixel glyph; tap to read how the score works. */
@Composable
internal fun ExplainTile(theme: CardTheme, title: String, summary: String, detail: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(TileShape)
            .background(theme.fill)
            .grain(0.12f)
            .clickable(role = Role.Button, onClick = onToggle)
            .easeHeight()
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(theme.ink),
                contentAlignment = Alignment.Center,
            ) { PixelGlyph(theme.glyph, theme.fill, size = 16.dp) }
            Spacer(Modifier.weight(1f))
            Text(if (open) "Less" else "More", style = MaterialTheme.typography.labelSmall, color = theme.ink.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 18.sp), color = theme.ink)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = theme.ink.copy(alpha = 0.75f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        AnimatedVisibility(open) {
            Text(detail, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = theme.ink)
        }
    }
}

/** Two equal-height columns; keeps tile rows tidy. */
@Composable
internal fun TwoUp(gap: Dp = 10.dp, left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
        left(Modifier.weight(1f).fillMaxHeight())
        right(Modifier.weight(1f).fillMaxHeight())
    }
}

/** What a body setting edits in the sheet. */
internal data class SliderSpec(
    val title: String,
    val hint: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val steps: Int,
    val display: (Float) -> String,
    val onDone: (Float) -> Unit,
)

/** Bottom sheet with one big value and the polished slider (hairline track, crisp handle). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderSheet(spec: SliderSpec, onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null) {
    var current by remember(spec.title, spec.value) { mutableFloatStateOf(spec.value) }
    OpenHealthBottomSheet(
        onDismissRequest = {
            if (current != spec.value) spec.onDone(current)
            onDismiss()
        },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(spec.title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text(spec.hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            Spacer(Modifier.height(20.dp))
            Text(
                spec.display(current),
                Modifier.fillMaxWidth(),
                style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 56.sp),
                color = Palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            PolishedSlider(current, { current = it }, spec.range, spec.steps) { spec.onDone(current) }
            extra?.let {
                Spacer(Modifier.height(16.dp))
                it()
            }
        }
    }
}

/** Shared stepped slider commits the chosen value only on release. */
@Composable
internal fun PolishedSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, steps: Int, onDone: () -> Unit) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // Glasmio already supplies haptics for discrete stops. Retain the smooth slider's notches.
    fun notch(v: Float) = kotlin.math.round((v - range.start) * 40f / (range.endInclusive - range.start)).toInt()
    val last = remember(range) { androidx.compose.runtime.mutableIntStateOf(notch(value)) }
    dev.watchtracker.ui.components.GlassSlider(value, { next ->
        if (steps == 0 && notch(next) != last.intValue) {
            last.intValue = notch(next)
            haptics.performHapticFeedback(
                if (last.intValue == 0 || last.intValue == 40) androidx.compose.ui.hapticfeedback.HapticFeedbackType.GestureThresholdActivate
                else androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick,
            )
        }
        onChange(next)
    }, range, steps = steps, onValueChangeFinished = onDone)
}
