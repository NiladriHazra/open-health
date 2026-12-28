package dev.watchtracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.watchtracker.R
import dev.watchtracker.domain.RecoveryZone
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.StressLevel

/** Neutral tokens follow light/dark mode; the metric colours stay the same in both. */
object Palette {
    /** Which palette is active; set once at the root from the user's theme setting. */
    var isDark by mutableStateOf(true)

    /** Current part of the day (local time), for time-of-day artwork. */
    var phase by mutableStateOf(dev.watchtracker.domain.DayPhase.MORNING)

    private fun pick(dark: Long, light: Long) = Color(if (isDark) dark else light)

    val background get() = pick(0xFF0F0F0F, 0xFFF7F7FC)
    val surface get() = pick(0xFF1B1B1B, 0xFFFFFFFF)
    val surfaceTop get() = surface
    val surfaceHigh get() = pick(0xFF252525, 0xFFEDEFF3)
    /** Small square behind icons inside cards. */
    val chip get() = pick(0xFF111111, 0xFFF1F3F6)
    val track get() = pick(0xFF2B2B2B, 0xFFE3E6EB)
    val hairline get() = pick(0xFF3A3A3A, 0xFFD9DDE3)
    val divider get() = pick(0xFF262626, 0xFFE7E9ED)
    val grid get() = pick(0xFF242424, 0xFFECEEF1)
    /** Overlay ink: white on dark, near-black on light. Use with low alpha for lines and washes. */
    val ink get() = if (isDark) Color.White else Color(0xFF0B0D12)

    val textPrimary get() = pick(0xFFFFFFFF, 0xFF14161A)
    val textSecondary get() = pick(0xFFADB1BB, 0xFF535B68)
    val textMuted get() = pick(0xFF999DA8, 0xFF636773)
    /** Accent for highlighted words and links. */
    val accent get() = pick(0xFF7DB4F5, 0xFF1F6FD6)

    val sleep = Color(0xFFB5653F)
    val sleepDeep = Color(0xFF7A3E22)
    val recovery = Color(0xFF34A27C)
    val strain = Color(0xFF2F6FD1)
    val strainDeep = Color(0xFF1F4E9A)

    // Recovery zones; always shown with the zone name too.
    val good = Color(0xFF34A27C)
    val warning = Color(0xFFD4A23A)
    val critical = Color(0xFFC4553F)

    /** Sequential blues for HR zones 1..5, brighter = harder. */
    val zones = listOf(
        Color(0xFF1C3A66),
        Color(0xFF2753A0),
        Color(0xFF2F6FD1),
        Color(0xFF6A9BE6),
        Color(0xFFB3CDF4),
    )

    fun recovery(score: Int?): Color = when (score?.let(RecoveryZone::of)) {
        RecoveryZone.GREEN -> good
        RecoveryZone.YELLOW -> warning
        RecoveryZone.RED -> critical
        null -> textMuted
    }

    /** Sequential coppers by depth: lighter = closer to awake. */
    fun stage(stage: SleepStage): Color = when (stage) {
        SleepStage.AWAKE -> Color(0xFFE8E8E8)
        SleepStage.REM -> Color(0xFFE3A07A)
        SleepStage.LIGHT -> Color(0xFFB5653F)
        SleepStage.DEEP -> Color(0xFF6E3519)
        SleepStage.SLEEPING -> Color(0xFFB5653F)
    }

    fun stress(level: StressLevel): Color = when (level) {
        StressLevel.LOW -> Color(0xFFB5653F)
        StressLevel.MEDIUM -> Color(0xFF2E8C6B)
        StressLevel.HIGH -> Color(0xFF3DDC97)
    }
}


private val interSemi = Font(R.font.inter_semibold, FontWeight.SemiBold)

/** Text: Inter, the closest open face to the one iOS uses. */
val Body = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium),
    interSemi, Font(R.font.inter_bold, FontWeight.Bold),
)

/** Titles and numbers are always the semibold cut, whichever weight a style asks for. */
val Heading = FontFamily(
    Font(R.font.inter_semibold, FontWeight.Medium), interSemi, Font(R.font.inter_bold, FontWeight.Bold),
)

/** Scores share the heading face, so a number looks the same on every screen. */
val Condensed = Heading

private val typography = Typography(
    // Numerals.
    displayLarge = TextStyle(fontFamily = Condensed, fontSize = 56.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.8).sp),
    displayMedium = TextStyle(fontFamily = Condensed, fontSize = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.1).sp),
    displaySmall = TextStyle(fontFamily = Condensed, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp),
    // Text hierarchy.
    headlineLarge = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.35).sp),
    titleLarge = TextStyle(fontFamily = Heading, fontSize = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = Body, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontFamily = Heading, fontSize = 16.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = (-0.1).sp),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-0.1).sp),
    labelLarge = TextStyle(fontFamily = Body, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    labelMedium = TextStyle(fontFamily = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp),
    labelSmall = TextStyle(fontFamily = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.1).sp),
)

@Composable
fun WatchTrackerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (Palette.isDark) darkColorScheme(
            primary = Palette.textPrimary,
            onPrimary = Palette.background,
            background = Palette.background,
            onBackground = Palette.textPrimary,
            surface = Palette.surface,
            onSurface = Palette.textPrimary,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.textSecondary,
            surfaceContainer = Palette.surface,
            surfaceContainerHighest = Palette.surfaceHigh,
            outline = Palette.divider,
        ) else lightColorScheme(
            primary = Palette.textPrimary,
            onPrimary = Palette.background,
            background = Palette.background,
            onBackground = Palette.textPrimary,
            surface = Palette.surface,
            onSurface = Palette.textPrimary,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.textSecondary,
            surfaceContainer = Palette.surface,
            surfaceContainerLow = Palette.surface,
            surfaceContainerHigh = Palette.surface,
            surfaceContainerHighest = Palette.surfaceHigh,
            outline = Palette.divider,
        ),
        typography = typography,
    ) {
        dev.watchtracker.ui.components.AppGlassTheme {
            // App-wide haptics: crisp ticks for every existing call, a tap on every default
            // clickable, and a bump at the ends of every scrolling list (see Haptics.kt).
            val view = androidx.compose.ui.platform.LocalView.current
            val haptics = remember(view) { dev.watchtracker.ui.components.AppHaptics(view) }
            val overscroll = androidx.compose.foundation.LocalOverscrollFactory.current
            androidx.compose.runtime.CompositionLocalProvider(
                dev.watchtracker.ui.components.LocalReducedMotion provides dev.watchtracker.ui.components.systemReducedMotion(),
                androidx.compose.ui.platform.LocalHapticFeedback provides haptics,
                androidx.compose.foundation.LocalIndication provides dev.watchtracker.ui.components.HapticIndication(dev.watchtracker.ui.liquid.RowHighlight),
                // Clickable surfaces ask Material for a ripple directly. Rows here dim instead.
                androidx.compose.material3.LocalRippleConfiguration provides null,
                androidx.compose.foundation.LocalOverscrollFactory provides remember(overscroll, haptics) {
                    overscroll?.let { dev.watchtracker.ui.components.HapticOverscrollFactory(it, haptics) }
                },
                content = content,
            )
        }
    }
}
