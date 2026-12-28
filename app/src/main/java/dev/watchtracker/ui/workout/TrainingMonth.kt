package dev.watchtracker.ui.workout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.hatch
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How one activity looks wherever it is listed or marked on a day. */
internal data class ActivityMark(val icon: ImageVector, val color: Color)

internal fun SummaryRow.mark(): ActivityMark = when (source) {
    SummarySource.LIFT -> ActivityMark(Icons.Filled.FitnessCenter, FitInk.strength)
    SummarySource.CARDIO -> (CardioType.entries.firstOrNull { it.label == type } ?: CardioType.OTHER).mark()
    SummarySource.MANUAL -> activityStyle(type).let { ActivityMark(it.icon, it.color) }
}

internal fun CardioType.mark() = ActivityMark(icon(), when (this) {
    CardioType.WALK, CardioType.HIKE -> FitInk.good
    CardioType.RUN -> FitInk.amber
    CardioType.RIDE -> FitInk.cardio
    CardioType.SWIM, CardioType.ROW -> Color(0xFF22A7C8)
    CardioType.OTHER -> FitInk.strength
})

/** A key cut from one colour: a darker lip below, a thin light edge on top and fine threads across the face. */
internal fun DrawScope.slab(color: Color, at: Offset, size: Size, radius: Float, threads: Path? = null) {
    val r = CornerRadius(radius.coerceAtMost(minOf(size.width, size.height) / 2))
    val px = 1.dp.toPx()
    drawRoundRect(lerp(color, Color.Black, .26f), at + Offset(0f, px * 1.6f), size, r)
    drawRoundRect(lerp(color, Color.White, .42f), at, size, r)
    drawRoundRect(color, at + Offset(0f, px), Size(size.width, (size.height - px).coerceAtLeast(0f)), r)
    if (threads != null) {
        val face = Path().apply { addRoundRect(RoundRect(at.x, at.y + px, at.x + size.width, at.y + size.height, r)) }
        clipPath(face) { drawPath(threads, Color.White.copy(alpha = .13f), style = Stroke(px * .8f)) }
    }
}

/** The two states every meter in the app is built from: a raised key and the empty slot it sits in. */
internal object KeyArt {
    /** A key with a lip, a lit top edge, a gloss along its upper half and fine threads across the face. */
    fun DrawScope.raised(color: Color, at: Offset, size: Size, radius: Float, threads: Boolean = false) {
        val px = 1.dp.toPx()
        val ink = lerp(color, Color.Black, if (Palette.isDark) .12f else .02f)
        slab(ink, at, size, radius, if (threads) hatch(at.x, at.x + size.width, at.y, at.y + size.height, 3.5.dp.toPx()) else null)
        val inset = minOf(size.width, size.height) * .2f
        val gloss = Size(size.width - inset * 2, size.height * .26f)
        if (gloss.width > px) drawRoundRect(Color.White.copy(alpha = .26f), at + Offset(inset, px * 1.8f), gloss, CornerRadius(minOf(gloss.width, gloss.height) / 2))
    }

    /** A recess: shaded where the wall throws its shadow, with light caught on the lower rim. */
    fun DrawScope.slot(at: Offset, size: Size, radius: Float) {
        val dark = Palette.isDark
        val px = 1.dp.toPx()
        val r = CornerRadius(radius.coerceAtMost(minOf(size.width, size.height) / 2))
        drawRoundRect(if (dark) Color.White.copy(alpha = .09f) else Color.White, at + Offset(0f, px * 1.2f), size, r)
        drawRoundRect(if (dark) Color(0xFF141518) else Color(0xFFD6D9E0), at, size, r)
        drawRoundRect(if (dark) Color(0xFF26272C) else Color(0xFFECEEF2), at + Offset(0f, px * 1.3f), Size(size.width, (size.height - px * 1.3f).coerceAtLeast(0f)), r)
    }
}

/** A share shown as a row of upright keys: coloured up to the share, pale slots after it. */
@Composable
internal fun ShareKeys(color: Color, share: Float, modifier: Modifier = Modifier, keys: Int = 11) {
    val fill by androidx.compose.animation.core.animateFloatAsState(share.coerceIn(0f, 1f), androidx.compose.animation.core.tween(800), label = "share")
    androidx.compose.foundation.Canvas(modifier) {
        val step = size.width / keys
        val key = Size(step * .62f, size.height - 1.6.dp.toPx())
        // Any amount above zero lights at least one key.
        val lit = if (share > 0f) kotlin.math.ceil(fill * keys - .001f).toInt().coerceAtLeast(1) else 0
        repeat(keys) { i ->
            val at = Offset(i * step, 0f)
            with(KeyArt) { if (i < lit) raised(color, at, key, key.width / 2) else slot(at, key, key.width / 2) }
        }
    }
}

/** A solid icon tile for an activity or a stat. */
@Composable
internal fun GlyphTile(icon: ImageVector, color: Color, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val ink = lerp(color, Color.Black, if (Palette.isDark) .12f else .05f)
    Box(modifier.size(size).drawWithCache {
        val threads = hatch(0f, this.size.width, 0f, this.size.height, 4.dp.toPx())
        val radius = this.size.width * .3f
        onDrawBehind { slab(ink, Offset.Zero, Size(this.size.width, this.size.height - 1.6.dp.toPx()), radius, threads) }
    }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * .54f), tint = Color.White)
    }
}

private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val dayName = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.US)
private val clockTime = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** One month with real dates. A day you trained is a key with that activity's icon; tap it to see what you did. */
@Composable
internal fun TrainingMonth(rows: List<SummaryRow>, today: LocalDate, onOpen: (SummaryRow) -> Unit) {
    val byDay = remember(rows) { rows.groupBy { it.at.toLocalDate() } }
    val now = YearMonth.from(today)
    val oldest = remember(rows, now) { minOf(rows.lastOrNull()?.at?.let { YearMonth.from(it) } ?: now, now.minusMonths(1)) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    var picked by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val month = now.minusMonths(back.toLong())
    val trained = (1..month.lengthOfMonth()).count { month.atDay(it) in byDay }
    Column(Modifier.fillMaxWidth().cardSurface().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp).easeHeight()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(month.format(monthName), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
                Text(if (trained == 0) "No activities" else "Active on $trained ${if (trained == 1) "day" else "days"}",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
            IconButton(onClick = { back++; picked = null }, enabled = month > oldest) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
            }
            IconButton(onClick = { back--; picked = null }, enabled = back > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).clearAndSetSemantics {}) {
            "MTWTFSS".forEach {
                Text(it.toString(), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.Center)
            }
        }
        val lead = month.atDay(1).dayOfWeek.value - 1
        val weeks = (lead + month.lengthOfMonth() + 6) / 7
        for (week in 0 until weeks) Row(Modifier.fillMaxWidth()) {
            for (weekday in 0 until 7) {
                val number = week * 7 + weekday - lead + 1
                Box(Modifier.weight(1f).height(46.dp), contentAlignment = Alignment.Center) {
                    if (number in 1..month.lengthOfMonth()) {
                        val date = month.atDay(number)
                        MonthDay(date, today, byDay[date].orEmpty(), picked != null && picked != date) { picked = date.takeIf { it != picked } }
                    }
                }
            }
        }
        val day = picked
        if (day != null) byDay[day]?.let { list ->
            Text(day.format(dayName), Modifier.padding(top = 10.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            list.forEach { row -> ActivityLine(row, row.at.format(clockTime)) { onOpen(row) } }
        }
    }
}

@Composable
private fun MonthDay(date: LocalDate, today: LocalDate, rows: List<SummaryRow>, quiet: Boolean, tap: () -> Unit) {
    val number = date.dayOfMonth.toString()
    val isToday = date == today
    if (rows.isEmpty()) {
        Box(Modifier.size(32.dp).then(if (isToday) Modifier.background(Palette.textPrimary, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            Text(number, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    isToday -> Palette.surface
                    date > today -> Palette.textMuted.copy(alpha = .5f)
                    else -> Palette.textSecondary
                })
        }
        return
    }
    val mark = rows.maxBy { it.seconds }.mark()
    val ink = lerp(mark.color, Color.Black, if (Palette.isDark) .12f else .05f)
    val said = date.format(dayName) + ", " + rows.joinToString { it.title }
    Box(
        Modifier.size(width = 38.dp, height = 42.dp).alpha(if (quiet) .38f else 1f)
            .drawWithCache {
                val threads = hatch(0f, size.width, 0f, size.height, 4.dp.toPx())
                val more = rows.size > 1
                onDrawBehind {
                    val peek = 3.dp.toPx()
                    val lip = 1.6.dp.toPx()
                    // A second key shows behind the first when there was more than one activity.
                    if (more) slab(lerp(ink, if (Palette.isDark) Color.Black else Color.White, .45f), Offset(peek * 1.5f, 0f), Size(size.width - peek * 3, peek * 4), 7.dp.toPx())
                    val top = if (more) peek else peek / 2
                    slab(ink, Offset(0f, top), Size(size.width, size.height - top - lip), 11.dp.toPx(), threads)
                }
            }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = "Show activities", onClick = tap)
            .semantics(mergeDescendants = true) { contentDescription = said },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(top = 2.dp).clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(mark.icon, null, Modifier.size(17.dp), tint = Color.White)
            Text(number, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 13.sp),
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold, color = Color.White)
        }
    }
}

/** One activity as a plain line inside a card. */
@Composable
internal fun ActivityLine(row: SummaryRow, note: String, onClick: () -> Unit) {
    val unit = distanceUnit()
    val mark = row.mark()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphTile(mark.icon, mark.color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        val km = row.distance?.takeIf { it > 50 }?.div(1000)
        val time = SummaryMetric.TIME.format(row.seconds.toDouble(), unit)
        Column(horizontalAlignment = Alignment.End) {
            Text(km?.let { unit.formatKm(it, 2) } ?: time, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
            if (km != null) Text(time, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 4.dp).size(18.dp), tint = Palette.textMuted)
    }
}

/** This week in one card: the number, how it compares, the last twelve weeks and a few totals. */
@Composable
internal fun WeekCard(
    icon: ImageVector, title: String, value: String, unit: String, note: String, reached: Boolean,
    weeks: List<Pair<LocalDate, Double>>, usual: Double, color: Color, format: (Double) -> String,
    onClick: (() -> Unit)? = null, stats: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) = SoftCard(onClick = onClick) {
    dev.watchtracker.ui.components.CardHeading(icon, title) { if (onClick != null) dev.watchtracker.ui.components.CardArrow() }
    Row(Modifier.padding(top = 4.dp)) {
        Text(value, Modifier.alignByBaseline(), style = headingStyle(34.sp, -.8f), color = Palette.textPrimary, maxLines = 1)
        Text(" $unit", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary, maxLines = 1)
        Text(note, Modifier.alignByBaseline().weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End,
            color = if (reached) FitInk.deep(FitInk.good) else Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (weeks.any { it.second > 0 }) WeekBars(weeks, color, format, Modifier.padding(top = 8.dp), usual)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, content = stats)
}

/** A hairline that starts under the text, not the icon. */
@Composable
internal fun RowDivider() = Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(Palette.divider))
