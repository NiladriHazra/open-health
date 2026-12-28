package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val ScoreInk get() = if (Palette.isDark) Color(0xFFC2B2FF) else Color(0xFF6854C5)

@Composable
internal fun ScoreCard(scores: Map<LocalDate, NutritionScore>, date: LocalDate, hasPlan: Boolean, show: () -> Unit) {
    val week = remember(scores, date) { (6L downTo 0L).map { scores[date.minusDays(it)]?.value?.toDouble() } }
    Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button, onClick = show)
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Nutrition score", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Text(scores[date]?.value?.toString() ?: "No data", style = HeadingNumber.copy(fontSize = 24.sp),
                color = Palette.textPrimary)
            Text(if (hasPlan) "Goal match" else "Set macro goals first",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (week.any { it != null }) TrendSparkline(week, ScoreInk, Modifier.width(90.dp).height(46.dp))
        Chevron()
    }
}

@Composable
internal fun ScoreHistory(
    scores: Map<LocalDate, NutritionScore>, date: LocalDate, hasPlan: Boolean,
    open: (LocalDate) -> Unit, change: (NutritionTab) -> Unit,
) {
    var period by rememberHistoryPeriod(date)
    val points = remember(scores, period) {
        TrendBuckets.of((0L until period.span.days).map { offset ->
            val day = period.start.plusDays(offset)
            day to scores[day]?.value?.toDouble()
        })
    }
    val available = remember(scores, period) { scores.filterKeys { it in period.start..period.end } }
    var selected by rememberSaveable(period, points) { mutableStateOf(points.lastOrNull { it.value != null }?.start) }
    val point = points.firstOrNull { it.start == selected }
    val focus = point?.start ?: period.end
    val end = focus.plusDays((point?.days ?: 1) - 1L)
    val logged = remember(available, focus, end) { available.keys.filter { it in focus..end }.maxOrNull() }
    val label = DateTimeFormatter.ofPattern("d MMM yyyy")
    val first = remember(scores, date) { minOf(date, scores.keys.minOrNull() ?: date) }
    Column(Modifier.fillMaxWidth().background(Palette.background).navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 18.dp)
            .padding(top = 6.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).clickable(enabled = logged != null, role = Role.Button,
                    onClickLabel = "Open food log") { logged?.let(open) }) {
                    Text(point?.value?.roundToInt()?.toString() ?: "No data",
                        style = HeadingNumber.copy(fontSize = if (point?.value == null) 30.sp else 39.sp,
                            fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dateText = if (end == focus) label.format(focus) else
                            focus.format(DateTimeFormatter.ofPattern("d MMM")) + " – " + label.format(end)
                        Text(dateText, Modifier.weight(1f, fill = false), color = Palette.textSecondary,
                            style = MaterialTheme.typography.labelLarge)
                        if (logged != null) Chevron()
                    }
                }
                if (point?.value != null) Text(if (end == focus) "Goal match" else "Weekly average",
                    color = ScoreInk, style = MaterialTheme.typography.labelLarge)
            }
            NutritionTabs(NutritionTab.Score, change)
            if (available.isNotEmpty()) {
                SmoothTrendChart(points, ScoreInk, { it.roundToInt().toString() }, focus, { selected = it },
                    Modifier.height(240.dp).semantics {
                        contentDescription = "Nutrition score by date"
                        stateDescription = point?.value?.let { "${it.roundToInt()} of 100" } ?: "No data"
                        val index = points.indexOfFirst { it.start == focus }
                        if (index >= 0) {
                            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..points.lastIndex.toFloat(), points.size - 2)
                            setProgress {
                                val next = it.roundToInt().coerceIn(points.indices)
                                selected = points[next].start
                                next != index
                            }
                        }
                    })
            } else Box(Modifier.fillMaxWidth().height(128.dp), contentAlignment = Alignment.Center) {
                Text(if (!hasPlan) "Set protein, carb and fat goals to see a score." else "No meals with macros in this period.",
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            HistoryPeriodControls(period, first, maxOf(date, LocalDate.now()), HistoryColors()) { period = it }
        }
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (available.isNotEmpty()) {
                val breakdown = remember(available) {
                    listOf(0..33, 34..66, 67..100).map { band -> available.values.count { it.value in band } }
                }
                Text("Nutrition breakdown", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                val colors = listOf(Color(0xFFE495C1), Color(0xFF90B0FA), Color(0xFF9381EE))
                Row(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    breakdown.forEachIndexed { i, n ->
                        if (n > 0) Spacer(Modifier.weight(n.toFloat()).fillMaxHeight().background(
                            Brush.verticalGradient(listOf(colors[i].copy(alpha = .68f), colors[i]))))
                    }
                }
                listOf("0–33", "34–66", "67–100").forEachIndexed { i, range ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Spacer(Modifier.size(9.dp).background(colors[i], CircleShape))
                        Text(range, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        val n = breakdown[i]
                        Text(if (n == 1) "1 day" else "$n days", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                }
                val latest = available.keys.max()
                val changes = remember(scores, latest) { scoreChanges(scores, latest) }
                Column(Modifier.padding(top = 8.dp)) {
                    Text("Trend analysis", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text("7-day average · " + label.format(latest), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    changes.forEach { row ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${row.days} days", Modifier.weight(1f), color = Palette.textSecondary)
                            Text(row.delta?.let { if (it > 0) "+$it" else it.toString() } ?: "—",
                                Modifier.weight(.7f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            if (row.delta != null) TrendSparkline(row.trend, ScoreInk, Modifier.weight(1f).height(32.dp))
                            else Spacer(Modifier.weight(1f).height(1.dp).background(Palette.divider))
                        }
                    }
                }
            }
            ChartNote("How scores work", "Scores compare logged foods with your current goals. The macro split and each reported limit for sodium or added sugars count equally. Changes compare complete 7-day averages. Missing days stay blank.")
        }
    }
}
