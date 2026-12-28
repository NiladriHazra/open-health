package dev.watchtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.components.PillTabs
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val horizons = listOf(5, 10, 20)

/** Add elapsed years to both displayed ages. No history, rate of change or future inputs. */
internal data class AgeIllustration(val date: LocalDate, val age: Int, val gapTenths: Int, val years: Int) {
    val estimate = age + gapTenths / 10.0
    val low = minOf(age, estimate.toInt())
    val step = ceil((maxOf(age.toDouble(), estimate) + years - low) / 2).toInt()
    val high = low + 2 * step

    fun yearAt(fraction: Float): Int = if (fraction.isNaN()) 0 else (fraction.coerceIn(0f, 1f) * years).roundToInt()
}

internal fun ageIllustration(
    report: BioAgeReport?, profile: UserProfile, years: Int, today: LocalDate,
): AgeIllustration? {
    if (report == null || years !in horizons || report.asOf > today || report.markers.isEmpty()) return null
    // Settings can fall back to an age even without a birthday. Only use a confirmed profile age.
    val age = profile.age(report.asOf)?.takeIf { it in 13..110 && it == report.chronological } ?: return null
    if (!report.biological.isFinite() || report.biological <= 0 || abs(report.delta) > 15) return null
    val tenths = BigDecimal.valueOf(report.biological).setScale(1, RoundingMode.HALF_UP).movePointRight(1).toInt()
    return AgeIllustration(report.asOf, age, tenths - age * 10, years)
}

private fun ageText(value: Double) = "%.1f".format(Locale.getDefault(), value)

@Composable
internal fun AgeIllustrationCard(report: BioAgeReport, profile: UserProfile) {
    var span by rememberSaveable { mutableIntStateOf(horizons.lastIndex) }
    val years = horizons[span]
    val model = ageIllustration(report, profile, years, LocalDate.now())
    if (model == null) {
        Text(if (profile.birthDate == null) "Add your birthday in Profile to compare ages."
            else "This needs a current estimate that matches your profile age.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        return
    }
    var elapsed by rememberSaveable(model.date, years) { mutableIntStateOf(years) }
    var explain by rememberSaveable { mutableStateOf(false) }
    val format = DateTimeFormatter.ofPattern("MMM d, yyyy")
    val ink = if (Palette.isDark) Color(0xFF78DACC) else Color(0xFF087365)
    val gap = model.gapTenths / 10.0
    Text("Illustration · Estimate from ${model.date.format(format)}", style = MaterialTheme.typography.labelLarge,
        color = Palette.textSecondary)
    Text(if (gap == 0.0) "What if the two ages stayed equal?"
        else "What if the ${ageText(abs(gap))}-year gap stayed fixed?",
        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    PillTabs(horizons.map { "${it} yr" }, span, { span = it })
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("${model.age + elapsed}", color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
            Text("Age in ${model.date.year + elapsed}", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium)
        }
        Column(Modifier.weight(1f)) {
            Text(ageText(model.estimate + elapsed), color = ink, style = MaterialTheme.typography.headlineSmall)
            Text("With fixed gap", color = ink, style = MaterialTheme.typography.bodyMedium)
        }
    }
    AgeLines(model, elapsed, ink) { elapsed = it }
    Text(if (gap == 0.0) "One line · Tap or slide to compare years." else "Tap or slide to compare years.",
        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
    TextButton({ explain = !explain }, Modifier.fillMaxWidth().semantics {
        stateDescription = if (explain) "Expanded" else "Collapsed"
    }) {
        Text(if (explain) "Hide calculation" else "How it works", color = Palette.accent)
    }
    if (explain) {
        val dates = remember(report) {
            report.markers.flatMap { it.daily }.map { it.first }.filter { it <= report.asOf }
        }
        val first = dates.minOrNull()
        val last = dates.maxOrNull()
        Text("Both ages increase by one each year in this example. Your actual estimate can change as new readings arrive.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Text("Age   ${model.age} + $elapsed = ${model.age + elapsed}\n" +
            "Illustration   ${ageText(model.estimate)} + $elapsed = ${ageText(model.estimate + elapsed)}",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        if (first != null && last != null) Text("Inputs · ${first.format(format)}" +
            if (first == last) "" else " – ${last.format(format)}",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

@Composable
private fun AgeLines(model: AgeIllustration, elapsed: Int, ink: Color, select: (Int) -> Unit) {
    val label = MaterialTheme.typography.labelMedium
    val muted = Palette.textSecondary
    val grid = Palette.divider
    val background = Palette.surface
    val inset = with(LocalDensity.current) { 9.sp.toDp() }
    val currentSelect by rememberUpdatedState(select)
    val start = model.date.year
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.height(138.dp + inset * 2), verticalArrangement = Arrangement.SpaceBetween) {
            for (tick in 2 downTo 0) Text("${model.low + tick * model.step}", color = muted,
                style = label.copy(lineHeight = 18.sp))
        }
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(138.dp + inset * 2)
                .semantics {
                    contentDescription = "Compare ages by year"
                    stateDescription = "${start + elapsed}, age ${model.age + elapsed}, illustration ${ageText(model.estimate + elapsed)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(elapsed.toFloat(), 0f..model.years.toFloat(), model.years - 1)
                    setProgress { value ->
                        if (!value.isFinite()) return@setProgress false
                        val year = value.roundToInt().coerceIn(0, model.years)
                        currentSelect(year)
                        year != elapsed
                    }
                }
                .pointerInput(model) {
                    detectTapGestures { currentSelect(model.yearAt(it.x / size.width.coerceAtLeast(1))) }
                }
                .pointerInput(model) {
                    fun pick(x: Float) = currentSelect(model.yearAt(x / size.width.coerceAtLeast(1)))
                    detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { change, _ -> pick(change.position.x) }
                }
                .padding(vertical = inset)) {
                fun point(age: Double, year: Int) = Offset(size.width * year / model.years,
                    (size.height * (model.high - age - year) / (model.high - model.low)).toFloat())
                for (tick in 0..2) {
                    val y = size.height * tick / 2
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
                val chronological = model.age.toDouble()
                val a = point(chronological, 0)
                val b = point(chronological, model.years)
                val c = point(model.estimate, model.years)
                val d = point(model.estimate, 0)
                if (model.gapTenths != 0) {
                    drawPath(Path().apply {
                        moveTo(a.x, a.y)
                        lineTo(b.x, b.y)
                        lineTo(c.x, c.y)
                        lineTo(d.x, d.y)
                        close()
                    }, ink.copy(alpha = .10f))
                }
                drawLine(ink, d, c, 2.5.dp.toPx(), cap = StrokeCap.Round)
                if (model.gapTenths != 0) drawLine(muted, a, b, 1.75.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())))
                val focus = point(model.estimate, elapsed)
                drawLine(muted.copy(alpha = .38f), Offset(focus.x, 0f), Offset(focus.x, size.height), 1.dp.toPx())
                if (model.gapTenths != 0) drawCircle(muted, 4.dp.toPx(), point(chronological, elapsed))
                drawCircle(ink, 5.dp.toPx(), focus)
                drawCircle(background, 2.dp.toPx(), focus)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$start", color = muted, style = label)
                Text("${start + model.years}", color = muted, style = label)
            }
        }
    }
}
