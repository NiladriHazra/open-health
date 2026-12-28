package dev.watchtracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** The highlighted range includes its last day. Stored "until" means the first day back to Active. */
internal fun statusReturnDate(today: LocalDate, lastDay: LocalDate): LocalDate {
    require(lastDay >= today)
    return lastDay.plusDays(1)
}

internal fun statusMonthGrid(month: YearMonth, firstWeekday: Int): List<LocalDate> {
    val first = month.atDay(1)
    val offset = (first.dayOfWeek.value - firstWeekday + 7) % 7
    val count = (offset + month.lengthOfMonth() + 6) / 7 * 7
    return List(count) { first.plusDays((it - offset).toLong()) }
}

@Composable
internal fun KeepStatusCalendar(today: LocalDate, originalEnd: LocalDate?, close: () -> Unit, done: (LocalDate) -> Unit) {
    val initial = originalEnd?.takeIf { it > today }?.minusDays(1) ?: today.plusDays(6)
    var chosen by rememberSaveable(today) { mutableStateOf(initial) }
    var month by rememberSaveable(today) { mutableStateOf(YearMonth.from(initial)) }
    val locale = Locale.getDefault()
    val first = WeekFields.of(locale).firstDayOfWeek
    val dates = remember(month, first) { statusMonthGrid(month, first.value) }
    val label = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            IconButton({ month = month.minusMonths(1) }, enabled = month > YearMonth.from(today)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
            }
            IconButton({ month = month.plusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                Text(first.plus(i.toLong()).getDisplayName(TextStyle.NARROW, locale),
                    Modifier.weight(1f), color = Palette.textSecondary, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.height(6.dp))
        dates.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val available = day >= today && YearMonth.from(day) == month
                    val inRange = available && day <= chosen
                    val end = day == chosen
                    Box(Modifier.weight(1f).heightIn(min = 46.dp)
                        .clickable(enabled = available, role = Role.Button) { chosen = day }
                        .semantics {
                            selected = end
                            contentDescription = day.format(label)
                            if (inRange) stateDescription = if (end) "Last day of status" else "In selected range"
                        }, contentAlignment = Alignment.Center) {
                        if (inRange) Box(Modifier.fillMaxWidth().height(34.dp).background(Palette.surfaceHigh))
                        Box(Modifier.sizeIn(minWidth = 34.dp, minHeight = 34.dp).clip(CircleShape).background(
                            when { end -> Palette.textPrimary; day == today -> Palette.surface; else -> Color.Transparent }
                        ), contentAlignment = Alignment.Center) {
                            Text(day.dayOfMonth.toString(), color = when {
                                !available -> Palette.textMuted.copy(alpha = .42f)
                                end -> Palette.background
                                day == today -> Palette.accent
                                else -> Palette.textPrimary
                            }, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        Text("Keep through ${chosen.format(label)}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text("Back to Active on ${statusReturnDate(today, chosen).format(label)}", Modifier.padding(bottom = 16.dp),
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        BigButton("Done", { done(statusReturnDate(today, chosen)) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            GlassTextButton(close) { Text("Cancel") }
            TextButton({ chosen = initial; month = YearMonth.from(initial) }, enabled = chosen != initial || month != YearMonth.from(initial)) {
                Text("Reset")
            }
        }
    }
}
