package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.padding
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.standing
import dev.watchtracker.ui.components.usualRange
import dev.watchtracker.ui.components.RangeLine
import dev.watchtracker.ui.components.StandingLabel
import dev.watchtracker.ui.components.Better
import dev.watchtracker.ui.components.RangeInk
import dev.watchtracker.ui.components.CardHeading
import dev.watchtracker.ui.food.softCard
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.MetricHistory
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.screens.Detail
import dev.watchtracker.ui.screens.MetricDetailSheet
import dev.watchtracker.ui.screens.categoryReadings
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Use the same percent scale as All Categories. An absent day stays empty, even at the end. */
@Composable
internal fun TrainingStrain(days: List<DayMetrics>, today: LocalDate) {
    val metrics = categoryReadings.getValue(Detail.STRAIN)
    val readings = remember(days, today) {
        val byDate = days.associateBy { it.date }
        (29L downTo 0L).map { ago ->
            byDate[today.minusDays(ago)]?.let(metrics.first().pick)?.takeIf { it.isFinite() && it in 0.0..100.0 }
        }
    }
    val last = readings.indexOfLast { it != null }
    if (last < 0) return
    val average = remember(readings) { readings.filterNotNull().takeIf { it.size > 1 }?.average() }
    val format = remember { DateTimeFormatter.ofPattern("d MMM") }
    val date = today.minusDays((readings.lastIndex - last).toLong())
    var showing by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(10.dp))
    // Today is still filling up, so it isn't judged against whole days.
    val partial = date == today
    val range = remember(readings) { usualRange(readings.take(last).filterNotNull()) }
    val standing = standing(readings[last]!!, range, partial)
    val reveal = rememberReveal()
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    Column(Modifier.fillMaxWidth().softCard()
        .clickable(role = Role.Button) { showing = true }.padding(16.dp)) {
        CardHeading(Icons.Outlined.Speed, "Strain score") { Chevron() }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${readings[last]!!.roundToInt()}%", style = headingStyle(32.sp), color = Palette.textPrimary)
                StandingLabel(standing, Better.NEITHER)
                Text(listOfNotNull((if (partial) "Today" else date.format(format)).takeUnless { partial },
                    average?.let { "avg ${it.roundToInt()}%" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            RangeLine(readings, range, Better.NEITHER, Modifier.weight(1f).height(84.dp), partial) { reveal.value }
        }
    }
    if (showing) {
        MetricDetailSheet("Strain score", { showing = false }) {
            MetricHistory(metrics, days, today, card = false)
        }
    }
}
