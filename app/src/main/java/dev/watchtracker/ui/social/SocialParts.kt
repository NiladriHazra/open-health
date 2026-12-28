package dev.watchtracker.ui.social

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.Person
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

// ---- People ---------------------------------------------------------------------------------------

internal fun atomColor(name: String?): AtomColor = AtomColor.entries.firstOrNull { it.name == name } ?: AtomColor.SKY

internal fun tintOf(name: String?): Color = Color(atomColor(name).hex)

/** A person is their Atom in the colour they picked. */
@Composable
internal fun PersonAtom(
    color: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    expression: AtomExpression = AtomExpression.HAPPY,
    motion: AtomMotion = AtomMotion.IDLE,
) {
    Atom(modifier = modifier, size = size, color = atomColor(color), expression = expression, motion = motion, appear = false)
}

@Composable
internal fun PersonAtom(person: Person, size: Dp, modifier: Modifier = Modifier, expression: AtomExpression = AtomExpression.HAPPY) =
    PersonAtom(person.color, size, modifier, expression)

// ---- Cards and buttons ----------------------------------------------------------------------------

/** The app's soft card: rounded, shadowed, surface coloured. */
@Composable
internal fun SoftCard(
    modifier: Modifier = Modifier,
    radius: Dp = 26.dp,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    /** A soft coloured edge, for something new (an unread nudge). */
    edge: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .then(if (edge != null) Modifier.border(BorderStroke(1.5.dp, edge), shape) else Modifier.hairline(shape))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/**
 * Text that never ends mid-word: when it runs past [maxLines] it is cut back to the last whole
 * word that fits, then an ellipsis.
 */
@Composable
internal fun WordClampText(text: String, style: TextStyle, color: Color, maxLines: Int, modifier: Modifier = Modifier) {
    var shown by androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableStateOf(text) }
    Text(
        shown, modifier, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Clip,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && shown.length > 2) {
                val end = r.getLineEnd(maxLines - 1, visibleEnd = true).coerceAtMost(shown.length)
                val head = shown.substring(0, end).removeSuffix("\u2026").trimEnd()
                val space = head.lastIndexOf(' ')
                val cut = (if (space > 0) head.substring(0, space) else head.dropLast(2)).trimEnd(' ', ',', '.', ';', ':')
                shown = cut + "\u2026"
            }
        },
    )
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp, letterSpacing = (-0.3).sp), color = Palette.textPrimary)
        trailing?.invoke()
    }
}

/** Filled (primary) or quiet pill button; shows a spinner while [busy]. */
@Composable
internal fun PillButton(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    icon: ImageVector? = null,
    busy: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit,
) = GlassCapsule(
    onClick, modifier, enabled = enabled && !busy,
    tint = if (filled) tint ?: Palette.textPrimary else null,
    ink = if (!filled) Palette.textPrimary else if (tint != null) Color.White else Palette.background,
    minHeight = 40.dp, padding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), gap = 6.dp,
) {
    if (busy) ActivityIndicator(Modifier.size(16.dp)) else if (icon != null) Icon(icon, null, Modifier.size(16.dp))
    Text(label, maxLines = 1)
}

/** Round icon in a soft colour wash, like the Biology tab's group icons. */
@Composable
internal fun IconDisc(icon: ImageVector, tint: Color, size: Dp = 40.dp, filled: Boolean = false) {
    Box(Modifier.size(size).clip(CircleShape).background(if (filled) tint else tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.48f), tint = if (filled) Color.White else tint)
    }
}

/** A text field in the app's style: rounded surface, optional prefix, hint in muted ink. */
@Composable
internal fun SoftField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
    singleLine: Boolean = true,
    border: Color? = null,
) = TextField(
    value, onChange, modifier.fillMaxWidth(), singleLine = singleLine,
    placeholder = { Text(hint, maxLines = 1) }, prefix = prefix?.let { { Text(it) } }, outline = border,
    keyboardOptions = KeyboardOptions(keyboardType = keyboard, capitalization = capitalization, imeAction = imeAction, autoCorrectEnabled = false),
    keyboardActions = KeyboardActions(onDone = { onSubmit() }, onSearch = { onSubmit() }, onSend = { onSubmit() }),
)

// ---- Metrics --------------------------------------------------------------------------------------

internal val StepsColor = Color(0xFF2BB673)
internal val SleepColor = Color(0xFF8E7CF0)
internal val KcalColor = Color(0xFFF2803A)
internal val HeartColor = Color(0xFFE5484D)

internal fun ShareCategory.icon(): ImageVector = when (this) {
    ShareCategory.RECOVERY -> Icons.Outlined.Bolt
    ShareCategory.SLEEP -> Icons.Outlined.Bedtime
    ShareCategory.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsWalk
    ShareCategory.STREAKS -> Icons.Outlined.Whatshot
    ShareCategory.HEART -> Icons.Outlined.FavoriteBorder
    ShareCategory.STRESS -> Icons.Outlined.SelfImprovement
    ShareCategory.CYCLE -> Icons.Outlined.WaterDrop
    ShareCategory.FOOD -> Icons.Outlined.Restaurant
}

internal fun ShareCategory.tint(): Color = when (this) {
    ShareCategory.RECOVERY -> Palette.recovery
    ShareCategory.SLEEP -> SleepColor
    ShareCategory.ACTIVITY -> StepsColor
    ShareCategory.STREAKS -> KcalColor
    ShareCategory.HEART -> HeartColor
    ShareCategory.STRESS -> Color(0xFFD9871E)
    ShareCategory.CYCLE -> Color(0xFFE599C1)
    ShareCategory.FOOD -> Color(0xFF34A27C)
}

internal fun ChallengeMetric.icon(): ImageVector = when (this) {
    ChallengeMetric.STEPS -> Icons.AutoMirrored.Outlined.DirectionsWalk
    ChallengeMetric.SLEEP7 -> Icons.Outlined.Bedtime
    ChallengeMetric.RECOVERY -> Icons.Outlined.Bolt
    ChallengeMetric.WORKOUTS -> Icons.Outlined.FitnessCenter
    ChallengeMetric.ACTIVE_KCAL -> Icons.Outlined.LocalFireDepartment
}

internal fun ChallengeMetric.tint(): Color = when (this) {
    ChallengeMetric.STEPS -> StepsColor
    ChallengeMetric.SLEEP7 -> SleepColor
    ChallengeMetric.RECOVERY -> Palette.recovery
    ChallengeMetric.WORKOUTS -> Palette.strain
    ChallengeMetric.ACTIVE_KCAL -> KcalColor
}

internal val StrainIcon = Icons.Outlined.Speed

internal fun sleepText(min: Int?): String? = min?.let { "${it / 60}h ${"%02d".format(Locale.US, it % 60)}m" }
internal fun grouped(v: Int?): String? = v?.let { "%,d".format(Locale.US, it) }
internal fun oneDecimal(v: Double?): String? = v?.let { String.format(Locale.US, "%.1f", it) }

/** "just now", "12m ago", "3h ago", "2d ago". */
internal fun ago(at: Instant?, now: Instant = Instant.now()): String? {
    at ?: return null
    val d = Duration.between(at, now).coerceAtLeast(Duration.ZERO)
    return when {
        d.toMinutes() < 1 -> "just now"
        d.toMinutes() < 60 -> "${d.toMinutes()}m ago"
        d.toHours() < 24 -> "${d.toHours()}h ago"
        else -> "${d.toDays()}d ago"
    }
}

/**
 * Three concentric rings for a friend's day: recovery outside, sleep against 8 hours, then steps
 * against 10,000. A ring they don't share stays an empty track.
 */
@Composable
internal fun DayRings(day: SocialDay?, size: Dp = 52.dp, stroke: Dp = 5.dp) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(day) { sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val parts = listOf(
        Palette.recovery(day?.recovery) to day?.recovery?.let { it / 100f },
        SleepColor to day?.sleepMin?.let { it / 480f },
        StepsColor to day?.steps?.let { it / 10_000f },
    )
    val track = Palette.track
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        parts.forEachIndexed { i, (color, fraction) ->
            val inset = w / 2 + i * (w + 2.dp.toPx())
            val tl = Offset(inset, inset)
            val sz = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
            val f = (fraction ?: 0f).coerceIn(0f, 1f) * sweep.value
            if (f > 0.005f) drawArc(color, -90f, 360f * f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** A small ring with a value inside and a label under it. */
@Composable
internal fun ValueRing(fraction: Float?, color: Color, value: String?, label: String, modifier: Modifier = Modifier, size: Dp = 74.dp) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(fraction) { sweep.animateTo((fraction ?: 0f).coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size)) {
                val w = 6.dp.toPx()
                val tl = Offset(w / 2, w / 2)
                val sz = Size(this.size.width - w, this.size.height - w)
                drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
                if (sweep.value > 0.005f) drawArc(color, -90f, 360f * sweep.value, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text(
                value ?: "Off",
                style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.24f).sp),
                color = if (value == null) Palette.textMuted else Palette.textPrimary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tiny tag: "Recovery", "Paused", "You". */
@Composable
internal fun Tag(text: String, tint: Color = Palette.textSecondary, background: Color = Palette.surfaceHigh) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(8.dp)).background(background).padding(horizontal = 7.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1,
    )
}

internal fun score(v: Double?): Int? = v?.roundToInt()

// ---- Metrics a friend and you can be compared on --------------------------------------------------

/** One comparable measure: how to read it from a day, show it, judge it, and how full its ring is. */
internal data class MetricDef(
    val key: String,
    val label: String,
    val category: ShareCategory,
    val color: Color,
    val icon: ImageVector,
    val value: (SocialDay) -> Double?,
    val format: (Double) -> String,
    /** A full ring; null when this measure has no ring. */
    val ringMax: Double?,
    val lowerIsBetter: Boolean = false,
    /** The word under a ring and its colour. */
    val status: (Double) -> Pair<String, Color>,
    val unitDay: String,
)

internal object Metrics {
    val recovery = MetricDef(
        "recovery", "Recovery", ShareCategory.RECOVERY, Palette.recovery, Icons.Outlined.Bolt, { it.recovery?.toDouble() }, { "${it.roundToInt()}%" }, 100.0,
        status = { v -> when { v >= 67 -> "Green" to Palette.good; v >= 34 -> "Yellow" to Palette.warning; else -> "Red" to Palette.critical } },
        unitDay = "recovery",
    )
    val sleep = MetricDef(
        "sleep", "Sleep", ShareCategory.SLEEP, SleepColor, Icons.Outlined.Bedtime, { it.sleepMin?.toDouble() }, { sleepText(it.roundToInt()).orEmpty() }, 480.0,
        status = { v -> when { v >= 420 -> "Good night" to SleepColor; v >= 360 -> "Okay night" to Palette.warning; else -> "Short night" to Palette.critical } },
        unitDay = "of sleep",
    )
    val strain = MetricDef(
        "strain", "Strain", ShareCategory.ACTIVITY, Palette.strain, Icons.Outlined.Speed, { it.strain }, { oneDecimal(it).orEmpty() }, 21.0,
        status = { v -> when { v < 8 -> "Light" to Palette.textSecondary; v < 14 -> "Moderate" to Palette.strain; v < 18 -> "High" to Palette.warning; else -> "All out" to Palette.critical } },
        unitDay = "strain",
    )
    val steps = MetricDef(
        "steps", "Steps", ShareCategory.ACTIVITY, StepsColor, Icons.AutoMirrored.Outlined.DirectionsWalk, { it.steps?.toDouble() }, { grouped(it.roundToInt()).orEmpty() }, 10_000.0,
        status = { v -> when { v >= 10_000 -> "Goal hit" to Palette.good; v >= 6000 -> "On track" to StepsColor; else -> "Quiet day" to Palette.textSecondary } },
        unitDay = "steps",
    )
    val kcal = MetricDef(
        "kcal", "Active calories", ShareCategory.ACTIVITY, KcalColor, Icons.Outlined.LocalFireDepartment, { it.activeKcal?.toDouble() }, { "${grouped(it.roundToInt())} kcal" }, null,
        status = { "" to Palette.textSecondary }, unitDay = "active kcal",
    )
    val hrv = MetricDef(
        "hrv", "HRV", ShareCategory.HEART, Color(0xFF8B7CF6), Icons.Outlined.FavoriteBorder, { it.hrv }, { "${it.roundToInt()} ms" }, null,
        status = { "" to Palette.textSecondary }, unitDay = "HRV",
    )
    val rhr = MetricDef(
        "rhr", "Resting heart rate", ShareCategory.HEART, HeartColor, Icons.Outlined.FavoriteBorder, { it.rhr?.toDouble() }, { "${it.roundToInt()} bpm" }, null,
        lowerIsBetter = true, status = { "" to Palette.textSecondary }, unitDay = "resting HR",
    )
    val stress = MetricDef(
        "stress", "Stress", ShareCategory.STRESS, Color(0xFFD9871E), Icons.Outlined.SelfImprovement, { it.stress }, { String.format(Locale.US, "%.1f", it) }, null,
        lowerIsBetter = true, status = { "" to Palette.textSecondary }, unitDay = "stress",
    )
    val rings = listOf(recovery, sleep, strain, steps)
    val weekly = listOf(recovery, sleep, steps, strain, kcal, hrv, rhr, stress)
}
