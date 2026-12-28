package dev.watchtracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

/** Keep the qualifier visible and make the calculation available in place. */
@Composable
internal fun ChartNote(label: String, detail: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { BringIntoViewRequester() }
    var revealOnExpand by remember { mutableStateOf(false) }
    Column(modifier.bringIntoViewRequester(reveal)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide details" else "Show details") {
                    expanded = !expanded
                    revealOnExpand = expanded
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = Palette.textSecondary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
        }
        AnimatedVisibility(expanded) {
            if (revealOnExpand && transition.currentState == EnterExitState.Visible) {
                LaunchedEffect(Unit) {
                    reveal.bringIntoView()
                    revealOnExpand = false
                }
            }
            Text(detail, Modifier.padding(start = 23.dp, bottom = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}
