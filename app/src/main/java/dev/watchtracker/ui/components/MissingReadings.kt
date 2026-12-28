package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

/** "Sleep, HRV and Breathing" */
internal fun listInWords(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
}

/** Everything without a reading, on one quiet line, instead of an empty card for each. */
@Composable
internal fun MissingReadings(
    names: List<String>, hint: String, modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Bedtime, onClick: (() -> Unit)? = null,
) {
    if (names.isEmpty()) return
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surfaceHigh.copy(alpha = .6f))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = Palette.textSecondary)
        Column(Modifier.weight(1f)) {
            Text(listInWords(names), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        if (onClick != null) Chevron()
    }
}
