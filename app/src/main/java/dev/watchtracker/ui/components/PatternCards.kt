package dev.watchtracker.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bed
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.*
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette

/** A category's card colours: pastel fill, deeper shade for pattern, and ink for text. */
data class CardTheme(val fill: Color, val deep: Color, val ink: Color, val glyph: Glyph)

object CardThemes {
    val sleep = CardTheme(Color(0xFFB9A6F3), Color(0xFF8B73E0), Color(0xFF1C1430), Glyph.MOON)
    val recovery = CardTheme(Color(0xFF8FD9B8), Color(0xFF4FB98C), Color(0xFF0E2A1E), Glyph.PLUS)
    val strain = CardTheme(Color(0xFF86BEF8), Color(0xFF4E95E6), Color(0xFF0C2238), Glyph.STAIRS)
    val stress = CardTheme(Color(0xFFF5B27F), Color(0xFFE88A47), Color(0xFF3A1E0B), Glyph.WAVE)
    val goals = CardTheme(Color(0xFFF1D27A), Color(0xFFE0B23C), Color(0xFF382B07), Glyph.TARGET)
    val health = CardTheme(Color(0xFFF2A9C8), Color(0xFFE07AA6), Color(0xFF3A1024), Glyph.HEART)
    val cycle = CardTheme(Color(0xFFF5A99F), Color(0xFFE2705F), Color(0xFF3B120C), Glyph.CORNER)
    val atom = CardTheme(Color(0xFF86B5FA), Color(0xFF5374CC), Color(0xFF0C1E3A), Glyph.SPARK)
}

/** Colour + pixel glyph for each metric, so a number looks the same wherever it appears. */
object MetricThemes {
    val steps = CardThemes.strain.copy(glyph = Glyph.STAIRS)
    val calories = CardThemes.stress.copy(glyph = Glyph.BOLT)
    val heartRate = CardThemes.health.copy(glyph = Glyph.HEART)
    val hrv = CardThemes.recovery.copy(glyph = Glyph.PLUS)
    val respiration = CardThemes.stress.copy(glyph = Glyph.WAVE)
    val oxygen = CardThemes.health.copy(glyph = Glyph.CROSS)
    val sleep = CardThemes.sleep
    val time = CardThemes.sleep.copy(glyph = Glyph.CORNER)
    val workouts = CardThemes.strain.copy(glyph = Glyph.BOLT)
    val report = CardThemes.goals
}

/** Ambient highlight for larger illustrated headers. */
internal fun DrawScope.pixelPattern(theme: CardTheme, seed: Int) {
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(.25f), Color.Transparent),
        Offset(size.width*.85f, size.height*.12f), size.maxDimension*.8f),radius=size.maxDimension)
}

internal fun CardTheme.symbol() = when (glyph) {
    Glyph.SPARK -> Icons.Outlined.AutoAwesome
    Glyph.PLUS -> Icons.Outlined.MonitorHeart
    Glyph.STAIRS -> Icons.Outlined.BarChart
    Glyph.CORNER -> Icons.Outlined.Schedule
    Glyph.MOON -> Icons.Outlined.Bedtime
    Glyph.HEART -> Icons.Outlined.Favorite
    Glyph.BOLT -> Icons.Outlined.Bolt
    Glyph.WAVE -> Icons.Outlined.Air
    Glyph.CROSS -> Icons.Outlined.Bloodtype
    Glyph.TARGET -> Icons.Outlined.CalendarMonth
}

@Composable
private fun Modifier.metricSurface() = shadow(4.dp,RoundedCornerShape(16.dp),ambientColor=Color.Black.copy(.21f),
    spotColor=Color.Black.copy(.23f)).background(Palette.surface)

@Composable
fun MetricTile(
    theme: CardTheme,
    label: String,
    value: String?,
    unit: String?,
    sub: String?,
    spark: List<Double?>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    seed: Int = 0,
) {
    val shape = dev.watchtracker.ui.components.CardShape
    val ink = Palette.textPrimary
    val muted = if (Palette.isDark) Color(0xFFB4B5BA) else Color(0xFF737579)
    val report = theme == MetricThemes.report
    val largeText = LocalDensity.current.fontScale > 1.25f
    val hasTrend = spark.count { it?.isFinite() == true } >= 2
    val caption = when {
        report -> if (hasTrend) "Strain trend" else "View report"
        sub == "Right on your avg" -> "At your average"
        else -> sub
    }
    val accent = when {
        report || value == null -> muted
        sub?.startsWith("+") == true -> if (Palette.isDark) Color(0xFF89B9FF) else Color(0xFF3568B4)
        sub?.startsWith("-") == true -> if (Palette.isDark) Color(0xFFFFBC85) else Color(0xFFB4571F)
        sub == "Right on your avg" -> if (Palette.isDark) Color(0xFF8ADAB0) else Color(0xFF277E52)
        else -> muted
    }
    val trendColor = if (Palette.isDark) theme.fill else theme.deep
    val symbol = when (theme) {
        MetricThemes.heartRate -> Icons.Filled.Favorite
        MetricThemes.sleep -> Icons.Filled.Bed
        else -> theme.symbol()
    }
    val style = TextStyle(fontFamily = dev.watchtracker.ui.theme.Heading, fontWeight = FontWeight.Medium, color = muted)
    // Dashboard supplies the press effect. A second instance would fire two haptic ticks.
    Column(
        modifier.cardSurface(shape).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 107.dp).padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(symbol, null, Modifier.size(17.dp), tint = muted.copy(.54f))
            BasicText(
                label, style = style.copy(fontSize = 16.sp, lineHeight = 20.sp),
                maxLines = if (largeText) Int.MAX_VALUE else 1,
                autoSize = if (largeText) null else TextAutoSize.StepBased(12.sp, 16.sp),
            )
        }
        val reading = buildAnnotatedString {
            append(if (report && value == "7d") "7 days" else value ?: "—")
            if (value != null && !unit.isNullOrBlank()) {
                withStyle(SpanStyle(fontSize = .63.em, color = muted)) { append(" $unit") }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                reading, Modifier.weight(1f),
                style = style.copy(fontSize = 24.sp, lineHeight = 29.sp, color = ink, letterSpacing = (-.4).sp),
                maxLines = if (largeText) 2 else 1,
                autoSize = TextAutoSize.StepBased(if (largeText) 16.sp else 15.sp, 24.sp),
            )
            if (hasTrend && !largeText) {
                TrendSparkline(spark, trendColor, Modifier.fillMaxWidth(.33f).height(29.dp))
            }
        }
        if (caption != null) {
            BasicText(
                caption, style = style.copy(fontSize = 14.sp, lineHeight = 19.sp, color = accent),
                maxLines = if (largeText) Int.MAX_VALUE else 2,
            )
        }
        if (hasTrend && largeText) {
            TrendSparkline(spark, trendColor, Modifier.fillMaxWidth().height(30.dp))
        }
    }
}

@Composable
fun PatternCard(
    theme: CardTheme,
    title: String,
    value: String,
    caption: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 162.dp,
    height: Dp = 126.dp,
    seed: Int = 0,
) {
    Column(modifier.width(width).heightIn(min=height).metricSurface()
        .clickable(role=Role.Button,onClick=onClick).padding(13.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            GlyphChip(theme,size=28.dp)
            Text(title, Modifier.weight(1f).padding(start=7.dp),fontFamily=Heading,fontSize=14.sp,color=Palette.textSecondary)
            Chevron(Palette.textMuted,14.dp)
        }
        Text(value,fontFamily=Heading,fontSize=23.sp,color=Palette.textPrimary,maxLines=1)
        Text(caption,fontSize=12.sp,lineHeight=16.sp,color=Palette.textSecondary,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
fun ThemedTile(
    theme: CardTheme,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    pattern: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Box(modifier.metricSurface(),content=content)
}
