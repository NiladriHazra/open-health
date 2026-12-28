package dev.watchtracker.ui.components

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.TextButton
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal enum class HistorySpan(val label: String, val days: Long) {
    M1("1M", 30), M3("3M", 90), M6("6M", 180), Y1("1Y", 365)
}

internal data class HistoryPeriod(val end: LocalDate, val span: HistorySpan) {
    val start: LocalDate get() = end.minusDays(span.days - 1)
    fun step(back: Boolean, earliest: LocalDate, latest: LocalDate): HistoryPeriod {
        val next = if (back) end.minusDays(span.days) else end.plusDays(span.days)
        return copy(end = next.coerceIn(earliest, latest))
    }
}

internal data class PeriodStart(val period: HistoryPeriod, val month: YearMonth? = null, val choice: LocalDate? = null)
internal val LocalPeriodStart = staticCompositionLocalOf<PeriodStart?> { null }

@Composable
internal fun rememberHistoryPeriod(latest: LocalDate): MutableState<HistoryPeriod> {
    val initial = LocalPeriodStart.current
    return rememberSaveable(latest, stateSaver = androidx.compose.runtime.saveable.listSaver(
        save = { value: HistoryPeriod -> listOf(value.end.toEpochDay(), value.span.ordinal.toLong()) },
        restore = { HistoryPeriod(LocalDate.ofEpochDay(it[0]), HistorySpan.entries[it[1].toInt()]) },
    )) { mutableStateOf(initial?.period ?: HistoryPeriod(latest, HistorySpan.M1)) }
}

@Composable
internal fun HistoryPeriodControls(
    period: HistoryPeriod, earliest: LocalDate, latest: LocalDate, colors: HistoryColors,
    onCalendar: (() -> Unit)? = null, update: (HistoryPeriod) -> Unit,
) {
    val initial = LocalPeriodStart.current
    var open by rememberSaveable { mutableStateOf(initial?.month != null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(colors, Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier", period.start > earliest) {
            update(period.step(true, earliest, latest))
        }
        RubberSegment(HistorySpan.entries.map { it.label }, HistorySpan.entries.indexOf(period.span),
            { update(period.copy(span = HistorySpan.entries[it])) }, Modifier.weight(1f), height = 42.dp)
        RoundIcon(colors, Icons.Outlined.CalendarToday, "Choose end date") { if (onCalendar == null) open = true else onCalendar() }
        RoundIcon(colors, Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later", period.end < latest) {
            update(period.step(false, earliest, latest))
        }
    }
    if (open) PeriodPicker(period, earliest, latest, colors, close = { open = false }) {
        update(period.copy(end = it))
        open = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodPicker(
    period: HistoryPeriod, earliest: LocalDate, latest: LocalDate, colors: HistoryColors,
    close: () -> Unit, confirm: (LocalDate) -> Unit,
) {
    val initial = LocalPeriodStart.current
    var choice by rememberSaveable { mutableStateOf(initial?.choice ?: period.end) }
    var month by rememberSaveable { mutableStateOf(initial?.month ?: YearMonth.from(choice)) }
    val range = period.copy(end = choice)
    val format = remember { DateTimeFormatter.ofPattern("d MMM yyyy") }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = colors.surface,
        contentColor = colors.textPrimary, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                RoundIcon(colors, Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", month.atDay(1) > earliest) {
                    month = month.minusMonths(1)
                }
                Spacer(Modifier.width(12.dp))
                RoundIcon(colors, Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", month.atEndOfMonth() < latest) {
                    month = month.plusMonths(1)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                listOf("Sun","Mon","Tue","Wed","Thu","Fri","Sat").forEach {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                    }
                }
            }
            val first = month.atDay(1)
            val week = first.minusDays((first.dayOfWeek.value % 7).toLong())
            repeat(6) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    repeat(7) { column ->
                        val day = week.plusDays(row * 7L + column)
                        val available = day in earliest..latest && YearMonth.from(day) == month
                        val on = day == choice
                        val within = available && day in range.start..range.end
                        val tint = when {
                            on -> colors.surface
                            available -> colors.textPrimary
                            else -> colors.textMuted.copy(alpha = .56f)
                        }
                        val shape = RoundedCornerShape(
                            topStart = if (column == 0 || day == range.start || day == first || day == earliest) 20.dp else 0.dp,
                            bottomStart = if (column == 0 || day == range.start || day == first || day == earliest) 20.dp else 0.dp,
                            topEnd = if (column == 6 || on || day == month.atEndOfMonth()) 20.dp else 0.dp,
                            bottomEnd = if (column == 6 || on || day == month.atEndOfMonth()) 20.dp else 0.dp)
                        Box(Modifier.weight(1f).background(if (within) colors.surfaceHigh else colors.surface, shape)
                            .semantics { contentDescription = day.format(format) }
                            .selectable(on, enabled = available, role = Role.RadioButton) { choice = day },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(40.dp).then(if (on) Modifier.background(colors.textPrimary, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center) {
                                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, color = tint)
                            }
                        }
                    }
                }
            }
            Text("Last ${period.span.label} · ${range.start.format(format)} – ${choice.format(format)}",
                Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyMedium)
            Button({ confirm(choice) }, Modifier.ownRow().heightIn(min = 42.dp), enabled = choice != period.end, tint = colors.textPrimary, ink = colors.surface) { Text("Done") }
            TextButton({ confirm(latest) }, enabled = choice != latest || period.end != latest) { Text("Reset to latest") }
        }
    }
}
