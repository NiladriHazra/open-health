package dev.watchtracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import dev.liquiddroid.compose.LiquidDock
import dev.liquiddroid.compose.LiquidDockItem
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.GlasmioIconResolver
import io.github.neoruaa.glasmio.icons.LocalGlasmioIconResolver
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlin.math.pow
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

fun dayTitle(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> shortDate.format(date)
}

/** "‹ Today ›" pill: arrows step through days, the middle shows the selected one. */
@Composable
fun DateNav(
    date: LocalDate,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onOpenCalendar: (() -> Unit)? = null,
) {
    GlassSurface(modifier, shape = CircleShape) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NavArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day", onPrev)
            TextButton({ onOpenCalendar?.invoke() }, enabled = onOpenCalendar != null, contentPadding = PaddingValues(horizontal = 6.dp)) {
                if (onOpenCalendar != null) {
                    Icon(Icons.Outlined.CalendarMonth, "Open calendar", tint = Palette.textSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(dayTitle(date), color = Palette.textPrimary, maxLines = 1)
            }
            NavArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day", onNext)
        }
    }
}

@Composable
private fun NavArrow(icon: ImageVector, label: String, onClick: (() -> Unit)?) =
    IconButton({ onClick?.invoke() }, enabled = onClick != null) { Icon(icon, label, Modifier.size(20.dp)) }

/** Avatar + streak on the left, date in the middle, sync status on the right. */
@Composable
fun HomeTopBar(
    initial: String,
    streak: Int,
    date: LocalDate,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    syncLabel: String,
    synced: Boolean,
    syncing: Boolean,
    onProfile: () -> Unit,
    onSync: () -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Palette.surface)
                .clickable(role = Role.Button, onClickLabel = "Profile", onClick = onProfile)
                .padding(end = 10.dp)
                .semantics { contentDescription = "Profile, $streak day streak" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Palette.surfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                Text(initial, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            }
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.LocalFireDepartment, null, tint = Palette.textPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(3.dp))
            Text("$streak", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            DateNav(date, onPrev, onNext, onOpenCalendar = onOpenCalendar)
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Sync now", onClick = onSync)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Palette.surface)
                    .hairline(CircleShape)
                    .semantics { contentDescription = if (syncing) "Syncing" else syncLabel },
                contentAlignment = Alignment.Center,
            ) {
                if (syncing) {
                    ActivityIndicator(Modifier.size(16.dp), color = Palette.textPrimary)
                } else {
                    Icon(Icons.Outlined.Watch, "Sync now", tint = Palette.textPrimary, modifier = Modifier.size(17.dp))
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp).size(6.dp).clip(CircleShape).background(if (synced) Palette.recovery else Palette.textMuted))
                }
            }
        }
    }
}

/** A tab. When [atom] is true the tab shows a tiny Atom instead of an icon. */
data class NavItem(val label: String, val icon: ImageVector, val atom: Boolean = false)

/** One spring for the whole dock: settles quickly with the faintest overshoot, never wobbles. */
private val DockSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 520f)

/**
 * Floating pill tab bar; the active tab expands into a pill with its label.
 *
 * Every tab has a selection weight (0 to 1) and all weights ride [DockSpring] together, so the tab
 * that's leaving shrinks exactly as fast as the arriving one grows. Tab widths and the pill both
 * come from those weights every frame (the pill is the weight-averaged bounds of the tabs), so the
 * pill can never drift out of line with its tab, and the label is revealed by its slot growing,
 * never squashed. Frames only re-layout and redraw; nothing recomposes mid-animation.
 */
@Composable
fun BottomBar(
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Docks under the status bar instead of above the navigation bar (used on Atom). */
    atTop: Boolean = false,
    /** Placed by the caller, so no inset padding of its own. */
    floating: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val weights = remember(items.size) { List(items.size) { i -> Animatable(if (i == selected) 1f else 0f) } }
    LaunchedEffect(selected, weights) {
        weights.forEachIndexed { i, weight ->
            val target = if (i == selected) 1f else 0f
            if (reduceMotion) weight.snapTo(target) else launch { weight.animateTo(target, DockSpring) }
        }
    }
    // Left and right edge of each tab inside the bar's content box, written as tabs are placed.
    val bounds = remember(items.size) { FloatArray(items.size * 2) }
    val pill = Palette.textPrimary
    val sheen = Color.White.copy(alpha = if (Palette.isDark) 0.08f else 0.16f)
    Row(
        modifier
            .then(
                when {
                    floating -> Modifier
                    atTop -> Modifier.statusBarsPadding().padding(top = 6.dp)
                    else -> Modifier.navigationBarsPadding().padding(bottom = 10.dp)
                },
            )
            .then(if (floating) Modifier.dockGlass(RoundedCornerShape(32.dp), Palette.surface) else Modifier.clip(RoundedCornerShape(32.dp)).background(Palette.surface.copy(alpha = 0.97f)).hairline(RoundedCornerShape(32.dp), strength = 1.3f))
            .drawWithCache {
                val highlight = Brush.verticalGradient(0f to sheen, 0.55f to Color.Transparent)
                val pad = 6.dp.toPx()
                onDrawBehind {
                    var sum = 0f
                    var l = 0f
                    var r = 0f
                    var strongest = 0f
                    var minL = Float.MAX_VALUE
                    var maxR = -Float.MAX_VALUE
                    for (i in weights.indices) {
                        val w = weights[i].value.coerceIn(0f, 1f)
                        if (w <= 0.001f) continue
                        sum += w
                        l += w * bounds[i * 2]
                        r += w * bounds[i * 2 + 1]
                        if (w > strongest) strongest = w
                        if (w > 0.05f) {
                            if (bounds[i * 2] < minL) minL = bounds[i * 2]
                            if (bounds[i * 2 + 1] > maxR) maxR = bounds[i * 2 + 1]
                        }
                    }
                    if (sum <= 0f) return@onDrawBehind
                    l /= sum
                    r /= sum
                    // Mid-move the pill reaches a little toward both tabs, like glass being pulled,
                    // then tightens back onto the new tab. Zero once settled.
                    val reach = (1f - strongest).coerceIn(0f, 0.5f) * 0.28f
                    if (minL < l) l += (minL - l) * reach
                    if (maxR > r) r += (maxR - r) * reach
                    val h = size.height - pad * 2
                    val corner = CornerRadius(h / 2f, h / 2f)
                    drawRoundRect(pill, Offset(l + pad, pad), Size(r - l, h), corner)
                    drawRoundRect(highlight, Offset(l + pad, pad), Size(r - l, h), corner)
                }
            }
            .padding(6.dp),
        // Inside the dock the bar fills its slot, so spread the tabs instead of leaving a gap.
        horizontalArrangement = if (floating) Arrangement.SpaceBetween else Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, item ->
            val active = i == selected
            TabItem(
                item,
                active,
                weights[i],
                Modifier
                    .onPlaced { coords ->
                        val x = coords.positionInParent().x
                        bounds[i * 2] = x
                        bounds[i * 2 + 1] = x + coords.size.width
                    }
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                    ) {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(i)
                    }
                    .pressSquish(0.94f, releaseDamping = 0.8f)
                    .semantics {
                        contentDescription = item.label
                        this.selected = active
                    },
            )
        }
    }
}

/**
 * Icon plus a label slot as wide as the label times [weight]. The label is laid out once at full
 * width and clipped by its slot, so it slides into view instead of reflowing, and fades in only
 * once most of the room is there. The icon crossfades between its idle and on-pill tints.
 */
@Composable
private fun TabItem(item: NavItem, active: Boolean, weight: Animatable<Float, AnimationVector1D>, modifier: Modifier) {
    val idle = Palette.textSecondary
    val onPill = Palette.background
    Layout(
        content = {
            Box(contentAlignment = Alignment.Center) {
                if (item.atom) {
                    dev.watchtracker.ui.atom.Atom(
                        size = 24.dp,
                        expression = if (active) dev.watchtracker.ui.atom.AtomExpression.HAPPY else dev.watchtracker.ui.atom.AtomExpression.NEUTRAL,
                        appear = false,
                    )
                } else {
                    Icon(item.icon, null, tint = idle, modifier = Modifier.size(22.dp).graphicsLayer { alpha = 1f - weight.value.coerceIn(0f, 1f) })
                    Icon(item.icon, null, tint = onPill, modifier = Modifier.size(22.dp).graphicsLayer { alpha = weight.value.coerceIn(0f, 1f) })
                }
            }
            Box(Modifier.clipToBounds()) {
                Text(
                    item.label,
                    Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .graphicsLayer {
                            val w = weight.value.coerceIn(0f, 1f)
                            alpha = ((w - 0.4f) / 0.6f).coerceIn(0f, 1f)
                            translationX = (1f - w) * -6.dp.toPx()
                        }
                        .padding(start = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = onPill,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        modifier = modifier.padding(horizontal = 14.dp, vertical = 12.dp),
    ) { measurables, _ ->
        val icon = measurables[0].measure(Constraints())
        val full = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        val slot = (full * weight.value.coerceIn(0f, 1f)).roundToInt()
        val label = measurables[1].measure(Constraints(minWidth = slot, maxWidth = slot))
        val height = maxOf(icon.height, label.height)
        layout(icon.width + slot, height) {
            icon.place(0, (height - icon.height) / 2)
            label.place(icon.width, (height - label.height) / 2)
        }
    }
}

/**
 * The tab bar docked at the bottom, or under the status bar on Atom ([atTop]), where the composer
 * owns the bottom. Switching is a quick fade with a short slide toward each edge rather than the
 * bar flying across the whole screen.
 */
@Composable
fun GlidingNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, atTop: Boolean) {
    val reduceMotion = rememberReduceMotion()
    val shift = with(LocalDensity.current) { 18.dp.roundToPx() }
    AnimatedContent(
        targetState = atTop,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // The new bar arrives from just beyond its edge; the old one leaves toward its own.
                val enter = fadeIn(tween(220, delayMillis = 80)) +
                    slideInVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) { if (targetState) -shift else shift }
                val exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { if (targetState) shift else -shift }
                enter togetherWith exit
            }
        },
        label = "dock",
    ) { top ->
        Box(Modifier.fillMaxSize(), contentAlignment = if (top) Alignment.TopCenter else Alignment.BottomCenter) {
            BottomBar(items, selected, onSelect, atTop = top)
        }
    }
}

/** Which app icon each dock symbol stands for. The glass lens draws both from the same resolver. */
private val DockIcons = mapOf(
    "Home" to (SfSymbol.HouseFilled to Icons.Filled.Home),
    "Food" to (SfSymbol.StarFilled to Icons.Filled.Restaurant),
    "Fitness" to (SfSymbol.Waveform to Icons.AutoMirrored.Filled.DirectionsRun),
    "Biology" to (SfSymbol.Heart to Icons.Filled.Favorite),
)

/** LiquidDock takes symbols by name and has no fork or runner, so its slots draw OpenWatch's icons.
 * Its detached round button is a search field's by default. Here it adds an entry. */
private val DockResolver = GlasmioIconResolver { name ->
    if (name == SfSymbol.Search.systemName) Icons.Filled.Add
    else DockIcons.values.firstOrNull { it.first.systemName == name }?.second
}

/** LiquidDroid's tab bar. Scrolling folds the tabs into one and leaves room for a shortcut to Atom. */
@Composable
fun Dock(
    items: List<NavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onAsk: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean = false,
    onExpand: () -> Unit = {},
) {
    val bg = Palette.background
    val source = LocalGlassBackdrop.current
    val glass = source != null
    val fadeColors = remember(bg, glass) {
        List(17) { i ->
            val t = i / 16f
            bg.copy(alpha = (t * t * (3f - 2f * t)).pow(1.35f) * if (glass) .78f else 1f)
        }
    }
    val fold = animateFloatAsState(if (collapsed) 1f else 0f,
        if (rememberReduceMotion()) snap() else spring(dampingRatio = .86f, stiffness = 380f), label = "Dock fold")
    val tabs = remember(items) {
        items.mapIndexed { i, item -> LiquidDockItem(i, item.label, DockIcons.getValue(item.label).first) }
    }
    // The bar has a fixed height, so like iOS its labels stop growing before they clip.
    val density = LocalDensity.current
    val barDensity = remember(density) { Density(density.density, density.fontScale.coerceAtMost(1.1f)) }
    val dock = @Composable {
        CompositionLocalProvider(LocalGlasmioIconResolver provides DockResolver, LocalDensity provides barDensity) {
            Box(contentAlignment = Alignment.Center) {
                LiquidDock(
                    items = tabs,
                    // Profile and Journal open from Home, so Home stays lit while they are up.
                    selectedKey = if (selected in items.indices) selected else 0,
                    onSelected = onSelect, onReselect = onSelect,
                    onSearch = onPlus, searchContentDescription = "Quick add",
                    compactProgress = fold, onExpand = onExpand, windowInsets = WindowInsets(0),
                )
                val folded by remember { derivedStateOf { fold.value > .6f } }
                if (folded) AskPill(onAsk, Modifier.padding(horizontal = 81.dp).fillMaxWidth()
                    .graphicsLayer { alpha = ((fold.value - .6f) / .4f).coerceIn(0f, 1f) })
            }
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .drawWithCache {
                val fade = (DockFadeTop + 52.dp).toPx().coerceAtMost(size.height)
                val brush = Brush.verticalGradient(fadeColors, startY = 0f, endY = fade)
                val base = Brush.verticalGradient(listOf(fadeColors.last(), bg), startY = fade - .5f, endY = size.height)
                onDrawBehind {
                    drawRect(brush, size = Size(size.width, fade))
                    drawRect(base, Offset(0f, fade - 0.5f), Size(size.width, size.height - fade + 0.5f))
                }
            }
            .navigationBarsPadding()
            .padding(top = DockFadeTop, bottom = 10.dp),
    ) {
        if (source == null) dock() else GlasmioBackdropProvider(source.layer, dock)
    }
}

/** Height of the fade above the dock's first row. */
private val DockFadeTop = 22.dp

@Composable
private fun AskPill(onAsk: () -> Unit, modifier: Modifier) = GlassCapsule(
    onAsk, modifier, minHeight = 44.dp, padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
) {
    dev.watchtracker.ui.atom.Atom(size = 26.dp, appear = false)
    Text("Ask Atom anything", Modifier.weight(1f), textAlign = TextAlign.Start, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Circular "OW" mark used as the profile tab. */
@Composable
fun BrandMark(color: Color, size: androidx.compose.ui.unit.Dp = 32.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .border(1.5.dp, color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "OW",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.36f).sp),
            color = color,
        )
    }
}

/** Two-option segmented control. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, ground: Color = Color.Unspecified) =
    PlatformSegmented(options, selected, onSelect, modifier, ground)
