package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.ManualPressureStore
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.domain.*
import dev.watchtracker.ui.theme.Palette

/** Use the same report builder with a synthetic wearable feed. No lab files or saved answers. */
@Composable
internal fun BiologyReview(sample: UiState, route: String, close: () -> Unit) {
    val state = remember(sample, route) {
        val source = requireNotNull(sample.raw)
        when (route) {
            "history-comparison", "history-what-if", "history-what-if-same", "history-what-if-higher" -> {
                val report = requireNotNull(sample.bioReport)
                val age = report.chronological
                val illustrative = when (route) {
                    "history-what-if-same" -> report.copy(biological = age.toDouble())
                    "history-what-if-higher" -> report.copy(biological = age + 3.2)
                    else -> report
                }
                sample.copy(profile = sample.profile.copy(birthDate = report.asOf.minusYears(age.toLong()).minusMonths(2)),
                    bioReport = illustrative)
            }
            "partial", "confidence", "sleep-empty", "history-empty" -> {
                val days = sample.days.takeLast(if (route == "history-empty") 5 else 20)
                    .map { it.copy(sleep = null, hrv = null, restingHr = null, steps = 4400L) }
                val raw = source.copy(sleep = emptyList(), hrv = emptyList(), restingHr = emptyList(), bodyFatPct = emptyList())
                sample.copy(days = days, raw = raw, bioReport = BioAgeReports.build(days, raw, sample.settings.age))
            }
            "weight", "readings-list", "readings-pinned" -> {
                val times = source.weightKg.takeLast(8).map { it.time }
                sample.copy(raw = source.copy(
                    vo2max = times.mapIndexed { i, time -> TimedValue(time, 31.8 + i / 10.0) },
                    leanMassKg = times.mapIndexed { i, time -> TimedValue(time, 55.1 + i / 10.0) },
                ))
            }
            else -> sample
        }
    }
    val report = requireNotNull(state.bioReport)
    var labs by remember { mutableStateOf(false) }
    var marker by remember { mutableStateOf<AgeMarker?>(null) }
    CompositionLocalProvider(LocalLabPreview provides remember { HealthRecordStore.preview() },
        LocalPressureLog provides remember { ManualPressureStore(null) }) {
        Box(Modifier.fillMaxSize().background(Palette.background)) {
            when (route) {
                "habits", "smoking", "drinks", "one" -> BioAgeGuide(report,
                    initialPage = when (route) { "habits" -> 2; "smoking" -> 3; else -> 4 },
                    initialHabits = AgeHabits(false, if (route == "one") 1 else 0), saveNotes = {}, close = close)
                "history", "history-empty", "history-year", "history-comparison", "history-what-if",
                "history-what-if-same", "history-what-if-higher", "history-what-if-missing" -> BioAgeHistory(state, report,
                    initialEmpty = route == "history-empty", initialWindow = if (route == "history-year") 2 else 0,
                    openResources = route == "history-comparison" || route.startsWith("history-what-if"),
                    openIllustration = route.startsWith("history-what-if"), close = close)
                "preparing" -> Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.Center) { AgePreparation(report) }
                "confidence" -> ConfidenceSheet(report, { labs = true }, onDismiss = close)
                "partial" -> TrendsScreen(state, {}, {}, 0.dp)
                else -> Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (route in setOf("weight", "readings-list", "readings-pinned")) {
                        BiologyReadings(state, startList = route != "weight",
                            initialPins = if (route == "readings-pinned") listOf("VO₂ max") else emptyList())
                        state.raw?.let { PressureLogCard(it.bloodPressure, it.zone) }
                    } else {
                        Text("Age Biomarkers", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        report.completeGroups().forEach { group ->
                            AgeGroupCard(group, expanded = group.group == AgeGroup.SLEEP,
                                onLabs = { labs = true }) { marker = it }
                        }
                    }
                }
            }
            if (labs) HealthRecordsSheet { labs = false }
            marker?.let { AgeMarkerSheet(report, it) { marker = null } }
        }
    }
}
