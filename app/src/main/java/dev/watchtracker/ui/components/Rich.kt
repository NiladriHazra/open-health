package dev.watchtracker.ui.components

import androidx.compose.foundation.layout.heightIn
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import io.github.neoruaa.glasmio.glass.GlassSurface

import androidx.compose.material.icons.filled.Close
import androidx.compose.animation.core.VisibilityThreshold
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.AiText
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

// ---------------------------------------------------------------------------------------------
// Markdown (the subset the coach is asked to use: paragraphs, "- " bullets, ### headings, **bold**).
// ---------------------------------------------------------------------------------------------

private fun inline(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)) { append(part) }
        else withStyle(SpanStyle(color = color)) { append(part) }
    }
}

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.textSecondary,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        text.trim().lines().filter { it.isNotBlank() }.forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("- ") || line.startsWith("* ") || line.startsWith("• ") -> Row {
                    Box(
                        Modifier
                            .padding(top = 8.dp, end = 10.dp)
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Palette.textSecondary),
                    )
                    Text(inline(line.drop(2), color), style = style)
                }
                line.startsWith("#") -> Text(inline(line.trimStart('#').trim(), Palette.textPrimary), style = MaterialTheme.typography.titleMedium)
                else -> Text(inline(line, color), style = style)
            }
        }
    }
}

/** Primary actions use the theme foreground. Secondary actions keep a translucent fill. */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** Drawn in place of [icon], e.g. Atom himself on "Ask Atom". */
    leading: (@Composable () -> Unit)? = null,
) {
    GlassCapsule(onClick, modifier, tint = if (primary) Palette.textPrimary else null, minHeight = 40.dp) {
        if (leading != null) leading()
        else if (icon != null) Icon(icon, null, modifier = Modifier.size(18.dp))
        Text(label)
    }
}

/** A compact pill for the one action inside a card. It looks 30dp tall and keeps a full-size touch area. */
@Composable
internal fun CardPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, quiet: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Box(modifier.heightIn(min = 48.dp).pressSquish().clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 30.dp).background(if (quiet) Palette.textPrimary.copy(alpha = if (Palette.isDark) .13f else .06f) else Palette.textPrimary, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = (if (quiet) Palette.textPrimary else Palette.background))
            Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = (if (quiet) Palette.textPrimary else Palette.background), maxLines = 1)
        }
    }
}

/** "Explore Insights →" style text link. */
@Composable
fun ArrowLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Palette.textPrimary, modifier = Modifier.size(16.dp))
    }
}

/** Outlined callout used for plain-language insights under charts. */
@Composable
fun InsightCard(text: String, modifier: Modifier = Modifier, link: String? = null, onLink: (() -> Unit)? = null) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Palette.hairline, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        if (link != null && onLink != null) {
            Spacer(Modifier.height(6.dp))
            ArrowLink(link, onLink)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// AI card used for the day in review and the weekly summary.
// ---------------------------------------------------------------------------------------------

@Composable
fun AiCard(
    title: String,
    text: AiText?,
    enabled: Boolean,
    onGenerate: (force: Boolean) -> Unit,
    onSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Panel(
        modifier,
        title = title,
    ) {
        when {
            !enabled -> Column {
                Text(
                    "Turn on Atom for your briefing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textSecondary,
                )
                Spacer(Modifier.height(12.dp))
                PillButton("Set up Atom", onSetup)
            }
            text == null -> PillButton("Generate", { onGenerate(false) })
            text.error != null -> Column {
                Text(text.error, style = MaterialTheme.typography.bodySmall, color = Palette.critical)
                Spacer(Modifier.height(10.dp))
                PillButton("Try again", { onGenerate(true) }, primary = false)
            }
            text.text.isEmpty() && text.loading -> ThinkingDots(label = "Atom is reading your data")
            else -> MarkdownText(text.text, color = Palette.textPrimary.copy(alpha = 0.85f))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Detail screen chrome.
// ---------------------------------------------------------------------------------------------

/** Back arrow, centred title with a date switcher underneath, info button; then scrolling content. */
@Composable
fun DetailScaffold(
    title: String,
    date: LocalDate?,
    onBack: () -> Unit,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onInfo: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 6.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                // Sheet header: big title on the left, info and a close button on the right.
                Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title,
                            Modifier.weight(1f),
                            style = androidx.compose.ui.text.TextStyle(fontFamily = dev.watchtracker.ui.theme.Heading, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = 30.sp, letterSpacing = (-0.6).sp),
                            color = Palette.textPrimary,
                            maxLines = 1,
                        )
                        if (onInfo != null) {
                            TitleAction(Icons.Outlined.Info, "About", onInfo)
                            Spacer(Modifier.width(8.dp))
                        }
                        TitleAction(Icons.Filled.Close, "Close", onBack)
                    }
                    if (date != null) {
                        Spacer(Modifier.height(10.dp))
                        DateNav(date, onPrev, onNext, onOpenCalendar = onOpenCalendar)
                    }
                }
            }
            content()
        }
        StatusBarScrim()
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    GlassIconButton(onClick, modifier, size = 48.dp) {
        Icon(icon, label, modifier = Modifier.size(22.dp))
    }
}

/**
 * Floating card that drops in from the top with a little overshoot. Tap to act; flick it
 * sideways or up to dismiss (it follows the finger with some resistance and springs back if the
 * flick is too short). Pass [autoDismissMillis] = null to keep it until the user acts.
 */
@Composable
fun TopBanner(
    visible: Boolean,
    title: String,
    message: String,
    onTap: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    autoDismissMillis: Long? = 6000,
) {
    if (autoDismissMillis != null) {
        LaunchedEffect(visible) {
            if (visible) {
                kotlinx.coroutines.delay(autoDismissMillis)
                onDismiss()
            }
        }
    }
    val dx = remember { Animatable(0f) }
    val dy = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            dx.snapTo(0f)
            dy.snapTo(0f)
        }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val back = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.55f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = androidx.compose.animation.slideInVertically(
            androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow, visibilityThreshold = androidx.compose.ui.unit.IntOffset.VisibilityThreshold),
        ) { -it * 2 } + androidx.compose.animation.fadeIn(tween(180)),
        exit = androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.slideOutVertically(tween(220)) { -it },
    ) {
        GlassSurface(
            Modifier
                .padding(horizontal = 12.dp)
                .fillMaxWidth()
                // Gestures sit outside the moving layer so drag deltas stay in screen space.
                .pointerInput(Unit) {
                    val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onDrag = { change, amount ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch {
                                dx.snapTo(dx.value + amount.x)
                                // Upward is free; pulling down meets resistance.
                                val y = dy.value + if (amount.y < 0 || dy.value < 0) amount.y else amount.y * 0.25f
                                dy.snapTo(y.coerceAtMost(28.dp.toPx()))
                            }
                        },
                        onDragCancel = { scope.launch { launch { dx.animateTo(0f, back) }; dy.animateTo(0f, back) } },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            scope.launch {
                                when {
                                    kotlin.math.abs(dx.value) > w * 0.32f || kotlin.math.abs(v.x) > 1400f -> {
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        val target = if ((dx.value + v.x * 0.1f) > 0) w * 1.3f else -w * 1.3f
                                        dx.animateTo(target, tween(180), initialVelocity = v.x)
                                        onDismiss()
                                    }
                                    dy.value < -h * 0.45f || v.y < -1100f -> {
                                        dy.animateTo(-h * 2.5f, tween(180), initialVelocity = v.y)
                                        onDismiss()
                                    }
                                    else -> {
                                        launch { dx.animateTo(0f, back, initialVelocity = v.x) }
                                        dy.animateTo(0f, back, initialVelocity = v.y)
                                    }
                                }
                            }
                        },
                    )
                }
                .graphicsLayerBanner(dx, dy),
            shape = RoundedCornerShape(26.dp),
            onClick = { onTap?.invoke(); onDismiss() },
        ) { Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading()
            } else {
                dev.watchtracker.ui.atom.Atom(size = 34.dp, color = dev.watchtracker.ui.atom.AtomColor.LEMON, expression = dev.watchtracker.ui.atom.AtomExpression.CURIOUS, appear = false)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(message, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (onTap != null) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Palette.textPrimary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Palette.background, modifier = Modifier.size(16.dp))
                }
            }
        } }
    }
}

/** Follows the drag: slides, tilts a touch and fades as it leaves. Read in the draw layer only. */
private fun Modifier.graphicsLayerBanner(dx: Animatable<Float, *>, dy: Animatable<Float, *>): Modifier =
    this.then(
        Modifier.graphicsLayer {
            translationX = dx.value
            translationY = dy.value
            rotationZ = (dx.value / size.width.coerceAtLeast(1f)) * 6f
            val travel = maxOf(kotlin.math.abs(dx.value) / size.width.coerceAtLeast(1f), -dy.value / (size.height * 2f).coerceAtLeast(1f))
            alpha = (1f - travel.coerceIn(0f, 1f) * 0.9f)
        },
    )
