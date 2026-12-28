package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiText
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.WeeklyBrief
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomState
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.components.emphasized
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

/** Colour and icon for each kind of point in the report. */
private fun WeeklyBrief.Kind.color(): Color = when (this) {
    WeeklyBrief.Kind.WIN -> Palette.good
    WeeklyBrief.Kind.WATCH -> Palette.warning
    WeeklyBrief.Kind.SLEEP -> sleepAccent
    WeeklyBrief.Kind.TRAINING -> Palette.strain
    WeeklyBrief.Kind.HEART -> Color(0xFFE5675A)
    WeeklyBrief.Kind.FOOD -> Color(0xFFE08A3C)
}

private fun WeeklyBrief.Kind.icon(): ImageVector = when (this) {
    WeeklyBrief.Kind.WIN -> Icons.AutoMirrored.Outlined.TrendingUp
    WeeklyBrief.Kind.WATCH -> Icons.Outlined.Visibility
    WeeklyBrief.Kind.SLEEP -> Icons.Outlined.Bedtime
    WeeklyBrief.Kind.TRAINING -> Icons.Outlined.FitnessCenter
    WeeklyBrief.Kind.HEART -> Icons.Outlined.FavoriteBorder
    WeeklyBrief.Kind.FOOD -> Icons.Outlined.Restaurant
}

private fun WeeklyBrief.Trend.ink(): Color = when (this) {
    WeeklyBrief.Trend.BETTER -> WeekInk.better
    WeeklyBrief.Trend.STEADY -> Palette.textSecondary
    WeeklyBrief.Trend.HARDER -> WeekInk.worse
}

/**
 * Key words for a heading: coloured, no weight change (the heading face has a single cut and
 * never fakes bold), markers dropped.
 */
private fun headingAccent(text: String, ink: Color): AnnotatedString = buildAnnotatedString {
    val parts = text.split("**")
    val paired = if (parts.size % 2 == 1) parts.size else parts.size - 1
    parts.forEachIndexed { i, part ->
        val clean = part.replace("*", "")
        if (i % 2 == 1 && i < paired) withStyle(SpanStyle(color = ink)) { append(clean) } else append(clean)
    }
}

/**
 * Atom's weekly report as a report card: a headline with the key words lit, a few highlights that
 * each open the metric behind them, and one thing to do next week (only when Atom wrote one).
 */
@Composable
internal fun WeeklyBriefCard(
    text: AiText?,
    enabled: Boolean,
    onGenerate: (force: Boolean) -> Unit,
    onSetup: () -> Unit,
    days: List<DayMetrics> = emptyList(),
    end: LocalDate = LocalDate.now(),
    onOpenDay: (Detail, LocalDate) -> Unit = { _, _ -> },
) {
    var open by remember { mutableStateOf<WeeklyBrief.Point?>(null) }
    open?.let { p -> HighlightSheet(p, days, end, onAsk = onSetup, onOpenDay = onOpenDay) { open = null } }
    val brief = remember(text?.text) { text?.text?.takeIf { it.isNotBlank() }?.let(WeeklyBrief::parse) }
    // A saved report that turns out to be placeholder text is rewritten rather than shown.
    LaunchedEffect(text?.text, enabled) {
        if (enabled && text != null && !text.loading && text.error == null && text.text.isNotBlank() && brief == null) onGenerate(true)
    }
    Column(Modifier.stressCard(RoundedCornerShape(28.dp)).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Atom(state = if (text?.loading == true) AtomState.READING else AtomState.IDLE, size = 30.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Atom's report", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (brief != null && text?.loading != true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (brief.trend != WeeklyBrief.Trend.STEADY) {
                            ChangeTriangle(up = brief.trend == WeeklyBrief.Trend.BETTER, color = brief.trend.ink(), width = 9.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(brief.trend.label, style = MaterialTheme.typography.labelLarge, color = brief.trend.ink(), maxLines = 1)
                    }
                }
            }
            if (brief != null && text?.loading != true) {
                Box(
                    Modifier.size(36.dp).pressSquish().clip(CircleShape).background(Palette.surfaceHigh)
                        .clickable(role = Role.Button, onClickLabel = "Rewrite the report") { onGenerate(true) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Refresh, "Rewrite", Modifier.size(18.dp), tint = Palette.textSecondary) }
            }
        }
        Spacer(Modifier.height(16.dp))
        when {
            !enabled -> {
                Text("Turn on Atom to get your weekly report", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                PillButton("Set up Atom", onSetup)
            }
            text == null -> PillButton("Write my report", { onGenerate(false) })
            text.error != null -> {
                Text(text.error, style = MaterialTheme.typography.bodySmall, color = Palette.critical, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                PillButton("Try again", { onGenerate(true) }, primary = false)
            }
            text.loading -> ThinkingDots(label = "Atom is reading your week", face = false)
            brief == null && text.text.isNotBlank() -> ThinkingDots(label = "Atom is rewriting your report", face = false)
            brief == null -> PillButton("Write my report", { onGenerate(true) })
            else -> BriefBody(brief) { p -> open = p }
        }
    }
}

@Composable
private fun BriefBody(brief: WeeklyBrief, onOpen: (WeeklyBrief.Point) -> Unit) {
    if (brief.headline.isNotBlank()) {
        Text(
            headingAccent(brief.headline, Palette.accent),
            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = (-0.3).sp),
            color = Palette.textPrimary,
        )
    }
    if (brief.points.isNotEmpty()) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Highlights", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("Tap one to dig in", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            brief.points.forEachIndexed { i, p -> Appear(i) { PointRow(p) { onOpen(p) } } }
        }
    }
    if (brief.focus.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        Appear(brief.points.size) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.accent.copy(alpha = if (Palette.isDark) 0.10f else 0.07f)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(Palette.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Flag, null, Modifier.size(18.dp), tint = Palette.accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Next week", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    Text(emphasized(brief.focus), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
            }
        }
    }
}

/** The number for a row: the first part of "3h 39m of 7h 30m"; the sheet shows it in full. */
private fun rowValue(v: String): String = v.substringBefore(" of ").substringBefore(" vs ").trim()

@Composable
private fun PointRow(p: WeeklyBrief.Point, onClick: () -> Unit) {
    val look = lookOf(p)
    val c = look.color
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().pressSquish(0.98f).clip(shape).background(Palette.chip)
            .clickable(role = Role.Button, onClickLabel = "Open ${p.title}", onClick = onClick)
            .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(look.icon, null, Modifier.size(19.dp), tint = c)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.detail.isNotBlank()) {
                Text(emphasized(p.detail), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val v = rowValue(p.value)
        if (v.isNotBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                v, Modifier.widthIn(max = 104.dp),
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 18.sp, letterSpacing = (-0.3).sp),
                color = c, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 2.dp).size(20.dp), tint = Palette.textMuted)
    }
}

/** How a highlight looks, from what it's actually about (the model's tag can be off). */
private data class Look(val label: String, val icon: ImageVector, val color: Color)

private fun lookOf(p: WeeklyBrief.Point): Look {
    val t = (p.title + " " + p.detail).lowercase()
    fun kind(k: WeeklyBrief.Kind) = Look(k.label, k.icon(), k.color())
    val metric = WeeklyBrief.metricOf(p)?.week()
    return when {
        listOf("dose", "vitamin", "medicine", "supplement", "pill", "tablet").any { it in t } -> Look("Medicine", Icons.Outlined.Medication, Color(0xFF8B7CF6))
        metric == WeekMetric.SLEEP -> kind(WeeklyBrief.Kind.SLEEP)
        metric == WeekMetric.STRAIN || metric == WeekMetric.STEPS -> kind(WeeklyBrief.Kind.TRAINING)
        metric == WeekMetric.RESTING_HR || metric == WeekMetric.HRV -> kind(WeeklyBrief.Kind.HEART)
        metric != null -> Look(metric.label, metric.icon(), WeekInk.metric(metric))
        listOf("protein", "kcal", "calorie", "meal", "food", "eat", "fuel").any { it in t } -> kind(WeeklyBrief.Kind.FOOD)
        listOf("sync", "data", "watch").any { it in t } && p.kind != WeeklyBrief.Kind.WIN -> Look("Data", Icons.Outlined.Watch, Palette.accent)
        else -> kind(p.kind)
    }
}

/**
 * One highlight, opened: its tag, the title on its own line, the number large under it, Atom's
 * line in full, then the metric behind it day by day, this week against the one before. Only
 * what exists is drawn. Ask Atom for more, or open the metric's own screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HighlightSheet(
    p: WeeklyBrief.Point,
    days: List<DayMetrics>,
    end: LocalDate,
    onAsk: () -> Unit,
    onOpenDay: (Detail, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val look = lookOf(p)
    val c = look.color
    val m = WeeklyBrief.metricOf(p)?.week()
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(look.icon, null, Modifier.size(16.dp), tint = c)
                }
                Spacer(Modifier.width(10.dp))
                Text(look.label, style = MaterialTheme.typography.labelLarge, color = c)
            }
            Spacer(Modifier.height(10.dp))
            Text(p.title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.value.isNotBlank()) {
                Text(p.value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 36.sp, letterSpacing = (-1).sp), color = Palette.textPrimary, maxLines = 1)
            }
            if (p.detail.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(emphasized(p.detail), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
            }
            if (m != null) HighlightChart(m, days, end, onOpenDay = { d, date -> onDismiss(); onOpenDay(d, date) })
            Spacer(Modifier.height(16.dp))
            AskAtomAbout(onClick = { onDismiss(); onAsk() })
        }
    }
}

/** This week against the one before for the highlight's metric; nothing when neither week has data. */
@Composable
private fun HighlightChart(m: WeekMetric, days: List<DayMetrics>, end: LocalDate, onOpenDay: (Detail, LocalDate) -> Unit) {
    val dates = WeekMath.dates(end)
    val now = remember(days, end, m) { WeekMath.series(days, dates, m::pick) }
    val before = remember(days, end, m) { WeekMath.series(days, WeekMath.dates(end, 1), m::pick) }
    if (now.all { it == null }) return
    val nowAvg = WeekMath.summary(now, m.total)
    val beforeAvg = WeekMath.summary(before, m.total)
    val verdict = WeekMath.verdict(m, nowAvg, beforeAvg)
    var selected by remember(m) { mutableStateOf<Int?>(null) }
    val ink = WeekInk.metric(m)
    Spacer(Modifier.height(18.dp))
    Column(Modifier.stressCard().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Open ${m.label}") { onOpenDay(m.detail(), end) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (m == WeekMetric.SLEEP) "Sleep each night" else "${m.label} each day",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            nowAvg?.let {
                Column(Modifier.weight(1f)) {
                    Text(if (m.total) "This week" else "This week, avg", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    Text(m.full(it), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary, maxLines = 1)
                }
            }
            beforeAvg?.let {
                Column(Modifier.weight(1f)) {
                    Text("Week before", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    Text(m.full(it), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textMuted, maxLines = 1)
                }
            }
        }
        if (verdict != null && nowAvg != null && beforeAvg != null) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (verdict == WeekMath.Verdict.SAME) {
                    Text("Same as the week before", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                } else {
                    ChangeTriangle(up = nowAvg > beforeAvg, color = WeekInk.of(verdict), width = 9.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = WeekInk.of(verdict), fontWeight = FontWeight.SemiBold)) { append(m.delta(nowAvg - beforeAvg)) }
                            append(" on the week before")
                        },
                        style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        WeekChart(
            dates = dates, now = now, before = if (before.any { it != null }) before else null,
            colorAt = { _, v -> if (m == WeekMetric.RECOVERY || m == WeekMetric.STRAIN) WeekInk.bar(m, v) else ink },
            label = m::full,
            ref = null,
            maxValue = if (m == WeekMetric.RECOVERY) 100.0 else null,
            selected = selected, onSelect = { selected = it },
            onOpen = { i -> onOpenDay(m.detail(), dates[i]) },
            height = 170.dp,
        )
        Spacer(Modifier.height(6.dp))
        val i = selected
        if (i != null) {
            Text(buildAnnotatedString {
                append("${dates[i].format(weekDay)} · ")
                withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) {
                    append(now[i]?.let(m::full) ?: "No data")
                }
                before[i]?.let { append(" · ${m.full(it)} last week") }
            }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        } else WeekChartNote(before.any { it != null })
    }
}

/** Staggered rise-in for each row, so the report lands one highlight at a time. */
@Composable
private fun Appear(index: Int, content: @Composable () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L * index)
        t.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    Box(Modifier.graphicsLayer { alpha = t.value.coerceIn(0f, 1f); translationY = (1f - t.value) * 14.dp.toPx() }) { content() }
}
