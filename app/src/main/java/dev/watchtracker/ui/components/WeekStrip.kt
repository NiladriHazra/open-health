package dev.watchtracker.ui.components

import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Screen title: a large title with the month under it on the left, and small
 * round actions on the right. Replaces a toolbar.
 */
@Composable
fun ScreenTitle(title: String, subtitle: String?, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, letterSpacing = (-0.6).sp), color = Palette.textPrimary, maxLines = 1)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary.copy(alpha = 0.78f), maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** Small round glass button for a [ScreenTitle]. */
@Composable
fun TitleAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, content: (@Composable () -> Unit)? = null) {
    GlasmioIconButton(
        onClick = onClick, modifier = modifier.semantics { contentDescription = label },
        navigationSurfaceColor = headerGlass(), size = 48.dp,
    ) {
        if (content != null) content() else Icon(icon, null, tint = Palette.textPrimary, modifier = Modifier.size(22.dp))
    }
}

/** Two header controls sharing one white capsule, each with its own full-size touch area. */
@Composable
internal fun ActionPair(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    io.github.neoruaa.glasmio.glass.GlassSurface(modifier, shape = com.kyant.shapes.Capsule(), navigationSurfaceColor = headerGlass()) {
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }

/** Header glass, clear enough for the cards behind it to blur through. The library multiplies this by 1.25. */
@Composable
private fun headerGlass() = Palette.surface.copy(alpha = if (Palette.isDark) .5f else .54f)

/** One control inside an [ActionPair]. */
@Composable
internal fun PairAction(label: String, onClick: () -> Unit, content: @Composable () -> Unit) = androidx.compose.foundation.layout.Box(
    Modifier.pressSquish(.9f).size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { content() }

/**
 * The selected day's week, Sunday to Saturday: each day shows a check once it has data, the
 * selected day is ringed, future days are quiet. Tapping a day selects it.
 */
@Composable
fun WeekStrip(
    selected: LocalDate,
    today: LocalDate,
    hasData: (LocalDate) -> Boolean,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val start = selected.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0 until 7) {
            val date = start.plusDays(i.toLong())
            val isSelected = date == selected
            val future = date.isAfter(today)
            val done = !future && hasData(date)
            val pop by animateFloatAsState(if (isSelected) 1.08f else 1f, label = "day")
            Column(
                Modifier
                    .width(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !future, role = Role.Button) { onSelect(date) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    date.dayOfWeek.getDisplayName(JTextStyle.SHORT, Locale.US),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) Palette.textPrimary else Palette.textPrimary.copy(alpha = if (future) 0.45f else 0.72f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${date.dayOfMonth}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                    color = when {
                        future -> Palette.textPrimary.copy(alpha = 0.45f)
                        isSelected -> Palette.textPrimary
                        else -> Palette.textPrimary.copy(alpha = 0.85f)
                    },
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .scale(pop)
                        .size(24.dp)
                        .then(if (isSelected) Modifier.border(1.5.dp, Palette.textPrimary.copy(alpha = 0.7f), CircleShape) else Modifier)
                        .padding(if (isSelected) 2.5.dp else 0.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                done -> Palette.good
                                future -> Palette.surface.copy(alpha = 0.55f)
                                else -> Palette.surfaceHigh.copy(alpha = 0.85f)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) Icon(Icons.Filled.Check, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }
    }
}

