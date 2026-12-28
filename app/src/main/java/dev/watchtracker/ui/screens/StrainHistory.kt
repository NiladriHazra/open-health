package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal data class StrainCalibrationInfo(
    val target: ClosedFloatingPointRange<Double>?,
    val explanation: String,
    val baseline: String?,
    val progress: Float?,
)

internal fun strainCalibrationInfo(
    recovery: Int?,
    detail: RecoveryDetail?,
    plan: ClosedFloatingPointRange<Double>?,
): StrainCalibrationInfo {
    val target = plan ?: recovery?.let(Coach::strainTarget)
    val baseline = detail?.takeIf { recovery != null }
    val explanation = when {
        plan != null -> "Your daily plan sets this target in place of the usual recovery range."
        recovery == null -> "Your target needs a recovery score. Sync your watch after sleep."
        baseline?.calibrating == true -> "Your $recovery% recovery sets this range. Overnight heart readings help refine it."
        else -> "Your $recovery% recovery sets this range. A higher recovery band raises your target."
    }
    val minimum = Scoring.MIN_BASELINE_NIGHTS
    return StrainCalibrationInfo(
        target, explanation,
        baseline?.let {
            if (it.calibrating) "Recovery baseline · ${it.baselineNights} of $minimum nights"
            else "Recovery baseline · ${it.baselineNights} nights"
        },
        baseline?.takeIf { it.calibrating }?.let { it.baselineNights.toFloat() / minimum },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StrainCalibration(day: DayMetrics, plan: ClosedFloatingPointRange<Double>?, startOpen: Boolean = false) {
    var open by rememberSaveable(day.date) { mutableStateOf(startOpen) }
    val info = strainCalibrationInfo(day.recovery, day.recoveryDetail, plan)
    val label = info.target?.let { "${it.start.oneDecimal()}–${it.endInclusive.oneDecimal()}" }
    if (!startOpen) Panel(onClick = { open = true }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Target strain", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(label ?: "Waiting for recovery", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            dev.watchtracker.ui.components.CardArrow()
        }
    }
    if (!open) return
    val close = { open = false }
    OpenHealthBottomSheet(
        onDismissRequest = close,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.surface,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val tint = Color(0xFFFF9328).copy(alpha = if (Palette.isDark) .14f else .10f)
                Box(Modifier.fillMaxWidth().background(Brush.radialGradient(listOf(tint, Color.Transparent)))
                    .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    MetricDial(day, Detail.STRAIN, diameter = 128.dp, large = true, target = info.target)
                }
                GlassIconButton(close, Modifier.align(Alignment.TopStart).padding(start = 8.dp)) {
                    Icon(Icons.Outlined.Close, "Close target strain calibration", tint = Palette.textPrimary)
                }
            }
            Column(Modifier.widthIn(max = 400.dp).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Target strain calibration", Modifier.semantics { heading() }, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading), color = Palette.textPrimary)
                val reading = day.strain?.let { "Strain ${it.oneDecimal()} of ${Scoring.MAX_STRAIN.toInt()}" }
                val summary = listOfNotNull(reading, label?.let { "Target $it" }).joinToString(" · ")
                if (summary.isNotEmpty()) Text(summary, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading), color = Palette.textPrimary)
                Text(info.explanation, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = Palette.textSecondary)
                info.baseline?.let {
                    Text(it, Modifier.padding(top = 4.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading), color = Palette.textSecondary)
                }
                info.progress?.let { fraction ->
                    LinearProgressIndicator(progress = { fraction }, color = Color(0xFFFF882D), trackColor = Palette.track,
                        modifier = Modifier.widthIn(max = 212.dp).fillMaxWidth().clearAndSetSemantics { })
                }
            }
        }
    }
}

/** Compare seven-day means ending exactly [offset] days apart, never substituting zero for missing data. */
internal fun strainChange(values: Map<LocalDate, Double>, end: LocalDate, offset: Int): Double? {
    fun mean(date: LocalDate): Double? = (0L..6L).mapNotNull { values[date.minusDays(it)]?.takeIf(Double::isFinite) }
        .takeIf { it.size == 7 }?.average()
    val current = mean(end) ?: return null
    val old = mean(end.minusDays(offset.toLong()))?.takeIf { it > 0 } ?: return null
    return (current - old) / old * 100
}

@Composable
internal fun StrainHistory(days: List<DayMetrics>, end: LocalDate) {
    val values = remember(days,end) { days.mapNotNull { d ->
        d.strain?.takeIf { it.isFinite() && d.date <= end }?.let { d.date to it }
    }.toMap() }
    val ensure = LocalEnsureDays.current
    LaunchedEffect(end) { ensure(historyDaysNeeded(end.minusDays(96), LocalDate.now())) }
    Spacer(Modifier.height(20.dp))
    Text("Trends", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    Text("Through ${end.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    Spacer(Modifier.height(10.dp))
    Panel {
        listOf(3,7,14,30,90).forEachIndexed { index, span ->
            val delta = remember(values,end,span) { strainChange(values,end,span)?.roundToInt() }
            val points = remember(values,end,span) { (span downTo 0).map { values[end.minusDays(it.toLong())] } }
            if (index > 0) HorizontalDivider(color = Palette.divider)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$span days", Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Text(delta?.let { (if (it > 0) "+" else "") + "$it%" } ?: "—", Modifier.weight(.8f),
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                Canvas(Modifier.weight(1f).height(26.dp)) {
                    val path = Path()
                    var gap = true
                    points.forEachIndexed { i, v ->
                        if (v == null) gap = true else {
                            val x = i * size.width / span
                            val y = size.height * (1.0 - v / Scoring.MAX_STRAIN).toFloat()
                            if (gap) path.moveTo(x, y) else path.lineTo(x, y)
                            gap = false
                        }
                    }
                    drawPath(path, Color(0xFFFF882D), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
    ChartNote("7-day averages · Full weeks only",
        "Each row compares two seven-day averages ending that many days apart. A dash means readings are missing or the earlier average was zero.")
    var article by rememberSaveable { mutableStateOf<ScoreArticle?>(null) }
    Text("Resources", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(listOf(ScoreArticle.STRAIN, ScoreArticle.RECOVERY, ScoreArticle.STRESS)) { item ->
            Column(Modifier.width(236.dp).cardSurface(RoundedCornerShape(22.dp)).clickable(role = Role.Button) { article = item }.padding(6.dp)) {
                ArticleImage(item, Modifier.fillMaxWidth().height(128.dp))
                Text(item.intro, Modifier.padding(horizontal = 8.dp, vertical = 10.dp), minLines = 2, maxLines = 2,
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            }
        }
    }
    ChartNote("How strain is calculated", ScoreArticle.STRAIN.method)
    article?.let { HelpResources(HelpPage.SCORES, UserSettings(), it, onSave = {}, close = { article = null }) }
}
