package dev.watchtracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.ui.components.TitleAction
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private enum class GuideStep { WELCOME, FACTORS, HABITS, SMOKING, DRINKS, REVEAL, ESTIMATE, FINISH }

/** The optional personal notes are separate from the estimate. */
@Composable
internal fun BioAgeGuide(
    report: BioAgeReport, initialPage: Int = 0, initialHabits: AgeHabits = AgeHabits(),
    saveNotes: ((AgeHabits) -> Unit)? = null, close: () -> Unit,
) {
    val reduced = rememberReduceMotion()
    val pages = if (saveNotes == null) GuideStep.entries.filterNot {
        it == GuideStep.HABITS || it == GuideStep.SMOKING || it == GuideStep.DRINKS
    } else GuideStep.entries
    var smoking by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialHabits.everSmoked) }
    var drinks by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialHabits.weeklyDrinks) }
    val pager = rememberPagerState(initialPage.coerceIn(pages.indices)) { pages.size }
    val scope = rememberCoroutineScope()
    val page = pages[pager.settledPage]
    fun move(by: Int) {
        if (pager.isScrollInProgress) return
        val target = pager.settledPage + by
        if (target !in pages.indices) close()
        else scope.launch {
            if (reduced) pager.scrollToPage(target)
            else pager.animateScrollToPage(target, animationSpec = tween(350))
        }
    }
    BackHandler { move(-1) }
    val intensity = if (Palette.isDark) 0.13f else 0.27f
    val tint by animateColorAsState(
        if (page == GuideStep.ESTIMATE) AgeInk.of(report.delta) else Color(0xFFF3DCA5),
        tween(if (reduced) 0 else 420), label = "Estimate tint",
    )
    Box(
        Modifier.fillMaxSize().background(Palette.background)
            .background(Brush.linearGradient(listOf(Color(0xFF9CC8FA).copy(intensity), tint.copy(intensity))))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.background)))
            .safeDrawingPadding(), contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                TitleAction(Icons.Filled.Close, "Close guide", close, Modifier.size(48.dp))
                Spacer(Modifier.weight(1f))
                Text("${pager.settledPage + 1} of ${pages.size}", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
            HorizontalPager(state = pager, userScrollEnabled = page != GuideStep.DRINKS, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                Column(
                    Modifier.fillMaxSize().graphicsLayer {
                        val distance = abs(pager.currentPage - index + pager.currentPageOffsetFraction)
                        alpha = 1f - distance.coerceAtMost(1f)
                    }.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (pages[index]) {
                        GuideStep.WELCOME -> {
                            GuideTitle("Biological age")
                            GuideCopy("See how your recent measurements shape your age estimate.")
                            AgeGuideDial(Modifier.padding(vertical = 20.dp).widthIn(max = 292.dp).fillMaxWidth().aspectRatio(1f))
                            GuideCopy("Open Health uses your last 30 days of health data and eligible lab results.")
                        }
                        GuideStep.FACTORS -> GuideFactors(report)
                        GuideStep.HABITS -> {
                            GuideTitle("Your lifestyle")
                            GuideCopy("Optional notes for your own reference. They stay on this phone and don’t change your estimate.")
                            GlassTextButton({ move(3) }) { Text("Skip questions") }
                        }
                        GuideStep.SMOKING -> {
                            GuideTitle("Have you ever smoked or vaped?")
                            SmokingOptions(smoking) { smoking = it }
                        }
                        GuideStep.DRINKS -> {
                            GuideTitle("How many alcoholic drinks do you have per week?")
                            GuideCopy("A rough estimate is fine.")
                            WeeklyDrinks(drinks) { drinks = it }
                            GuideCopy("Saved on this phone only. This won’t log drinks in Nutrition.")
                        }
                        GuideStep.REVEAL -> if (!reduced && pager.targetPage == index && pager.settledPage < index) {
                            AgePreparation(report)
                        } else {
                            GuideTitle("Your estimate is ready")
                            Box(
                                Modifier.fillMaxWidth().height(372.dp)
                                    .clickable(role = Role.Button, onClickLabel = "Reveal estimate") { move(1) },
                                contentAlignment = Alignment.Center,
                            ) {
                                AgeGauge(report, 0f, Modifier.matchParentSize())
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    repeat(3) {
                                        Box(Modifier.size(20.dp).clip(CircleShape).background(Palette.textSecondary.copy(0.52f)))
                                    }
                                }
                            }
                            GuideCopy("Swipe or tap to reveal your estimate.")
                        }
                        GuideStep.ESTIMATE -> GuideResult(report, pager.currentPage == index)
                        GuideStep.FINISH -> {
                            Icon(Icons.Filled.Check, null, Modifier.size(68.dp).clip(CircleShape)
                                .background(AgeInk.younger.copy(0.20f)).padding(14.dp), tint = Palette.textPrimary)
                            GuideTitle("You’re all set")
                            GuideCopy("Open a group under Age Biomarkers to explore individual readings and trends.")
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page != GuideStep.WELCOME) {
                    TitleAction(Icons.AutoMirrored.Filled.ArrowBack, "Back", { move(-1) }, Modifier.size(48.dp))
                }
                Spacer(Modifier.weight(1f))
                Button({
                    if (page == GuideStep.DRINKS) saveNotes?.invoke(AgeHabits(smoking, drinks))
                    move(1)
                }) {
                    val label = when (page) {
                        GuideStep.DRINKS -> if (smoking == null && drinks == null && initialHabits == AgeHabits()) "Skip" else "Save"
                        GuideStep.FINISH -> "Done"
                        GuideStep.REVEAL -> "Reveal"
                        else -> "Next"
                    }
                    Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.background)
                    if (page != GuideStep.FINISH) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = Palette.background)
                    }
                }
            }
        }
    }
}

/** The report already exists. Reveal the dial during navigation without delaying the result. */
@Composable
internal fun AgePreparation(report: BioAgeReport, title: String = "Preparing your estimate") {
    Column(Modifier.fillMaxWidth().background(Brush.radialGradient(listOf(
        AgeInk.of(report.delta).copy(.09f), Color.Transparent,
    ))).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AgeGauge(report, 0f, Modifier.fillMaxWidth().height(368.dp))
        GuideTitle(title)
        GuideCopy("Using your available readings.")
    }
}

@Composable
private fun GuideFactors(report: BioAgeReport) {
    GuideTitle("Your factors")
    GuideCopy("We start with your age and add or subtract years for each group. Tap a group to see the readings.")
    var selected by remember { mutableStateOf<String?>(null) }
    report.groups.forEach { group ->
        AgeGroupCard(group) { selected = it.key }
    }
    selected?.let { key ->
        report.markers.firstOrNull { it.key == key }?.let { marker ->
            AgeMarkerSheet(report, marker) { selected = null }
        }
    }
    GuideCopy("The total adjustment is limited to 15 years in either direction.")
}

@Composable
private fun GuideResult(report: BioAgeReport, active: Boolean) {
    val reduced = rememberReduceMotion()
    val reveal = remember(report.biological, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(active, reveal) { if (active && !reduced) reveal.animateTo(1f, tween(650)) }
    GuideTitle("Your biological age")
    GuideCopy(report.asOf.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.getDefault())))
    Box(Modifier.fillMaxWidth().height(372.dp)) {
        AgeGauge(report, reveal.value, Modifier.matchParentSize())
        BasicText(
            "%.1f".format(Locale.US, report.biological),
            Modifier.align(Alignment.TopCenter).padding(top = 64.dp).fillMaxWidth(0.65f).height(114.dp),
            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, color = Palette.textPrimary, letterSpacing = (-2).sp),
            autoSize = TextAutoSize.StepBased(minFontSize = 26.sp, maxFontSize = 78.sp), maxLines = 1,
        )
    }
    Text(ageDifference(report.delta), textAlign = TextAlign.Center, color = Palette.textPrimary,
        style = MaterialTheme.typography.titleMedium)
    GuideCopy("Your age is ${report.chronological}. This estimate is for general information only.")
}

@Composable
private fun GuideTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center, color = Palette.textPrimary)
}

@Composable
private fun GuideCopy(text: String) {
    Text(text, Modifier.padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center, color = Palette.textSecondary)
}

@Composable
internal fun AgeGuideDial(modifier: Modifier) {
    val ink = Palette.textPrimary
    val surface = Palette.surface
    val face = Palette.surfaceHigh
    Canvas(modifier.shadow(12.dp, CircleShape, ambientColor = Color.Black.copy(0.12f), spotColor = Color.Black.copy(0.12f))) {
        val r = size.minDimension / 2f
        fun at(tick: Int, fraction: Float): Offset {
            val a = Math.PI * tick / 30 - Math.PI / 2
            return center + Offset(cos(a).toFloat(), sin(a).toFloat()) * r * fraction
        }
        drawCircle(Brush.linearGradient(listOf(surface, face, surface)))
        drawCircle(surface, r * 0.78f)
        drawCircle(Brush.linearGradient(listOf(face, surface)), r * 0.62f)
        repeat(60) { tick ->
            val major = tick % 5 == 0
            drawLine(ink.copy(alpha = if (major) 0.44f else 0.18f),
                at(tick, if (major) 0.64f else 0.69f), at(tick, 0.74f),
                r * (if (major) 0.014f else 0.008f), cap = StrokeCap.Round)
        }
        val start = center - Offset(r, r) * 0.89f
        val bounds = Size(r * 1.78f, r * 1.78f)
        drawArc(face, 0f, 360f, false, start, bounds, style = Stroke(r * 0.09f))
        for ((angle, tone) in listOf(-82f to AgeInk.older, 98f to AgeInk.younger)) {
            drawArc(tone, angle, 48f, false, start, bounds, style = Stroke(r * 0.065f, cap = StrokeCap.Round))
        }
        drawLine(ink, center, at(50, 0.38f), r * 0.034f, cap = StrokeCap.Round)
        drawLine(ink, center, at(23, 0.54f), r * 0.018f, cap = StrokeCap.Round)
        drawCircle(ink, r * 0.047f)
        drawCircle(surface, r * 0.023f)
    }
}
