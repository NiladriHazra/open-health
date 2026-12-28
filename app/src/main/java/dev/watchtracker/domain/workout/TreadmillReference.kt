package dev.watchtracker.domain.workout

internal enum class ReferenceSex(val label: String) { WOMEN("Women"), MEN("Men") }

internal data class PeakOxygenPercentiles(val p20: Double, val p40: Double, val p60: Double, val p80: Double)

/**
 * Kaminsky et al., Mayo Clin Proc 2022;97:285–293, Table 3, treadmill only, RER ≥ 1.0.
 * Directly measured VO₂peak in mL/kg/min. https://doi.org/10.1016/j.mayocp.2021.08.020
 * These are study groups selected by the reader. Device records lack test modality.
 */
internal enum class TreadmillAgeBand(
    val years: IntRange,
    val men: PeakOxygenPercentiles,
    val women: PeakOxygenPercentiles,
) {
    TWENTIES(20..29, PeakOxygenPercentiles(35.2, 43.6, 49.0, 54.5), PeakOxygenPercentiles(27.2, 34.0, 39.0, 44.8)),
    THIRTIES(30..39, PeakOxygenPercentiles(29.8, 37.0, 43.4, 50.0), PeakOxygenPercentiles(21.9, 26.4, 31.0, 37.0)),
    FORTIES(40..49, PeakOxygenPercentiles(26.7, 32.4, 37.9, 45.2), PeakOxygenPercentiles(19.7, 23.9, 27.7, 33.0)),
    FIFTIES(50..59, PeakOxygenPercentiles(22.2, 26.9, 31.8, 38.3), PeakOxygenPercentiles(18.5, 21.5, 24.6, 28.4)),
    SIXTIES(60..69, PeakOxygenPercentiles(18.5, 22.8, 26.5, 32.0), PeakOxygenPercentiles(15.4, 18.3, 20.9, 24.3)),
    SEVENTIES(70..79, PeakOxygenPercentiles(15.9, 19.1, 22.2, 25.9), PeakOxygenPercentiles(14.0, 16.2, 18.3, 20.8)),
    EIGHTIES(80..89, PeakOxygenPercentiles(14.8, 16.6, 18.4, 21.4), PeakOxygenPercentiles(12.6, 14.7, 16.0, 18.4));

    val label get() = "${years.first}–${years.last}"
}

internal fun treadmillReference(age: TreadmillAgeBand?, sex: ReferenceSex?): PeakOxygenPercentiles? =
    when (sex) {
        ReferenceSex.MEN -> age?.men
        ReferenceSex.WOMEN -> age?.women
        null -> null
    }
