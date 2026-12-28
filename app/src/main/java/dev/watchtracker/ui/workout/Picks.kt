package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.Muscle
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

/** Shows every short option at once, where one row each would need a long scroll. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoiceChips(
    options: List<T>, picked: (T) -> Boolean, label: (T) -> String,
    modifier: Modifier = Modifier, single: Boolean = false, choose: (T) -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val on = picked(option)
            Row(
                Modifier.clip(shape).background(if (on) Palette.textPrimary else Palette.surface)
                    .then(if (on) Modifier else Modifier.hairline(shape))
                    .then(if (single) Modifier.selectable(on, role = Role.RadioButton) { choose(option) }
                        else Modifier.toggleable(on, role = Role.Checkbox) { choose(option) })
                    .heightIn(min = 44.dp).widthIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label(option), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                    color = if (on) Palette.background else Palette.textPrimary)
            }
        }
    }
}

/** Muscles under their body area. The area's own button takes or clears all of them. */
@Composable
internal fun MusclePicks(muscles: List<Muscle>, selected: Set<Muscle>, change: (Set<Muscle>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        muscles.groupBy { it.group }.toSortedMap(compareBy { it.label }).forEach { (group, choices) ->
            val all = selected.containsAll(choices)
            Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(group.label, Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                    if (choices.size > 1) TextButton({ change(if (all) selected - choices.toSet() else selected + choices) }) {
                        Text(if (all) "Clear" else "All")
                    }
                }
                ChoiceChips(choices.sortedBy { it.label }, { it in selected }, { it.label }) {
                    change(if (it in selected) selected - it else selected + it)
                }
            }
        }
    }
}

/** One row of an iOS inset group: rounded only at the ends, with a hairline between rows. */
@Composable
internal fun GroupRow(first: Boolean, last: Boolean, modifier: Modifier = Modifier, inset: Dp = 16.dp, content: @Composable () -> Unit) {
    val top = if (first) 20.dp else 0.dp
    val bottom = if (last) 20.dp else 0.dp
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(Palette.surface)) {
        content()
        if (!last) HorizontalDivider(Modifier.padding(start = inset), color = Palette.divider)
    }
}
