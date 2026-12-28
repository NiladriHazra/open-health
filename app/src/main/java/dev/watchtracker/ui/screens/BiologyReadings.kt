package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.Box
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import dev.watchtracker.ui.components.TrendSparkline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.*
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.util.Locale

/** These keys mirror the physiological markers computed in BioAgeReports. */
internal fun AgeGroup.unavailable(markers: List<AgeMarker>): List<String> {
    val names = when (this) {
        AgeGroup.SLEEP -> mapOf("asleep" to "Time asleep", "consistency" to "Sleep consistency")
        AgeGroup.ACTIVITY -> mapOf("steps" to "Step count", "z23" to "Zones 2–3", "z45" to "Zones 4–5", "strength" to "Strength training")
        AgeGroup.FITNESS -> mapOf("vo2" to "VO₂ max", "rhr" to "Resting heart rate", "hrv" to "HRV")
        AgeGroup.LIFESTYLE -> mapOf("fat" to "Body fat", "stress" to "Daytime stress")
        AgeGroup.BLOOD -> return emptyList()
    }
    return names.filterKeys { key -> markers.none { it.key == key } }.values.toList()
}

internal fun BioAgeReport.completeGroups() = AgeGroup.entries.map { group ->
    groups.firstOrNull { it.group == group } ?: AgeGroupResult(group, emptyList())
}

private val labTypes = listOf("HbA1c", "Glucose", "LDL", "HDL", "Triglycerides", "CRP", "Vitamin D", "Total cholesterol")

/** Lab results that could still be added, by the names people know them by. */
private fun missingLabs(blood: List<AgeMarker>) = labTypes.filterNot { type -> blood.any { marker ->
    val name = marker.name.lowercase()
    when (type) {
        "Total cholesterol" -> "cholesterol" in name && "ldl" !in name && "hdl" !in name
        "Triglycerides" -> "triglycer" in name
        else -> type.lowercase() in name
    }
} }

private fun AgeGroup.tint() = when (this) {
    AgeGroup.SLEEP -> Color(0xFF7B6CF0)
    AgeGroup.ACTIVITY -> Color(0xFFF0653A)
    AgeGroup.FITNESS -> Color(0xFFE8556A)
    AgeGroup.LIFESTYLE -> Color(0xFFE8A026)
    AgeGroup.BLOOD -> Color(0xFFC93F56)
}

/**
 * What the estimate used, with its values, then what would raise the confidence. Everything
 * missing sits together with how to add it, so nothing reads as a column of blanks.
 */
@Composable
internal fun AgeCoverageDetails(report: BioAgeReport, add: () -> Unit) {
    if (report.markers.isNotEmpty()) {
        Text("In your estimate", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 6.dp)) {
            report.markers.chunked(2).forEachIndexed { i, pair ->
                if (i > 0) HorizontalDivider(color = Palette.divider)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    pair.forEach { marker ->
                        Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            dev.watchtracker.ui.workout.GlyphTile(marker.group.icon(), marker.group.tint(), 30.dp)
                            Column {
                                Text(marker.display, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
                                Text(marker.name + if (marker.estimated) " (est.)" else "", style = MaterialTheme.typography.labelMedium,
                                    color = Palette.textSecondary, maxLines = 2)
                            }
                        }
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
    val labs = missingLabs(report.markers.filter { it.group == AgeGroup.BLOOD })
    val gaps = report.completeGroups().filterNot { it.group == AgeGroup.BLOOD }
        .map { it.group to it.group.unavailable(it.markers) }.filter { it.second.isNotEmpty() }
    if (gaps.isEmpty() && labs.isEmpty()) return
    Text("Raise your confidence", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).padding(horizontal = 16.dp, vertical = 4.dp)) {
        gaps.forEachIndexed { i, (group, names) ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 48.dp), color = Palette.divider)
            Gap(group, when (group) {
                AgeGroup.SLEEP -> "Wear your watch to bed"
                AgeGroup.ACTIVITY -> "Carry your phone or watch"
                AgeGroup.FITNESS -> "Record heart rate and runs"
                else -> "Log this in Biology"
            }, "Adds " + names.joinToString(", ") { if (it == "HRV" || it.startsWith("VO")) it else it.replaceFirstChar(Char::lowercase) })
        }
        if (labs.isNotEmpty()) {
            if (gaps.isNotEmpty()) HorizontalDivider(Modifier.padding(start = 48.dp), color = Palette.divider)
            Gap(AgeGroup.BLOOD, "Add lab results", labs.take(3).joinToString(", ") + if (labs.size > 3) " and ${labs.size - 3} more" else "", add)
        }
    }
}

@Composable
private fun Gap(group: AgeGroup, title: String, detail: String, add: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        dev.watchtracker.ui.workout.GlyphTile(group.icon(), group.tint(), 36.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        if (add != null) dev.watchtracker.ui.components.CardPill("Add", add, quiet = true)
    }
}

/** Use only dated observations. An estimated fitness marker is not a measured VO₂ max. */
internal fun measuredBiomarkers(state: UiState): List<BodyLine> {
    val raw = state.raw ?: return emptyList()
    val body = Body.summarise(raw)
    val one: (Double) -> String = { "%.1f".format(Locale.US, it) }
    fun line(name: String, unit: String, color: Color, pairs: List<Pair<java.time.LocalDate, Double>>): BodyLine? {
        val sorted = pairs.filter { it.second.isFinite() }.sortedBy { it.first }
        val last = sorted.lastOrNull() ?: return null
        return BodyLine(name, last.second, unit, last.first, sorted, color, one)
    }
    val vo2 = raw.vo2max.filter { it.value.isFinite() && it.value > 0 }.sortedBy { it.time }
        .associate { it.time.atZone(raw.zone).toLocalDate() to it.value }.toList()
    return listOfNotNull(
        line("HRV", "ms", AgeInk.younger, state.days.mapNotNull { day -> day.hrv?.let { day.date to it } }),
        line("Resting HR", "bpm", AgeInk.older, state.days.mapNotNull { day -> day.restingHr?.takeUnless { day.restingHrEstimated }?.let { day.date to it.toDouble() } }),
        line("Weight", "kg", Color(0xFF927AE3), body.weightKg?.history.orEmpty()),
        line("Lean mass", "kg", AgeInk.younger, body.leanMassKg?.history.orEmpty()),
        line("Body fat", "%", AgeInk.older, body.bodyFatPct?.history.orEmpty()),
        line("VO₂ max", "ml/kg/min", dev.watchtracker.ui.workout.FitInk.good, vo2),
    )
}

internal val measuredLabels = listOf("HRV", "Resting HR", "Weight", "Lean mass", "Body fat", "VO₂ max")

@Composable
internal fun BiologyReadings(
    state: UiState, startList: Boolean = false, initialPins: List<String> = emptyList(),
) {
    val raw = state.raw ?: return
    val lines = remember(raw, state.days) { measuredBiomarkers(state) }
    val context = LocalContext.current
    val preview = LocalLabPreview.current != null
    val prefs = remember(context, preview) { if (preview) null else context.getSharedPreferences("biology", 0) }
    var pins by remember(prefs) {
        mutableStateOf(BiomarkerPins.restore(prefs?.getString("measurement_pins", null) ?: initialPins.joinToString("|"), measuredLabels))
    }
    var compact by rememberSaveable { mutableStateOf(startList || prefs?.getBoolean("measurement_list", false) == true) }
    var editPins by rememberSaveable { mutableStateOf(false) }
    if (lines.isEmpty() && pins.labels.isEmpty()) return
    if (editPins) PinEditor(measuredLabels, pins, close = { editPins = false }) { updated ->
        pins = updated
        prefs?.edit()?.putString("measurement_pins", updated.labels.joinToString("|"))?.apply()
        editPins = false
    }
    var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    lines.firstOrNull { it.label == selected }?.let { line ->
        if (line.label == "VO₂ max") {
            dev.watchtracker.ui.workout.OxygenHistorySheet(line.history) { selected = null }
        } else BodyHistorySheet(line, raw.activity) { selected = null }
    }
    @Composable fun tile(line: BodyLine, modifier: Modifier, wide: Boolean) {
        MiniTile(line.label, line.format(line.value), line.unit, line.changeLine() ?: "One reading",
            modifier, reading = line, wide = wide) { selected = line.label }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Body", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            GlassTextButton({ editPins = true }) { Text("Edit pins") }
            IconButton({
                compact = !compact
                prefs?.edit()?.putBoolean("measurement_list", compact)?.apply()
            }) {
                Icon(if (compact) Icons.Outlined.GridView else Icons.Outlined.ViewList,
                    if (compact) "Show cards" else "Show list", tint = Palette.textSecondary)
            }
        }
        val byName = lines.associateBy { it.label }
        if (pins.labels.isNotEmpty()) {
            Text("Pinned", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            pins.labels.forEach { name -> ReadingRow(name, byName[name]) { selected = name } }
        }
        // HRV and resting HR have their own cards in the trends below, so only a pin repeats them here.
        val rest = measuredLabels.filterNot { it in pins.labels || it == "HRV" || it == "Resting HR" }
        if (compact) {
            rest.forEach { name -> ReadingRow(name, byName[name]) { selected = name } }
        } else {
            val groups = listOf(listOf("Weight"), listOf("Lean mass", "Body fat"), listOf("VO₂ max"))
            // Weight, lean mass and fat come from one weigh-in, so they share a card when they agree.
            val body = listOf("Weight", "Lean mass", "Body fat").map { name -> byName[name]?.takeIf { name in rest } }
            val share = bodyShare(body[0], body[1], body[2])
            if (share != null) BodyComposition(body[0]!!, body[1]!!, body[2]!!, share, state.profile?.sex ?: dev.watchtracker.domain.Sex.UNSPECIFIED) { selected = it }
            groups.filterNot { share != null && it.first() != "VO₂ max" }.forEach { names ->
                val pair = names.filter { it in rest }.mapNotNull(byName::get)
                if (pair.size == 1) tile(pair.first(), Modifier.fillMaxWidth(), true)
                else if (pair.size == 2) ProfilePair({ tile(pair.first(), it, false) }, { tile(pair.last(), it, false) })
            }
        }
    }
}

@Composable
private fun ReadingRow(name: String, line: BodyLine?, open: () -> Unit) {
    val action = if (line == null) Modifier else Modifier.clickable(role = Role.Button, onClick = open)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface).then(action)
        .padding(horizontal = 15.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(if (line == null) "No readings" else "${line.format(line.value)} ${line.unit}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (line != null) {
            val values = remember(line) { line.history.takeLast(14).map { it.second } }
            TrendSparkline(values, line.color, Modifier.width(82.dp).height(32.dp))
            dev.watchtracker.ui.components.CardArrow()
        }
    }
}
