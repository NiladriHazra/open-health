package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.PeakOxygenPercentiles
import dev.watchtracker.domain.workout.ReferenceSex
import dev.watchtracker.domain.workout.TreadmillAgeBand
import dev.watchtracker.domain.workout.treadmillReference
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

@Composable
internal fun OxygenRangesSheet(
    points: List<Pair<LocalDate, Double>>,
    estimated: Boolean,
    startOnReference: Boolean = false,
    initialAge: TreadmillAgeBand? = null,
    initialSex: ReferenceSex? = null,
    close: () -> Unit,
) {
    var reference by rememberSaveable { mutableStateOf(startOnReference) }
    var age by rememberSaveable { mutableStateOf(initialAge) }
    var sex by rememberSaveable { mutableStateOf(initialSex) }
    FitnessSheet(if (estimated && !reference) "Estimated VO₂ max range" else "VO₂ max ranges", close) {
        Segmented(listOf("Personal", "Reference"), if (reference) 1 else 0, { reference = it == 1 },
            Modifier.fillMaxWidth())
        if (reference) {
            TreadmillReference(age, sex, { age = it }, { sex = it })
        } else {
            SoftCard { OxygenRange(points, estimated, expanded = true) }
            if (!estimated) Text("Device readings may be estimates.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}

/** This view has no personal readings or profile. Selections last only while the sheet is open. */
@Composable
private fun TreadmillReference(
    age: TreadmillAgeBand?, sex: ReferenceSex?,
    selectAge: (TreadmillAgeBand) -> Unit, selectSex: (ReferenceSex) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("US treadmill reference", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text("Labs measured peak oxygen uptake (VO₂peak) on a treadmill. Watch and run estimates can differ.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ReferenceChoice("Age group", age, TreadmillAgeBand.entries, { it.label }, Modifier.weight(1f), selectAge)
        ReferenceChoice("Sex", sex, ReferenceSex.entries, { it.label }, Modifier.weight(1f), selectSex)
    }
    val values = treadmillReference(age, sex)
    if (values == null) {
        Text("Choose an age group and sex to see the study results. Your profile stays unchanged.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    } else {
        ReferenceChart(values)
        if (age == TreadmillAgeBand.EIGHTIES) {
            Text("The 80–89 group had fewer participants than the other age groups.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
    ReferenceSource()
}

@Composable
private fun <T> ReferenceChoice(
    title: String, value: T?, choices: List<T>, label: (T) -> String, modifier: Modifier, select: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(modifier) {
        Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
            .clickable(role = Role.Button, onClickLabel = "Choose ${title.lowercase()}") { expanded = true }
            .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                Text(value?.let(label) ?: "Choose", style = MaterialTheme.typography.titleSmall)
            }
            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Palette.textSecondary)
        }
        GlassMenu(expanded, { expanded = false }) {
            choices.forEach { option ->
                GlassMenuItem(label(option), { select(option); expanded = false }, selected = option == value)
            }
        }
    }
}

// A common zero-based scale keeps bar lengths comparable when switching study groups.
private val chartMaximum = TreadmillAgeBand.entries.maxOf { maxOf(it.men.p80, it.women.p80) }

@Composable
private fun ReferenceChart(values: PeakOxygenPercentiles) {
    SoftCard(shape = RoundedCornerShape(20.dp)) {
        Text("Middle 60% of the group", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Text("${oxygenText(values.p20)}–${oxygenText(values.p80)}", style = headingStyle(34.sp),
            modifier = Modifier.semantics { heading() })
        Text("Peak oxygen uptake in mL/kg/min", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Palette.divider)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Percentile", color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
            Text("mL/kg/min", color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
        }
        for ((percentile, value) in listOf(80 to values.p80, 60 to values.p60, 40 to values.p40, 20 to values.p20)) {
            val number = oxygenText(value)
            Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).clearAndSetSemantics {
                contentDescription = "${percentile}th percentile, $number milliliters per kilogram per minute"
            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${percentile}th", style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                Box(Modifier.weight(1f).height(9.dp).clip(RoundedCornerShape(50)).background(FitInk.cardio.copy(.12f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((value / chartMaximum).toFloat())
                        .background(FitInk.cardio, RoundedCornerShape(50)))
                }
                Text(number, textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
            }
        }
        Text("About 80% of this group measured ${oxygenText(values.p80)} mL/kg/min or less.",
            modifier = Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

@Composable
private fun ReferenceSource() {
    val browser = LocalUriHandler.current
    var unavailable by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open FRIEND study") {
        unavailable = runCatching { browser.openUri("https://doi.org/10.1016/j.mayocp.2021.08.020") }.isFailure
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("FRIEND study · 2022 · Table 3", style = MaterialTheme.typography.titleSmall)
            Text("Kaminsky et al. · 16,278 treadmill tests", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (unavailable) Text("DOI 10.1016/j.mayocp.2021.08.020", style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp), tint = Palette.accent)
    }
}
