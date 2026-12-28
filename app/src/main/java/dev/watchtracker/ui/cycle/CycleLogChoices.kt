package dev.watchtracker.ui.cycle

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun SymptomChoices(selected: Set<Symptom>, onToggle: (Symptom) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = remember { listOf<String?>(null) + symptomGroups("").keys }
    val results = remember(search, category) { symptomGroups(search, category) }
    TextField(search, { search = it }, label = { Text("Search symptoms") }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
                Icon(Icons.Filled.Close, "Clear search")
            }
        })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { section ->
            val active = section == category
            FilterChip(active, { category = section }, { Text(section ?: "All") })
        }
    }
    if (results.isEmpty()) {
        Text("No symptoms found", color = Palette.textSecondary)
        TextButton(onClick = { category = null; search = "" }) { Text("Clear filters", color = Palette.textPrimary) }
    }
    results.forEach { (name, options) ->
        Text(name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = (maxWidth / (84.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.chunked(count).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { symptom ->
                            val active = symptom in selected
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .toggleable(value = active, role = Role.Checkbox) { onToggle(symptom) }
                                .padding(horizontal = 2.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Box {
                                    Box(Modifier.size(52.dp).clip(CircleShape)
                                        .background(if (active) PhaseInk.period.copy(alpha = .14f) else Palette.surface)
                                        .border(if (active) 1.5.dp else 1.dp,
                                            if (active) Palette.textPrimary else Palette.hairline, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        SymptomGlyph(symptom, if (active) cycleFlowInk else Palette.textPrimary, Modifier.size(24.dp))
                                    }
                                    if (active) Icon(Icons.Filled.Check, null,
                                        Modifier.align(Alignment.TopEnd).size(19.dp).background(Palette.textPrimary, CircleShape)
                                            .padding(3.dp), tint = Palette.background)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(symptom.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center, color = Palette.textPrimary)
                            }
                        }
                        repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FlowChoices(current: Flow?, onPick: (Flow) -> Unit) {
    Text(current?.label ?: "Select flow", Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Palette.surfaceHigh)
        .selectableGroup().padding(6.dp)) {
        val available = (maxWidth / (66.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, Flow.entries.size)
        val count = if (available == 4) 3 else available
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Flow.entries.chunked(count).forEach { choices ->
                Row(Modifier.fillMaxWidth()) {
                    choices.forEach { level ->
                        val active = level == current
                        val ink = if (active) Palette.textPrimary else Palette.textSecondary
                        val scale by animateFloatAsState(if (active) 1f else .8f, label = "Flow level")
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                            .background(if (active) Palette.surface else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(active, role = Role.RadioButton) { onPick(level) }
                            .padding(vertical = 12.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            FlowGlyph(level, if (active) cycleFlowInk else ink, Modifier.size(26.dp)
                                .graphicsLayer { scaleX = scale; scaleY = scale })
                            Spacer(Modifier.height(4.dp))
                            Text(level.label, style = MaterialTheme.typography.labelMedium, color = ink,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
