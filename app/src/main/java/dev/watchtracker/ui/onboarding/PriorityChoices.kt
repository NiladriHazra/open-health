package dev.watchtracker.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun PriorityChoices(
    area: FocusArea,
    selected: Set<FocusPriority>,
    change: (Set<FocusPriority>) -> Unit,
) {
    val choices = FocusPriority.options(area)
    choices.forEach { item ->
        PriorityTile(item.label, item in selected) { change(if (it) selected + item else selected - item) }
    }
    PriorityTile("All of the above", selected.containsAll(choices)) { change(FocusPriority.toggleAll(selected, area)) }
}

@Composable
private fun PriorityTile(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    val mark = RoundedCornerShape(4.dp)
    val ink by animateColorAsState(if (checked) Palette.textPrimary else Color.Transparent, tween(180), label = "Priority outline")
    Row(
        Modifier.fillMaxWidth().pressSquish(0.985f)
            .shadow(6.dp, shape, ambientColor = Color(0x20191C29), spotColor = Color(0x21191C29))
            .clip(shape).background(Palette.surface).border(1.dp, ink, shape)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Palette.textPrimary)
        Spacer(Modifier.width(16.dp))
        Box(Modifier.size(18.dp).clip(mark).background(Palette.surfaceHigh).background(ink).border(1.dp, Palette.hairline, mark),
            contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(checked, enter = fadeIn() + scaleIn(initialScale = .6f), exit = fadeOut() + scaleOut(targetScale = .6f)) {
                Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = Palette.background)
            }
        }
    }
}
