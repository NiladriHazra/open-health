package dev.watchtracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale


/** Flat card. [title] renders as a sentence-case heading, optionally with a trailing control. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** Tint for the glass-tile accent in the top-right corner; null for none. */
    decor: Color? = null,
    /** Metric theme: tints the card and puts its pixel glyph beside the title. */
    theme: CardTheme? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .cardSurface()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
        if (title != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (theme != null) {
                    GlyphChip(theme, size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                } else if (icon != null) {
                    Icon(icon, null, tint = Palette.textSecondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                when {
                    trailing != null -> trailing()
                    onClick != null -> CardArrow()
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        content()
        }
    }
}

@Composable
fun Chevron(tint: Color = Palette.textMuted, size: Dp = 18.dp) {
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = tint, modifier = Modifier.size(size))
}

/** Small muted label used inside cards. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = Palette.textSecondary) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium, color = color)
}

/** Large section heading between cards ("My Day", "Weekly Trends"). */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        trailing?.invoke()
    }
}

/** Square chip behind an icon, as used in every card. */
@Composable
fun IconChip(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Palette.textPrimary, size: Dp = 36.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Palette.chip),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Chip showing a short value instead of an icon (e.g. "1.8"). */
@Composable
fun ValueChip(text: String, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Palette.chip),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
    }
}

/** Square chip with a pixel glyph in a metric's colour. */
@Composable
fun GlyphChip(theme: CardTheme, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    dev.watchtracker.ui.workout.GlyphTile(theme.symbol(), theme.deep, size, modifier)
}

/**
 * One dashboard row: tinted, grain-textured, with a pixel-glyph chip in the metric's colour,
 * the value with its label, a muted baseline underneath and a chevron.
 */
@Composable
fun MetricRow(
    icon: ImageVector,
    value: String?,
    baseline: String?,
    modifier: Modifier = Modifier,
    label: String? = null,
    onClick: (() -> Unit)? = null,
    theme: CardTheme? = null,
    emptyHint: String? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .cardSurface()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (theme != null) Box(Modifier.size(36.dp).background(theme.fill.copy(.14f),RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(19.dp),tint=if (Palette.isDark) theme.fill else theme.deep)
        } else IconChip(icon, size = 36.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                // No reading shows a plain dash; the small line underneath says what fills it.
                Text(value ?: "—", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                if (label != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
            val under = if (value == null) emptyHint ?: baseline else baseline
            if (under != null) Text(under, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (onClick != null) Chevron(tint = Palette.textSecondary)
    }
}

/** Number that counts up to its value whenever the value changes. */
@Composable
fun AnimatedNumber(
    value: Double?,
    modifier: Modifier = Modifier,
    decimals: Int = 0,
    style: TextStyle = MaterialTheme.typography.displayMedium,
    color: Color = Palette.textPrimary,
    suffix: String = "",
) {
    val animated by animateFloatAsState(
        targetValue = (value ?: 0.0).toFloat(),
        animationSpec = tween(900, easing = FastOutSlowInEasing),
        label = "number",
    )
    Text(
        if (value == null) "—" else String.format(Locale.US, "%.${decimals}f", animated) + suffix,
        modifier,
        style = style,
        color = color,
    )
}

/** Rounded-square outline starting at top-centre, going clockwise. */
internal fun squirclePath(size: Size, inset: Float, cornerFraction: Float): Path {
    val l = inset
    val t = inset
    val r = size.width - inset
    val b = size.height - inset
    val rad = (r - l) * cornerFraction
    val cx = (l + r) / 2
    return Path().apply {
        moveTo(cx, t)
        lineTo(r - rad, t)
        arcTo(Rect(r - 2 * rad, t, r, t + 2 * rad), -90f, 90f, false)
        lineTo(r, b - rad)
        arcTo(Rect(r - 2 * rad, b - 2 * rad, r, b), 0f, 90f, false)
        lineTo(l + rad, b)
        arcTo(Rect(l, b - 2 * rad, l + 2 * rad, b), 90f, 90f, false)
        lineTo(l, t + rad)
        arcTo(Rect(l, t, l + 2 * rad, t + 2 * rad), 180f, 90f, false)
        lineTo(cx, t)
    }
}

/** The rings sweep in from zero once per app launch; switching tabs doesn't replay it. */
internal object RingIntro {
    var played = false
}

/** Circular progress ring that sweeps in from zero. */
@Composable
fun SquircleRing(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    stroke: Dp = 9.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reduced = rememberReduceMotion()
    val sweep = remember { Animatable(if (reduced || RingIntro.played) fraction.coerceIn(0f, 1f) else 0f) }
    LaunchedEffect(fraction) {
        if (reduced) sweep.snapTo(fraction.coerceIn(0f, 1f))
        else sweep.animateTo(fraction.coerceIn(0f, 1f), tween(if (RingIntro.played) 450 else 1000, easing = FastOutSlowInEasing))
        RingIntro.played = true
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val inset = androidx.compose.ui.geometry.Offset(strokePx / 2, strokePx / 2)
            val bounds = Size(this.size.width - strokePx, this.size.height - strokePx)
            val style = Stroke(strokePx, cap = StrokeCap.Round)
            drawArc(Palette.track, -90f, 360f, false, inset, bounds, style = style)
            if (sweep.value > 0.005f) {
                val highlight = androidx.compose.ui.graphics.lerp(color, Color.White, 0.22f)
                drawArc(Brush.verticalGradient(listOf(highlight, color)), -90f, 360f * sweep.value, false, inset, bounds, style = style)
            }
        }
        content()
    }
}

/** Ring with a condensed number inside and a "Label ›" link underneath. */
@Composable
fun RingScore(
    value: Double?,
    fraction: Float,
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
    decimals: Int = 0,
    suffix: String = "",
    size: Dp = 100.dp,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = "$label ${value?.let { String.format(Locale.US, "%.${decimals}f", it) } ?: "no data"}$suffix" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SquircleRing(fraction, color, size = size, stroke = size * 0.085f) {
            AnimatedNumber(
                value,
                decimals = decimals,
                style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.27f).sp),
                suffix = suffix,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            if (onClick != null) Chevron(size = 16.dp)
        }
    }
}

/** Solid band under the status bar so scrolling content never collides with system icons. */
@Composable
fun StatusBarScrim(modifier: Modifier = Modifier) {
    // Some displays report a taller camera cutout than the status bar itself.
    val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    if (top <= 0.dp) return
    val background = Palette.background
    Spacer(
        modifier.fillMaxWidth().height(top + 8.dp).drawWithCache {
            val edge = Brush.verticalGradient(
                colors = listOf(background, background.copy(alpha = 0f)),
                startY = top.toPx(),
                endY = size.height,
            )
            onDrawBehind { drawRect(edge) }
        },
    )
}

/** Label, value, and an optional comparison line underneath. */
@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier, detail: String? = null) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        if (detail != null) {
            Spacer(Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        }
    }
}

@Composable
fun StatRow(vararg stats: Triple<String, String, String?>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        stats.forEach { (label, value, detail) -> Stat(label, value, Modifier.weight(1f), detail) }
    }
}

/** Small coloured square + text, for legends. Colour never stands alone: the label names it. */
@Composable
fun LegendItem(color: Color, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

/** Horizontal proportion bar split into coloured segments. */
@Composable
fun ProportionBar(parts: List<Pair<Color, Float>>, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val total = parts.sumOf { it.second.toDouble() }.toFloat()
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(Palette.track, cornerRadius = r)
        if (total <= 0f) return@Canvas
        val gap = 2.dp.toPx()
        val shown = parts.filter { it.second > 0f }
        val usable = size.width - gap * (shown.size - 1).coerceAtLeast(0)
        var x = 0f
        shown.forEach { (color, value) ->
            val w = usable * value / total
            drawRoundRect(color, Offset(x, 0f), Size(w.coerceAtLeast(2f), size.height), r)
            x += w + gap
        }
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val compactTime = DateTimeFormatter.ofPattern("h:mma", Locale.US)

fun Instant.formatTime(zone: ZoneId = ZoneId.systemDefault()): String = timeFormat.format(atZone(zone))

/** "7:29am" style used in activity rows. */
fun Instant.formatCompact(zone: ZoneId = ZoneId.systemDefault()): String = compactTime.format(atZone(zone)).lowercase(Locale.US)

fun LocalTime.formatTime(): String = timeFormat.format(this)

fun Duration.formatHm(): String {
    val minutes = toMinutes()
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
}

/** "7:18" clock-style duration used on activity chips. */
fun Duration.formatClock(): String = "%d:%02d".format(Locale.US, toHours(), toMinutes() % 60)

fun Double.oneDecimal(): String = String.format(Locale.US, "%.1f", this)

fun Long.grouped(): String = String.format(Locale.US, "%,d", this)
