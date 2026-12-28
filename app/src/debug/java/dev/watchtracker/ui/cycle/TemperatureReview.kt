package dev.watchtracker.ui.cycle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.watchtracker.domain.cycle.*
import java.time.LocalDate

@Composable
internal fun TemperatureReview(today: LocalDate, close: () -> Unit, detail: Boolean = false) {
    val start = today.minusDays(7)
    val series = remember(today) {
        val data = CycleData().with(CycleLog(periods = listOf(PeriodSpan(start.minusDays(28), start.minusDays(24)),
            PeriodSpan(start, start.plusDays(3))), setup = CycleSetup()))
        val outlook = CycleMath.outlook(data, today)
        val bands = CycleTrends.timeline(data, outlook, CycleMath.forecast(outlook), today.minusDays(90), today)
        val readings = sampleReadings(today)
        DeviationMetric.entries.map { CycleTrends.series(it, readings, bands) }
    }
    DeviationSheet(series, DeviationMetric.TEMPERATURE, start, close, startAtExplanation = detail)
}
