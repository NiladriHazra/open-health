package dev.watchtracker.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** WHO adult BMI bands. */
internal enum class BmiCategory(val label: String, val color: Color, val upTo: Double) {
    UNDERWEIGHT("Underweight", Color(0xFF86BEF8), 18.5),
    NORMAL("Normal", Color(0xFF4FB98C), 25.0),
    OVERWEIGHT("Overweight", Color(0xFFF1B53C), 30.0),
    OBESE("Obese", Color(0xFFE8734A), Double.MAX_VALUE),
    ;

    companion object {
        fun of(bmi: Double): BmiCategory = entries.first { bmi < it.upTo }
    }
}

/** Band edges; each band gets a quarter of the bar so the narrow healthy range stays readable. */
private val BmiEdges = listOf(15.0, 18.5, 25.0, 30.0, 40.0)

/** Where [bmi] sits on the bar, 0..1, linear within its band. */
private fun bmiPosition(bmi: Double): Float {
    val v = bmi.coerceIn(BmiEdges.first(), BmiEdges.last())
    val band = (0 until BmiEdges.lastIndex).first { v <= BmiEdges[it + 1] }
    val within = (v - BmiEdges[band]) / (BmiEdges[band + 1] - BmiEdges[band])
    return ((band + within) / BmiEdges.lastIndex).toFloat()
}

/** BMI with its category and a four-band range bar marking where you sit. */
@Composable
internal fun BmiCard(bmi: Double?, at: Instant?, zone: ZoneId, modifier: Modifier = Modifier) {
    ProfileCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("BMI", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                at?.let { Text(dayFormat.format(it.atZone(zone)), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted) }
            }
            if (bmi == null) {
                Text("Not synced yet", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("Add your height and weight.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                return@Column
            }
            val category = BmiCategory.of(bmi)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "%.1f".format(Locale.US, bmi),
                    style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 40.sp),
                    color = Palette.textPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    category.label,
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(category.color.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.textPrimary,
                )
            }
            Spacer(Modifier.height(10.dp))
            BmiBar(bmi)
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                BmiEdges.map { if (it % 1.0 == 0.0) "${it.toInt()}" else "$it" }.forEachIndexed { i, label ->
                    if (i > 0) Spacer(Modifier.weight(1f))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                }
            }
        }
    }
}

@Composable
private fun BmiBar(bmi: Double) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp)) {
        val width = maxWidth
        Row(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BmiCategory.entries.forEach { c ->
                Box(Modifier.weight(1f).height(8.dp).background(c.color.copy(alpha = 0.85f)))
            }
        }
        val f = bmiPosition(bmi)
        Box(
            Modifier
                .offset(x = (width - 16.dp) * f)
                .size(16.dp)
                .clip(CircleShape)
                .background(Color.White)
                .hairline(CircleShape, strength = 2f),
        )
    }
}

/** A measure as the tile shows it: latest value, when it was taken and a daily history. */
internal data class Measure(val label: String, val value: String?, val unit: String, val at: Instant?, val history: List<Double>, val color: Color)

/** Latest reading, its date and a tiny sparkline; "Not synced yet" when there is none. */
@Composable
internal fun MeasureTile(m: Measure, zone: ZoneId, modifier: Modifier = Modifier) {
    ProfileCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(m.color))
                Spacer(Modifier.width(6.dp))
                Text(m.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
                m.at?.let { Text(dayFormat.format(it.atZone(zone)), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted) }
            }
            Spacer(Modifier.height(8.dp))
            if (m.value == null) {
                Text("Not synced yet", style = MaterialTheme.typography.bodyMedium, color = Palette.textMuted)
                Spacer(Modifier.height(28.dp))
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(m.value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.4).sp), color = Palette.textPrimary)
                    if (m.unit.isNotEmpty()) {
                        Spacer(Modifier.width(3.dp))
                        Text(m.unit, Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Sparkline(m.history, m.color, Modifier.fillMaxWidth().height(22.dp))
            }
        }
    }
}

/** One reading stays a single dot rather than implying a flat history. */
@Composable
internal fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier) {
    TrendSparkline(values, color, modifier)
}

/** Last reading per day for the last [days] days, oldest first. */
internal fun dailyHistory(history: List<Pair<LocalDate, Double>>, days: Long = 90): List<Double> {
    val cutoff = history.lastOrNull()?.first?.minusDays(days) ?: return emptyList()
    return history.filter { it.first > cutoff }.map { it.second }
}
