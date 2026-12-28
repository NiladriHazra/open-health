package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.ui.theme.Palette
import java.time.Duration

@Composable
internal fun CompletedSets(sets: List<LoggedSet>, measure: Measure?) {
    val weight = measure == Measure.WEIGHT_REPS || sets.any { it.weightKg > 0 }
    val timed = sets.any { it.timedRestSec != null }
    val reps = if (measure == Measure.SECONDS) "Time" else "Reps"
    val style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
    val header = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Size numeric columns from the displayed values. Large type can move rest below the row.
    val required = remember(measurer, sets, measure, weight, style, header, density) {
        fun width(label: String, values: List<String>) = with(density) {
            val title = measurer.measure(label, header).size.width
            val widest = values.distinct().maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
            maxOf(title, widest).toDp() + 2.dp
        }
        val load = if (weight) width("Weight", sets.map { "${kg(it.weightKg)} kg" }) / 1.3f else 0.dp
        val amount = width(reps, sets.map {
            if (measure == Measure.SECONDS) clock(Duration.ofSeconds(it.reps.toLong())) else it.reps.toString()
        })
        val rest = width("Rest", sets.mapNotNull { it.timedRestSec?.let { seconds -> clock(Duration.ofSeconds(seconds.toLong())) } })
        maxOf(load, amount, rest) * (if (weight) 3.3f else 2f) + if (weight) 54.dp else 48.dp
    }
    val rows = @Composable { rests: Boolean ->
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val style = MaterialTheme.typography.labelMedium
            Text("Set", Modifier.width(36.dp), style = style, color = Palette.textSecondary)
            if (weight) Text("Weight", Modifier.weight(1.3f), style = style, color = Palette.textSecondary)
            Text(reps, Modifier.weight(1f), style = style, color = Palette.textSecondary)
            if (rests) Text("Rest", Modifier.weight(1f), style = style, textAlign = TextAlign.End, color = Palette.textSecondary)
        }
        sets.forEach { set ->
            val rest = set.timedRestSec?.let { clock(Duration.ofSeconds(it.toLong())) }
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val ink = if (set.warmup) Palette.warning else Palette.textSecondary
                Text(set.type.mark.ifEmpty { (set.setIndex + 1).toString() }, Modifier.width(36.dp), style = style, color = ink)
                if (weight) Text(if (set.weightKg > 0) "${kg(set.weightKg)} kg" else "–",
                    Modifier.weight(1.3f), style = style, color = Palette.textPrimary)
                Text(if (measure == Measure.SECONDS) clock(Duration.ofSeconds(set.reps.toLong())) else set.reps.toString(),
                    Modifier.weight(1f), style = style, color = Palette.textPrimary)
                if (rests) Text(rest ?: "–", Modifier.weight(1f), style = style, color = Palette.textPrimary, textAlign = TextAlign.End)
            }
            if (!rests && rest != null) {
                Text("Rest $rest", Modifier.padding(start = 42.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showRestColumn = timed && maxWidth >= required
        Column { rows(showRestColumn) }
    }
}
