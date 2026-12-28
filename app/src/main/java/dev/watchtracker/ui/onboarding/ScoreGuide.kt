package dev.watchtracker.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.RecoveryZone
import dev.watchtracker.domain.Scoring
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class GuideItem(val icon: ImageVector, val title: String, val detail: String)
internal data class GuideExample(val percent: Int, val caption: String)

/** The same scales and colors as the Today dials. Examples never read or write health data. */
internal enum class GuidePage(
    val title: String,
    val summary: String,
    val colors: List<Color>,
    val example: GuideExample?,
    val section: String,
    val items: List<GuideItem>,
) {
    STRAIN(
        "Strain", "Your effort since midnight",
        listOf(Color(0xFFFFE986), Color(0xFFFFB400), Color(0xFFFF7612)),
        GuideExample((12.6 / Scoring.MAX_STRAIN * 100).roundToInt(), "12.6 of ${Scoring.MAX_STRAIN.toInt()} strain points"),
        "How strain builds",
        listOf(
            GuideItem(Icons.Rounded.LocalFireDepartment, "Intensity", "The higher your pulse rises above rest, the faster strain builds."),
            GuideItem(Icons.Rounded.Schedule, "Time in motion", "Longer efforts add up, even outside a workout."),
            GuideItem(Icons.Rounded.Speed, "The scale", "Each point takes more effort than the last. The ring resets at midnight."),
        ),
    ),
    RECOVERY(
        "Recovery", "How ready you are for activity",
        listOf(Color(0xFFEFEF00), Color(0xFF97E200), Color(0xFF00B30C)),
        GuideExample(82, "${RecoveryZone.of(82).label} zone · High recovery"),
        "What shapes recovery",
        listOf(
            GuideItem(Icons.Rounded.Favorite, "Resting heart rate", "A lower resting pulse than usual raises your score."),
            GuideItem(Icons.Rounded.MonitorHeart, "Heart rate variability", "When available, your overnight HRV is compared with your recent nights."),
            GuideItem(Icons.Rounded.Bedtime, "Sleep and strain", "Meeting your sleep goal helps. High strain yesterday can lower today’s score."),
        ),
    ),
    SLEEP(
        "Sleep", "How close you came to your sleep goal",
        listOf(Color(0xFFB0D4FF), Color(0xFF8398ED), Color(0xFF6245DA)),
        GuideExample(90, "7h 12m asleep · 8h goal"),
        "Reading your night",
        listOf(
            GuideItem(Icons.Rounded.Bedtime, "Time asleep", "The ring fills as you reach your goal. Time marked awake doesn’t count."),
            GuideItem(Icons.Rounded.BarChart, "Sleep stages", "If your watch records stages, the chart shows your longest sleep session."),
            GuideItem(Icons.Rounded.Timelapse, "Sleep efficiency", "The share of time in bed spent asleep. It’s separate from the ring score."),
        ),
    ),
    FIRST_NIGHT(
        "Your first night", "Three steps to get your first readings",
        listOf(Color(0xFFACE4EC), Color(0xFF8EA7EF), Color(0xFF7767C5)),
        null, "",
        listOf(
            GuideItem(Icons.Rounded.BatteryChargingFull, "Charge your watch", "Leave enough battery to last until morning."),
            GuideItem(Icons.Rounded.Bedtime, "Wear it to bed", "Keep the sensor resting comfortably against your wrist."),
            GuideItem(Icons.Rounded.Sync, "Sync in the morning", "Open your watch app, then Open Health. If data is missing, check sharing in Health Connect."),
        ),
    ),
}

@Composable
internal fun ScoreGuide(page: GuidePage, onPage: (GuidePage?) -> Unit) {
    val back = { onPage(GuidePage.entries.getOrNull(page.ordinal - 1)) }
    BackHandler(onBack = back)
    val tint = animateColorAsState(page.colors[1], tween(320), label = "Guide wash")
    val dark = Palette.isDark
    Box(Modifier.fillMaxSize().background(Palette.background), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxWidth().height(410.dp).drawWithCache {
            val wash = Brush.radialGradient(
                listOf(tint.value.copy(if (dark) .16f else .25f), Color.Transparent),
                center = Offset(size.width / 2, size.height * .39f), radius = size.height * .61f,
            )
            onDrawBehind { drawRect(wash) }
        }.grain(.025f))
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepBars(GuidePage.entries.size, page.ordinal, 1f, Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { onPage(null) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Close", tint = Palette.textPrimary)
                }
            }
            AnimatedContent(
                page, modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { dir * it / 5 }) togetherWith
                        (fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { -dir * it / 7 })
                },
                label = "Ring guide",
            ) { current ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(current.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                        color = Palette.textPrimary, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(5.dp))
                    Text(current.summary, style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp, lineHeight = 21.sp, lineBreak = LineBreak.Heading,
                    ), color = Palette.textPrimary.copy(.8f), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    if (current.example != null) {
                        ExampleDial(current.colors, current.example)
                        Spacer(Modifier.height(24.dp))
                        GuideDetails(current)
                    } else {
                        FirstNightCards(current.items)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(back, size = 52.dp) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Palette.textPrimary) }
                Spacer(Modifier.weight(1f))
                val next = GuidePage.entries.getOrNull(page.ordinal + 1)
                BigButton(if (next == null) "Done" else "Next", { onPage(next) }, Modifier.width(120.dp))
            }
        }
    }
}

@Composable
internal fun ExampleDial(colors: List<Color>, example: GuideExample) {
    val fill = remember(example) { Animatable(0f) }
    val fraction = example.percent / 100f
    LaunchedEffect(example) { fill.animateTo(fraction, tween(760)) }
    val dark = Palette.isDark
    val face = Palette.surface
    val ink = Palette.textPrimary
    val rim = if (dark) Palette.surfaceHigh else Color(0xFFF2F3F6)
    val diameter = 174.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)
    Box(
        Modifier.size(diameter)
            .clearAndSetSemantics { contentDescription = "Example, ${example.percent} percent" }
            .shadow(12.dp, CircleShape, clip = false, spotColor = colors.last().copy(.46f))
            .drawWithCache {
                val d = size.minDimension
                val radius = d * .396f
                val width = d * .078f
                val origin = size.center - Offset(radius, radius)
                val extent = Size(radius * 2, radius * 2)
                val shell = Brush.verticalGradient(listOf(lerp(face, colors[0], .06f), rim, face))
                val band = Brush.sweepGradient(0f to colors.first(), fraction * .55f to colors[1],
                    fraction to colors.last(), 1f to colors.first())
                val track = Stroke(width)
                val stroke = Stroke(width, cap = StrokeCap.Round)
                val halo = Stroke(width * 1.35f, cap = StrokeCap.Round)
                val marks = List(60) { i ->
                    val radians = Math.PI * 2 * i / 60
                    Offset(cos(radians).toFloat(), sin(radians).toFloat())
                }
                val majorInk = ink.copy(.44f)
                val minorInk = ink.copy(.18f)
                onDrawBehind {
                    drawCircle(shell)
                    marks.forEachIndexed { i, axis ->
                        val major = i % 5 == 0
                        drawLine(if (major) majorInk else minorInk,
                            center + axis * (d * .455f), center + axis * (d * if (major) .48f else .468f),
                            d * if (major) .007f else .004f, cap = StrokeCap.Round)
                    }
                    drawCircle(ink.copy(.09f), radius, style = track)
                    val sweep = 360f * fill.value
                    if (sweep > 0) rotate(-90f) {
                        drawArc(band, 0f, sweep, false, origin, extent, alpha = .16f, style = halo)
                        drawArc(band, 0f, sweep, false, origin, extent, style = stroke)
                        drawCircle(colors.first(), width / 2, center + Offset(radius, 0f))
                        rotate(sweep) { drawCircle(Color.White, width * .24f, center + Offset(radius, 0f)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.size(diameter * .635f).shadow(4.dp, CircleShape).background(face, CircleShape),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text("${example.percent}%", color = ink, fontFamily = Heading, fontSize = 35.sp, lineHeight = 39.sp,
                letterSpacing = (-1).sp, maxLines = 1)
            Text("Example", style = MaterialTheme.typography.labelMedium, color = ink.copy(.72f))
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(example.caption, style = MaterialTheme.typography.titleMedium, color = ink, textAlign = TextAlign.Center)
}

@Composable
private fun GuideDetails(page: GuidePage) {
    val shape = RoundedCornerShape(20.dp)
    val accent = page.colors[1]
    val ink = Palette.textPrimary
    Column(Modifier.fillMaxWidth().background(lerp(Palette.surface, Palette.track, .48f), shape)) {
        Text(page.section, Modifier.padding(horizontal = 16.dp, vertical = 10.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = ink.copy(.75f))
        Column(Modifier.fillMaxWidth().shadow(5.dp, shape, spotColor = Color(0x26191C29))
            .background(Palette.surface, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            page.items.forEach { item ->
                Row {
                    Box(Modifier.size(32.dp).background(accent.copy(.16f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(item.icon, null, Modifier.size(18.dp), tint = lerp(page.colors.last(), ink, if (Palette.isDark) .48f else .32f))
                    }
                    Spacer(Modifier.width(12.dp))
                    GuideCopy(item, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GuideCopy(item: GuideItem, modifier: Modifier) {
    Column(modifier) {
        Text(item.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Spacer(Modifier.height(3.dp))
        Text(item.detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary.copy(.72f))
    }
}

@Composable
private fun FirstNightCards(items: List<GuideItem>) {
    val shape = RoundedCornerShape(20.dp)
    val face = Palette.surface
    val ink = Palette.textPrimary
    val accents = listOf(Color(0xFFFFB400), Color(0xFF8B84EF), Color(0xFF24B8A3))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEachIndexed { index, item ->
            val accent = accents[index]
            Row(Modifier.fillMaxWidth().shadow(4.dp, shape, spotColor = Color(0x20191C29))
                .background(Brush.horizontalGradient(listOf(face, face, lerp(face, accent, .12f))), shape)
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text((index + 1).toString(), style = MaterialTheme.typography.titleLarge, color = ink.copy(.52f))
                    Spacer(Modifier.height(12.dp))
                    GuideCopy(item, Modifier.fillMaxWidth())
                }
                Spacer(Modifier.width(12.dp))
                val watch = RoundedCornerShape(19.dp)
                Box(Modifier.size(72.dp, 106.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(40.dp, 106.dp).background(
                        Brush.horizontalGradient(listOf(lerp(face, accent, .36f), lerp(face, accent, .18f), lerp(face, accent, .38f))),
                        RoundedCornerShape(12.dp),
                    ))
                    Box(Modifier.size(64.dp, 71.dp).shadow(5.dp, watch).background(
                        Brush.linearGradient(listOf(lerp(face, ink, .18f), face, lerp(face, ink, .26f))), watch,
                    ).padding(4.dp).background(lerp(face, accent, .06f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(item.icon, null, Modifier.size(32.dp), tint = lerp(accent, ink, .22f))
                    }
                }
            }
        }
    }
}

/** Jump directly to a metric. The guide stays optional and never advances sign-in. */
@Composable
internal fun GuideWelcome(back: () -> Unit, open: (GuidePage) -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            dev.watchtracker.ui.atom.Atom(size = 88.dp, color = dev.watchtracker.ui.atom.AtomColor.SKY)
            Text("Get to know your rings", Modifier.padding(vertical = 16.dp).semantics { heading() },
                color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            GuidePage.entries.forEach { page ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                    .background(Palette.surface).clickable(role = Role.Button) { open(page) }.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Canvas(Modifier.size(30.dp)) {
                        val stroke = 4.dp.toPx()
                        drawCircle(page.colors.first().copy(.22f), size.width / 2 - stroke / 2, style = Stroke(stroke))
                        drawArc(Brush.sweepGradient(page.colors), -90f, 270f, false, Offset(stroke / 2, stroke / 2),
                            Size(size.width - stroke, size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(page.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(page.summary, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                    dev.watchtracker.ui.components.Chevron()
                }
            }
        }
        BigButton("Start guide", { open(GuidePage.entries.first()) }, Modifier.padding(top = 10.dp))
        BigButton("Back to setup", back, Modifier.padding(top = 8.dp), primary = false)
    }
}
