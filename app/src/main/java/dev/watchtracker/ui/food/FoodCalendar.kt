package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/**
 * Pick a day to look back on: one month at a time, each logged day showing what was eaten that
 * day, and nothing past today.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodCalendarSheet(
    selected: LocalDate,
    today: LocalDate,
    kcalByDay: Map<LocalDate, Double>,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val earliest = remember(kcalByDay, today) {
        YearMonth.from(listOfNotNull(kcalByDay.keys.minOrNull(), today.minusMonths(2)).min())
    }
    val latest = YearMonth.from(today)
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(monthTitle.format(month), Modifier.weight(1f), style = HeadingNumber.copy(fontSize = 24.sp), color = Palette.textPrimary)
                RoundArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", enabled = month > earliest) { month = month.minusMonths(1) }
                Spacer(Modifier.size(8.dp))
                RoundArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", enabled = month < latest) { month = month.plusMonths(1) }
            }
            Text("Days you logged show what you ate", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().softCard().padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    DayOfWeek.entries.forEach { dow ->
                        Text(
                            dow.getDisplayName(TextStyle.NARROW, Locale.US),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.textMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                val first = month.atDay(1)
                val lead = first.dayOfWeek.value - 1
                val cells = lead + month.lengthOfMonth()
                val rows = (cells + 6) / 7
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val n = r * 7 + c - lead + 1
                            Box(Modifier.weight(1f).aspectRatio(0.86f), contentAlignment = Alignment.Center) {
                                if (n in 1..month.lengthOfMonth()) {
                                    val date = month.atDay(n)
                                    DayCell(date, kcalByDay[date], date == selected, date == today, !date.isAfter(today)) { onPick(date) }
                                }
                            }
                        }
                    }
                }
            }
            if (selected != today) {
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Back to today") { onPick(today) }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, kcal: Double?, selected: Boolean, isToday: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .padding(2.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Palette.textPrimary else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Show ${date.dayOfMonth}", onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            style = HeadingNumber.copy(fontSize = 16.sp),
            color = when {
                selected -> Palette.background
                !enabled -> Palette.textMuted.copy(alpha = 0.5f)
                isToday -> Palette.accent
                else -> Palette.textPrimary
            },
        )
        Text(
            kcal?.let { kcalText(it) } ?: " ",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (selected) Palette.background.copy(alpha = 0.75f) else Palette.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
internal fun RoundArrow(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .then(if (enabled) Modifier.pressSquish() else Modifier)
            .softCard(CircleShape, elevation = if (enabled) 2.dp else 0.dp)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (enabled) Palette.textPrimary else Palette.textMuted.copy(alpha = 0.5f))
    }
}
