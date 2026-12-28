package dev.watchtracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette

/** One reading for [StatTiles]: a number, its unit and one line of context. */
internal class Stat(val icon: ImageVector, val label: String, val value: String?, val unit: String = "", val note: String? = null)

/** Readings two to a row inside one tray, so a page opens with a glance instead of a list. An odd last one spans the row. */
@Composable
internal fun StatTiles(stats: List<Stat>, modifier: Modifier = Modifier) {
    when (stats.size) {
        0 -> Unit
        1 -> StatTile(stats[0], modifier.fillMaxWidth().cardSurface())
        else -> Tray(modifier) {
            stats.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { StatTile(it, Modifier.weight(1f).fillMaxHeight().tile()) }
                }
            }
        }
    }
}

@Composable
private fun StatTile(stat: Stat, modifier: Modifier) {
    Column(modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CardHeading(stat.icon, stat.label, Modifier.padding(bottom = 6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(stat.value ?: "—", style = TextStyle(fontFamily = Heading, fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-.5).sp), color = Palette.textPrimary, maxLines = 1)
            if (stat.value != null && stat.unit.isNotEmpty()) Text(" ${stat.unit}", Modifier.padding(bottom = 3.dp),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
        }
        stat.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
