package dev.watchtracker.ui.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.connectors.BrandLogo
import dev.watchtracker.ui.theme.Palette

/** How a source is doing, as a coloured dot. */
internal enum class Tone { LIVE, ATTENTION, OFF }

/**
 * One source in the connections card. [action] is the single thing to do about it ("Fix" only for
 * the user's main watch app, "Connect" for everything else); [chip] is an extra that rides along,
 * like Samsung's direct Energy and sleep score.
 */
internal data class SourceRow(
    val logo: Int,
    val name: String,
    val status: String,
    val tone: Tone,
    val action: String? = null,
    val chip: String? = null,
)

/**
 * Connected apps, collapsible. Collapsed it shows only what is actually sharing (or the main watch
 * app if nothing is yet); the chevron reveals every other app with its status and one action.
 * [extra] is shown under the connected rows when something there needs a tap, such as allowing
 * Samsung's direct connection.
 */
@Composable
internal fun ConnectionsCard(
    rows: List<SourceRow>,
    synced: String,
    refreshing: Boolean,
    onSync: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val live = rows.filter { it.tone == Tone.LIVE }
    val pinned = live.ifEmpty { rows.take(1) }
    val others = rows - pinned.toSet()
    val turn by animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow), label = "chevron")

    ProfileCard(modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when (live.size) {
                            0 -> "Nothing sharing yet"
                            1 -> "1 app connected"
                            else -> "${live.size} apps connected"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(synced, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                }
                RoundAction(onSync, "Sync now", size = 38.dp) { SyncIcon(refreshing) }
            }
            pinned.forEach { SourceLine(it, onOpen) }
            extra?.let { Box(Modifier.fillMaxWidth().padding(start = 70.dp, end = 16.dp, bottom = 8.dp)) { it() } }

            if (others.isNotEmpty()) {
                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)) + fadeOut(),
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Palette.divider))
                        others.forEach { SourceLine(it, onOpen) }
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("All apps and settings", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.accent)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = if (expanded) "Show less" else "Show more apps") { expanded = !expanded }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (expanded) "Show less" else "${others.size} more ${if (others.size == 1) "app" else "apps"}",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = Palette.textSecondary,
                    )
                    if (!expanded) LogoStack(others.map { it.logo }, size = 22.dp, dim = true)
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        null,
                        tint = Palette.textSecondary,
                        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                    )
                }
            } else {
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun SourceLine(row: SourceRow, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            BrandLogo(row.logo, row.name, size = 42.dp)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(2.dp, 2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Palette.surface)
                    .padding(2.5.dp)
                    .clip(CircleShape)
                    .background(row.tone.color()),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.status,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.tone == Tone.ATTENTION) Palette.warning else Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.chip?.let { chip ->
                    Spacer(Modifier.width(6.dp))
                    Text(
                        chip,
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Palette.recovery.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.recovery,
                        maxLines = 1,
                    )
                }
            }
        }
        row.action?.let { action ->
            Spacer(Modifier.width(8.dp))
            val attention = row.tone == Tone.ATTENTION
            Text(
                action,
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (attention) Palette.warning.copy(alpha = 0.16f) else Color.Transparent)
                    .then(if (attention) Modifier else Modifier.hairline(RoundedCornerShape(50)))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (attention) Palette.warning else Palette.textPrimary,
            )
        }
    }
}

/** Overlapping app logos, like a group avatar. */
@Composable
private fun LogoStack(logos: List<Int>, size: androidx.compose.ui.unit.Dp = 30.dp, dim: Boolean = false) {
    val shown = logos.distinct().take(3)
    if (shown.isEmpty()) return
    Box(Modifier.width(size + (size * 0.55f) * (shown.size - 1)).height(size)) {
        shown.forEachIndexed { i, logo ->
            Box(
                Modifier
                    .offset(x = size * 0.55f * i)
                    .clip(RoundedCornerShape(size * 0.3f))
                    .background(Palette.surface)
                    .padding(1.5.dp)
                    .graphicsLayer { alpha = if (dim) 0.85f else 1f },
            ) { BrandLogo(logo, "", size = size - 3.dp) }
        }
    }
}

private fun Tone.color(): Color = when (this) {
    Tone.LIVE -> Palette.recovery
    Tone.ATTENTION -> Palette.warning
    Tone.OFF -> Palette.textMuted
}
