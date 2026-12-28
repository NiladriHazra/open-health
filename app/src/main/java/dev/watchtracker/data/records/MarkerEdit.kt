package dev.watchtracker.data.records

/** Resolve a displayed value to its originating report, even with duplicate names on the same day. */
internal data class MarkerEdit(val report: LabReport, val index: Int?) {
    val original: LabMarker? get() = index?.let { report.markers[it] }

    fun apply(reports: List<LabReport>, replacement: LabMarker?): List<LabReport> {
        val target = reports.singleOrNull { it.id == report.id }
            ?: error("The report was removed. Reopen your lab results.")
        require(target == report) { "This report changed. Reopen it before editing." }
        if (replacement != null) {
            require(replacement.value.isFinite() && replacement.low?.isFinite() != false &&
                replacement.high?.isFinite() != false) { "Enter a valid number." }
            require(replacement.name.isNotBlank()) { "Add a biomarker name." }
            require(replacement.low == null || replacement.high == null || replacement.low < replacement.high) {
                "Check the lower and upper limits."
            }
            require(target.markers.withIndex().none { (i, item) ->
                i != index && item.name.equals(replacement.name, true)
            }) { "This report already has that biomarker." }
        }
        val markers = target.markers.toMutableList()
        when {
            index == null -> markers.add(requireNotNull(replacement))
            replacement == null -> markers.removeAt(index)
            else -> markers[index] = replacement.copy(pinOrder = original?.pinOrder)
        }
        return reports.mapNotNull {
            when {
                it.id != target.id -> it
                markers.isEmpty() -> null
                else -> it.copy(markers = markers)
            }
        }
    }
}

internal fun List<LabReport>.latestMarkers() = sortedByDescending { it.date }
    .flatMap { report -> report.markers.indices.map { MarkerEdit(report, it) } }
    .distinctBy { it.original!!.name.lowercase() }

internal fun List<LabReport>.pinnedLabels() = latestMarkers().map { it.original!! }
    .filter { it.pinOrder != null }.sortedBy { it.pinOrder }.map { it.name }

/** Pin every occurrence so deleting a newer report restores the previous pinned result. */
internal fun List<LabReport>.withPins(labels: List<String>): List<LabReport> {
    val order = labels.mapIndexed { index, label -> label.lowercase() to index }.toMap()
    return map { report ->
        report.copy(markers = report.markers.map { it.copy(pinOrder = order[it.name.lowercase()]) })
    }
}

/** A batch edit must still refer to the same report and marker order at commit time. */
internal fun List<LabReport>.updateValues(report: LabReport, values: List<LabMarker>): List<LabReport> {
    require(singleOrNull { it.id == report.id } == report) { "Report changed. Reopen it to edit." }
    require(values.size == report.markers.size)
    values.forEachIndexed { i, value ->
        val old = report.markers[i]
        require(value.name == old.name && value.category == old.category && value.pinOrder == old.pinOrder)
        require(value.value.isFinite() && value.low?.isFinite() != false && value.high?.isFinite() != false)
        require(value.low == null || value.high == null || value.low < value.high)
    }
    return map { if (it.id == report.id) it.copy(markers = values.toList()) else it }
}
