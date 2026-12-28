package dev.watchtracker.ui.screens

import dev.watchtracker.ui.workout.headingStyle
import dev.watchtracker.ui.components.endPoint
import dev.watchtracker.ui.components.TickBar
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.AgeGroupResult
import dev.watchtracker.domain.AgeMarker
import dev.watchtracker.ui.components.listInWords
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.food.softCard
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs

/** What moves the age: one card for each group, biggest effect first, that opens to its readings. */
@Composable
internal fun AgeBiomarkers(groups: List<AgeGroupResult>, onMarker: (AgeMarker) -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val (rows, missing, reach) = remember(groups) {
        val (read, absent) = groups.partition { it.markers.isNotEmpty() }
        val sorted = read.sortedByDescending { abs(it.years) }
        Triple(sorted, absent, sorted.maxOfOrNull { abs(it.years) }?.coerceAtLeast(1.0) ?: 1.0)
    }
    val reveal = rememberReveal()
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(760, easing = FastOutSlowInEasing)) }
    val roomy = LocalDensity.current.fontScale <= 1.3f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { group ->
            val name = group.group.name
            val shown = open == name
            val turn = animateFloatAsState(if (shown) 180f else 0f, spring(dampingRatio = .9f, stiffness = 400f), label = "Chevron")
            Column(Modifier.fillMaxWidth().softCard()) {
            Row(
                Modifier.fillMaxWidth()
                    .semantics(mergeDescendants = true) { stateDescription = if (shown) "Expanded" else "Collapsed" }
                    .clickable(role = Role.Button) { open = if (shown) null else name }
                    .heightIn(min = 70.dp).padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GroupRing(group, Modifier.size(46.dp))
                Column(Modifier.weight(1.1f).padding(start = 12.dp)) {
                    Text(group.group.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(ageDifference(group.years), style = MaterialTheme.typography.bodySmall, color = AgeInk.text(group.years))
                }
                if (roomy) AgeTicks(group.years, reach, Modifier.weight(1f).height(30.dp)) { reveal.value }
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.padding(start = 6.dp).size(20.dp).graphicsLayer { rotationZ = turn.value }, tint = Palette.textMuted)
            }
            AnimatedVisibility(
                shown,
                enter = expandVertically(spring(dampingRatio = 1f, stiffness = 380f)) + fadeIn(tween(200)),
                exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = 480f)) + fadeOut(tween(120)),
            ) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    group.markers.forEach { marker -> MarkerRow(marker) { onMarker(marker) } }
                    val absent = group.group.unavailable(group.markers)
                    if (absent.isNotEmpty()) Text("No data yet: ${listInWords(absent)}",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
            }
        }
        if (missing.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                missing.forEach {
                    Box(Modifier.size(32.dp).background(Palette.track.copy(alpha = Palette.track.alpha * .6f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(it.group.icon(), null, Modifier.size(16.dp), tint = Palette.textMuted)
                    }
                }
                Text("${listInWords(missing.map { it.group.label })}: no data yet", Modifier.padding(start = 6.dp).weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
    }
}

/** Fine ticks around a centre line, lit out to the group's years: left is younger, right is older. */
@Composable
private fun AgeTicks(years: Double, reach: Double, modifier: Modifier, reveal: () -> Float) {
    val ink = AgeInk.of(years)
    Spacer(modifier.drawWithCache {
        val half = 11
        val gap = size.width / (half * 2 + 1)
        val wide = minOf(gap * .5f, 3.dp.toPx())
        val round = CornerRadius(wide / 2)
        val fullSpan = (abs(years) / reach * half).toFloat().coerceIn(0f, half.toFloat())
        val sign = if (years < 0) -1 else 1
        val hasDiff = abs(years) >= .05
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val centerTall = size.height * .72f
        val tickTall = size.height - size.height * .22f * 2.4f
        val centerTop = (size.height - centerTall) / 2f
        val tickTop = (size.height - tickTall) / 2f
        val centerSize = Size(wide, centerTall)
        val tickSize = Size(wide, tickTall)
        val xs = FloatArray(half * 2 + 1) { k -> centerX + (k - half) * gap - wide / 2f }
        val muted = Palette.textMuted
        val track = Palette.track
        onDrawBehind {
            val span = fullSpan * reveal()
            val spanDenom = span.coerceAtLeast(1f)
            for (i in -half..half) {
                val left = xs[i + half]
                if (i == 0) {
                    drawRoundRect(muted, Offset(left, centerTop), centerSize, round)
                } else {
                    val lit = hasDiff && i * sign > 0 && abs(i) <= span + .5f
                    val color = if (lit) ink.copy(alpha = .45f + .55f * (abs(i) / spanDenom).coerceAtMost(1f)) else track
                    drawRoundRect(color, Offset(left, tickTop), tickSize, round)
                }
            }
            if (hasDiff) endPoint(ink, Offset(centerX + sign * spanDenom * gap, centerY))
        }
    })
}
