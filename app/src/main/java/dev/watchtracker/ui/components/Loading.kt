package dev.watchtracker.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.food.softCard
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos

// One loader for each kind of wait:
//  StatusText and LoadingRow  a short wait, with the iOS spinner
//  ThinkingDots               Atom is composing something
//  SkeletonRows, SkeletonLine content whose shape is known is on its way
// The typing and shimmer motion follow Loading UI (loading-ui.com, MIT; see licenses/).

/** Labels end with an ellipsis while work is in progress, and at no other time. */
internal val String.inProgress: Boolean get() = endsWith('…')

/**
 * A label that can be busy. While [text] ends with an ellipsis the iOS spinner stands beside it,
 * sized to the lettering, and the two states dissolve into each other. Use it in place of Text
 * wherever a label changes to "Saving…".
 */
@Composable
internal fun StatusText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = Int.MAX_VALUE,
) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    val centered = style.textAlign == TextAlign.Center
    AnimatedContent(
        text, modifier,
        transitionSpec = { fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(100)) using SizeTransform(clip = false) },
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
        contentKey = { it.inProgress },
        label = "Status",
    ) { label ->
        if (!label.inProgress) Text(label, color = ink, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val size = with(LocalDensity.current) { if (style.fontSize.isSp) style.fontSize.toDp() * 1.15f else 18.dp }
            ActivityIndicator(Modifier.size(size), ink)
            Text(label, Modifier.weight(1f, fill = false), color = ink, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A short wait in the middle of a page or list: the spinner, with what it is waiting for. */
@Composable
internal fun LoadingRow(label: String, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    ActivityIndicator(Modifier.size(20.dp), Palette.textSecondary)
    Text(label, Modifier.weight(1f, fill = false), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
}

/** Three dots that rise and brighten in turn. Everything moves while drawing, so nothing recomposes. */
@Composable
internal fun TypingDots(modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val still = rememberReduceMotion()
    val time = loop(1000)
    Canvas(modifier.size(22.dp, 10.dp)) {
        val dot = size.height * .5f
        repeat(3) { i ->
            val turn = ((time.value - i * .16f) % 1f + 1f) % 1f
            val lift = if (still) .5f else (1f - cos(turn * 2f * PI.toFloat())) / 2f
            drawCircle(color.copy(alpha = color.alpha * (.4f + .6f * lift)), dot / 2f,
                Offset(dot / 2f + i * (size.width - dot) / 2f, size.height - dot / 2f - lift * (size.height - dot)))
        }
    }
}

/** A band of full strength passing over quieter text, left to right. */
@Composable
internal fun Modifier.textShimmer(): Modifier {
    if (rememberReduceMotion()) return this
    val time = loop(2000)
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val band = (size.width * .35f).coerceIn(36.dp.toPx(), 110.dp.toPx())
        val center = -band + (size.width + band * 2f) * time.value
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = .5f), Color.Black, Color.Black.copy(alpha = .5f)),
            startX = center - band, endX = center + band), blendMode = BlendMode.DstIn)
    }
}

/**
 * A label with a wave running through it: each letter lifts and comes to full strength as the
 * crest passes. Only the few letters under the crest are drawn on their own.
 */
@Composable
internal fun WaveText(text: String, modifier: Modifier = Modifier, color: Color = Palette.textPrimary, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val still = rememberReduceMotion() || !dev.watchtracker.ui.buddies.LocalBuddyMotion.current
    if (still) {
        Text(text, modifier, color = color, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    val time = loop(900 + text.length * 34)
    var layout by remember(text) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    Text(text, modifier.drawWithContent {
        val line = layout
        if (line == null || line.lineCount != 1 || line.layoutInput.text.length != text.length) {
            drawContent()
            return@drawWithContent
        }
        val reach = 4
        val head = -reach + (text.length + reach * 2f) * time.value
        val from = kotlin.math.floor(head - reach).toInt().coerceIn(0, text.length)
        val to = kotlin.math.ceil(head + reach).toInt().coerceIn(from, text.length)
        val left = if (from == 0) 0f else line.getBoundingBox(from - 1).right
        val right = if (to == 0) 0f else line.getBoundingBox(to - 1).right
        val rise = 2.5.dp.toPx()
        val quiet = .5f
        if (left > 0f) clipRect(right = left, top = -rise) { drawText(line, alpha = quiet) }
        if (right < size.width) clipRect(left = right, top = -rise) { drawText(line, alpha = quiet) }
        for (i in from until to) {
            val box = line.getBoundingBox(i)
            val near = (1f - kotlin.math.abs(i - head) / reach).coerceIn(0f, 1f)
            val crest = near * near * (3f - 2f * near)
            translate(top = -rise * crest) {
                clipRect(box.left, box.top, box.right, box.bottom) { drawText(line, alpha = quiet + (1f - quiet) * crest) }
            }
        }
    }, color = color, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it })
}

/**
 * Atom at work. His own face is the spinner: the eyes wander, he leans and blinks, and the label
 * ripples beside him. Pass [face] false where he is already on screen.
 */
@Composable
fun ThinkingDots(modifier: Modifier = Modifier, label: String = "Thinking", face: Boolean = true) {
    Row(modifier.heightIn(min = if (face) 34.dp else 20.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (face) 10.dp else 8.dp)) {
        if (face) dev.watchtracker.ui.atom.Atom(size = 28.dp, motion = dev.watchtracker.ui.atom.AtomMotion.THINK, appear = false)
        WaveText(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall)
    }
}

/** List rows that haven't arrived yet: an icon and two lines each, in step. */
@Composable
internal fun SkeletonRows(count: Int, label: String, modifier: Modifier = Modifier) {
    val shimmer = rememberShimmer()
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(count) { i ->
            Row(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBlock(shimmer, Modifier.size(40.dp), RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(shimmer, if (i % 2 == 0) .62f else .48f, 14.dp)
                    SkeletonLine(shimmer, if (i % 2 == 0) .38f else .55f, 11.dp)
                }
                Box(Modifier.size(44.dp, 14.dp)) { SkeletonBlock(shimmer, Modifier.fillMaxWidth().height(14.dp), RoundedCornerShape(7.dp)) }
            }
        }
    }
}

@Composable
private fun loop(millis: Int): State<Float> = rememberInfiniteTransition(label = "Loading")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing)), label = "Time")
