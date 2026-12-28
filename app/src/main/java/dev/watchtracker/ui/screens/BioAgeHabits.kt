package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

/** Optional personal notes. Neither field feeds BioAgeReports, sync, or the assistant. */
internal data class AgeHabits(val everSmoked: Boolean? = null, val weeklyDrinks: Int? = null) {
    fun encode(): String? {
        if (everSmoked == null && weeklyDrinks == null) return null
        return "${everSmoked ?: ""}|${weeklyDrinks ?: ""}"
    }

    companion object {
        fun decode(value: String?): AgeHabits {
            val fields = value?.split('|') ?: return AgeHabits()
            if (fields.size != 2) return AgeHabits()
            return AgeHabits(fields[0].toBooleanStrictOrNull(), fields[1].toIntOrNull()?.takeIf { it in 0..999 })
        }
    }
}

@Composable
internal fun SmokingOptions(selected: Boolean?, choose: (Boolean?) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(false to "Never", true to "Now or in the past", null to "Prefer not to say").forEach { (value, label) ->
            val checked = value == selected
            val shape = RoundedCornerShape(22.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
                .then(if (checked) Modifier.border(1.dp, Palette.textPrimary, shape) else Modifier)
                .selectable(checked, role = Role.RadioButton) { choose(value) }.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (checked) Icon(Icons.Outlined.Check, null, tint = Palette.textPrimary)
            }
        }
    }
}

@Composable
internal fun WeeklyDrinks(selected: Int?, choose: (Int?) -> Unit) {
    val reduced = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selected ?: 0)
    val onSelect by rememberUpdatedState(choose)
    val centered by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - mid) }?.index ?: state.firstVisibleItemIndex
        }
    }
    var scrolling by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collect { moving ->
            if (!moving && scrolling) onSelect(centered)
            scrolling = moving
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = (140.dp * LocalDensity.current.fontScale).coerceAtMost(maxWidth * .78f)
        LazyRow(Modifier.fillMaxWidth().selectableGroup(), state = state,
            contentPadding = PaddingValues(horizontal = (maxWidth - size) / 2),
            flingBehavior = rememberSnapFlingBehavior(state), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(1000) { amount ->
                val active = if (scrolling) centered == amount else selected == amount
                Column(Modifier.size(size).clip(CircleShape)
                    .background(if (active) Palette.surface else Palette.surface.copy(.52f))
                    .selectable(active, role = Role.RadioButton) {
                        choose(amount)
                        scope.launch { if (reduced) state.scrollToItem(amount) else state.animateScrollToItem(amount) }
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(amount.toString(), style = MaterialTheme.typography.headlineLarge, color = Palette.textPrimary)
                    Text("per week", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
        }
    }
    if (selected == null) Text("Tap an amount or swipe to select", color = Palette.textSecondary,
        style = MaterialTheme.typography.bodyMedium)
    else TextButton({ choose(null) }) { Text("Clear amount", color = Palette.textSecondary) }
}
