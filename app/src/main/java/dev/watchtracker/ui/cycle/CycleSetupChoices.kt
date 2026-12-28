package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.cycle.CycleOutlook
import dev.watchtracker.domain.cycle.PeriodSpan
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.launch

internal fun periodRanges(dates: Set<LocalDate>): List<Pair<LocalDate, LocalDate>> {
    val runs = mutableListOf<Pair<LocalDate, LocalDate>>()
    dates.sorted().forEach { date ->
        val last = runs.lastOrNull()
        if (last != null && last.second.plusDays(1) == date) runs[runs.lastIndex] = last.first to date
        else runs.add(date to date)
    }
    return runs
}

/** Only new dates are editable. A guessed run must stop at an existing period or today. */
internal fun togglePeriodDays(
    selected: Set<LocalDate>,
    day: LocalDate,
    length: Int,
    today: LocalDate,
    existing: List<PeriodSpan>,
): Set<LocalDate> {
    if (day > today || existing.any { it.contains(day, today) }) return selected
    if (day in selected) return selected - day
    val proposed = (0 until length.coerceIn(1, 12)).map { day.plusDays(it.toLong()) }
        .takeWhile { date -> date <= today && existing.none { it.contains(date, today) } }
    return selected + proposed
}

@Composable
internal fun RecentPeriodPicker(
    outlook: CycleOutlook,
    period: Int?,
    selected: Set<LocalDate>,
    focusDate: LocalDate = outlook.today,
    onChange: (Set<LocalDate>) -> Unit,
) {
    var fillPeriod by rememberSaveable(period) { mutableStateOf(period != null && period > 1) }
    if (period != null && period > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("$period days", fillPeriod, { fillPeriod = true }, CycleColors.periodSoft)
            SelectChip("One day", !fillPeriod, { fillPeriod = false }, CycleColors.periodSoft)
        }
    }
    CycleCalendar(outlook, emptyList(), onDay = { day ->
        onChange(togglePeriodDays(selected, day, if (fillPeriod) period ?: 1 else 1, outlook.today, outlook.periods))
    }, selection = selected, focusDate = focusDate)
    if (selected.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (selected.size == 1) "1 day selected" else "${selected.size} days selected",
                Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onChange(emptySet()) }) { Text("Clear selection", color = Palette.textSecondary) }
        }
    }
}

@Composable
internal fun CycleModeChoice(label: String, detail: String, active: Boolean, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Row(Modifier.fillMaxWidth().cardSurface(shape)
        .then(if (active) Modifier.border(1.5.dp, Palette.textPrimary, shape) else Modifier)
        .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = active }
        .padding(horizontal = 18.dp, vertical = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Box(Modifier.size(26.dp).clip(CircleShape)
            .background(if (active) Palette.textPrimary else Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            if (active) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Palette.background)
        }
    }
}

@Composable
internal fun NumberChoice(
    value: Int?,
    range: IntRange,
    fallback: Int,
    unknown: String,
    solid: Boolean = false,
    onSelect: (Int?) -> Unit,
) {
    val firstPage = (value ?: fallback).coerceIn(range) - range.first
    val pager = rememberPagerState(initialPage = firstPage) { range.last - range.first + 1 }
    val scope = rememberCoroutineScope()
    var lastPage by rememberSaveable { mutableStateOf(firstPage) }
    val page = pager.currentPage
    // Restoring a screen with an unknown length must never silently select the fallback.
    LaunchedEffect(page) {
        if (lastPage != page) {
            lastPage = page
            onSelect(range.first + page)
        }
    }
    Spacer(Modifier.height(8.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val diameter = minOf(144.dp, maxWidth * .46f)
        HorizontalPager(
            state = pager,
            pageSize = PageSize.Fixed(diameter),
            contentPadding = PaddingValues(horizontal = (maxWidth - diameter) / 2, vertical = 12.dp),
            pageSpacing = 8.dp,
        ) { index ->
            val number = range.first + index
            val active = value == number
            val filled = solid && active
            val ink = when {
                filled -> Color.White
                active && !Palette.isDark -> Color(0xFFB52266)
                active -> Color(0xFFFF97C3)
                else -> Palette.textSecondary
            }
            val colors = when {
                filled -> listOf(Color(0xFFC32769), Color(0xFFAE195A))
                else -> listOf(Palette.surface, Palette.surfaceHigh)
            }
            Column(
                Modifier.size(diameter).graphicsLayer {
                    val distance = abs((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceAtMost(1f)
                    scaleX = 1f - distance * .14f
                    scaleY = scaleX
                    alpha = 1f - distance * .35f
                }.shadow(if (active) 6.dp else 1.dp, CircleShape, spotColor = PhaseInk.period)
                    .clip(CircleShape).background(Brush.verticalGradient(colors))
                    .then(if (active && !filled) Modifier.border(1.5.dp, PhaseInk.period, CircleShape) else Modifier)
                    .semantics(mergeDescendants = true) { selected = active }
                    .clickable(role = Role.RadioButton) {
                        if (index == page) onSelect(number) else scope.launch { pager.animateScrollToPage(index) }
                    },
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(number.toString(), style = MaterialTheme.typography.headlineLarge, color = ink)
                Text(if (number == 1) "day" else "days", style = MaterialTheme.typography.bodyMedium, color = ink)
            }
        }
    }
    TextButton(onClick = { onSelect(if (value == null) range.first + page else null) },
        enabled = !pager.isScrollInProgress) {
        if (value == null) Icon(Icons.Filled.Check, null, tint = PhaseInk.period)
        Text(unknown, color = Palette.textPrimary, textAlign = TextAlign.Center)
    }
    if (value == null) Text("Estimates start at $fallback days until you log more history.",
        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
}
