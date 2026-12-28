package dev.watchtracker.data.records

import java.time.LocalDate
import java.util.UUID

enum class RecordKind(val label: String) {
    LAB("Lab report"), IMAGING("Imaging report"), MEDICATION("Medication"), OTHER("Other");

    companion object {
        fun fromStorage(value: String) = entries.find { it.name == value } ?: LAB
    }
}

/** Distinct from LabReport so a missing date or unconfirmed value cannot feed health trends. */
internal data class RecordDraft(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val date: LocalDate?,
    val kind: RecordKind,
    val summary: String,
    val markers: List<LabMarker>,
    val pages: Int,
    val importedAt: Long = System.currentTimeMillis(),
) {
    fun confirm(): LabReport {
        val confirmedDate = requireNotNull(date)
        require(!confirmedDate.isAfter(LocalDate.now()) && title.isNotBlank())
        require(if (kind == RecordKind.LAB) markers.isNotEmpty() else markers.isEmpty() && summary.isNotBlank())
        val report = LabReport(id, confirmedDate, title.trim(), markers, added = importedAt,
            kind = kind, summary = summary.trim(), pages = pages)
        return listOf(report).updateValues(report, markers).single()
    }
}

internal fun LabReport.matchesRecordQuery(term: String) =
    lab.contains(term, true) || kind.label.contains(term, true) || summary.contains(term, true) ||
        markers.any { it.name.contains(term, true) || it.category.contains(term, true) }
