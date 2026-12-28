package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.ManualPressureStore
import dev.watchtracker.data.ReplyFile
import dev.watchtracker.data.records.*
import dev.watchtracker.domain.BloodPressure
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** No account, device records, network or file system access. */
@Composable
internal fun RecordsReview(section: String, close: () -> Unit) = key(section) {
    if (section.startsWith("FILES")) {
        val replies = remember {
            val stamp = System.currentTimeMillis()
            if (section == "FILES_EMPTY") emptyList() else listOf(
                ReplyFile("one", "Sleep this week", stamp, """```chart
{"title":"Sleep this week","type":"line","unit":"h","labels":["Mon","Tue","Wed","Thu","Fri"],"values":[6.5,7,6.8,7.5,8]}
```"""),
                ReplyFile("two", "Wind-down routine", stamp, """```sketch
{"title":"Wind-down routine","alt":"Read, dim the lights, then sleep.","marks":[{"box":[6,48,84,50]},{"text":"Read","at":[48,73]},{"arrow":[94,73,116,73]},{"box":[120,48,96,50],"ink":"accent"},{"text":"Dim lights","at":[168,73]},{"arrow":[220,73,242,73]},{"oval":[246,48,84,50]},{"text":"Sleep","at":[288,73]}]}
```"""),
            )
        }
        AtomFiles(Palette.accent, replies, section == "FILES_OPEN", close)
    } else if (section.startsWith("PRESSURE")) {
        val sample = remember { if (section == "PRESSURE_SAVED") BloodPressure(Instant.now().minusSeconds(120), 118.0, 76.0) else null }
        val pressure = remember { ManualPressureStore(null).apply { if (sample != null) replace(null, sample) } }
        CompositionLocalProvider(LocalPressureLog provides pressure) {
            PressureLogCard(emptyList(), ZoneId.systemDefault(), startAdding = sample == null, initialSaved = sample)
        }
    } else {
        val store = remember {
            HealthRecordStore.preview().apply {
                if (section != "EMPTY" && section != "IMPORT_MENU") {
                    val today = LocalDate.now()
                    add(LabReport("sample-one", today.minusDays(5), "Metabolic panel", listOf(
                        LabMarker("Calcium", 9.6, "mg/dL", 8.8, 10.3, "Metabolic"),
                        LabMarker("Magnesium", 2.1, "mg/dL", 1.5, 2.5, "Metabolic"),
                        LabMarker("Total cholesterol", 178.0, "mg/dL", null, 199.0, "Lipids"),
                        LabMarker("HDL cholesterol", 55.0, "mg/dL", null, null, "Lipids"),
                        LabMarker("Triglycerides", 119.0, "mg/dL", null, 150.0, "Lipids"),
                        LabMarker("Sodium", 139.0, "mmol/L", 135.0, 145.0, "Metabolic"),
                    )))
                    add(LabReport("sample-two", if (section == "CURRENT") today.minusMonths(1) else today.minusMonths(9),
                        "Chemistry panel", listOf(
                            LabMarker("Albumin", 4.1, "g/dL", 3.5, 5.2, "Liver"),
                            LabMarker("Creatinine", .91, "mg/dL", null, null, "Kidney"),
                            LabMarker("Glucose", 90.0, "mg/dL", null, null, "Metabolic"),
                        )))
                    if (section in listOf("MEDICATION", "SOURCE_COMPARE", "PANEL", "PANEL_VALUES")) {
                        add(LabReport("med", today.minusDays(4), "Medication administration record", emptyList(),
                            kind = RecordKind.MEDICATION, summary = medicationSample, pages = 2))
                        add(LabReport("panel", today.minusDays(2), "Chemistry panel", reports.value.last().markers + reports.value.first { it.id == "sample-one" }.markers,
                            summary = "The report lists individual measurements from a single blood sample. The laboratory included reference ranges for selected results.", pages = 4))
                    }
                    if (section == "REMOVED") edit(MarkerEdit(reports.value.first(), 1), null)
                    if (section == "UPDATED") updateValues(reports.value.first(), revised(reports.value.first()))
                    val pins = listOf("Calcium", "Magnesium")
                    pin(if (section == "PINNED") pins + "Albumin" else pins)
                }
            }
        }
        val report = remember { store.reports.value.firstOrNull() }
        val sample = remember {
            when (section) {
                "IMAGING", "SOURCE_PAGES" -> SourceSample(recordSamplePages(false), section == "SOURCE_PAGES")
                "MEDICATION", "SOURCE_COMPARE" -> SourceSample(recordSamplePages(true), section == "SOURCE_COMPARE")
                else -> null
            }
        }
        val nav = remember {
            RecordNavigation().apply {
                adding = section == "ADD"
                importMenu = section == "IMPORT_MENU"
                if (section in listOf("IMPORTING", "IMPORT_QUEUE")) {
                    importSize = 4
                    importIndex = if (section == "IMPORTING") 1 else 3
                }
                if (section in listOf("READY", "LAB_FILTER", "IMAGING", "SOURCE_PAGES", "IMPORT_QUEUE")) {
                    val imaging = RecordDraft("imaging", "Chest X-ray", null, RecordKind.IMAGING,
                        "The document lists frontal and side views of the chest. No written interpretation is included.", emptyList(), 2)
                    if (sample != null) addDraft(ReadRecord(imaging, sample.pages)) else drafts.add(imaging)
                    drafts.add(RecordDraft("other", "ECG rhythm strip", LocalDate.now().minusDays(3),
                        RecordKind.OTHER, "A rhythm strip with a printed recording date.", emptyList(), 1))
                    if (section == "IMPORT_QUEUE") {
                        drafts.forEachIndexed { i, draft -> importedIds[i + 1] = draft.id }
                    } else {
                        drafts.add(RecordDraft("meds", "Medication administration record", LocalDate.now().minusDays(2),
                            RecordKind.MEDICATION, "Signed morning and evening entries.", emptyList(), 1))
                        drafts.add(RecordDraft("laboratory", "Chemistry panel", LocalDate.now().minusDays(4),
                            RecordKind.LAB, "Blood measurements.", requireNotNull(report).markers, 2))
                    }
                }
                if (section == "LAB_FILTER") kind = RecordKind.LAB
                if (section == "IMAGING" || section == "SOURCE_PAGES") draftId = "imaging"
                if (section == "MEDICATION" || section == "SOURCE_COMPARE") detailId = "med"
                if (section == "PANEL" || section == "PANEL_VALUES") detailId = "panel"
                showValues = section == "PANEL_VALUES"
                older = section == "OLDER" || section == "CURRENT"
                pinning = section == "PINS" || section == "PIN_SELECTED"
                if (section in listOf("DETAIL", "MENU", "REMOVE", "REMOVED", "EDIT", "CHANGED", "UPDATED")) detailId = report?.id
                when (section) {
                    "MENU" -> menu = MarkerEdit(requireNotNull(report), 1)
                    "REMOVE" -> remove = MarkerEdit(requireNotNull(report), 1)
                    "EDIT", "CHANGED" -> batch = report
                    "MANUAL" -> edit(null)
                    "REMOVED" -> notice = "Biomarker removed"
                    "UPDATED" -> notice = "Biomarkers updated"
                }
            }
        }
        val currentSample = sample.takeIf { nav.draftId == "imaging" || nav.detailId == "med" }
        CompositionLocalProvider(LocalLabPreview provides store, LocalSourceSample provides currentSample) {
            if (section == "PINNED" || section == "PIN_LIST") Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)
            ) { LabResultsCard(close) }
            else RecordBrowser(store, nav, close,
                initialPins = if (section == "PIN_SELECTED") BiomarkerPins(listOf("Calcium", "Magnesium", "Albumin")) else null,
                initialValues = if (section == "CHANGED") revised(requireNotNull(report)) else null)
        }
    }
}

private fun revised(report: LabReport) = report.markers.map { if (it.name == "Magnesium") it.copy(value = 2.0) else it }
