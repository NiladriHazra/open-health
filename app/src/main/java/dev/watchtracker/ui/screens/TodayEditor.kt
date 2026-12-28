package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.edit
import dev.watchtracker.UiState
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

internal val LocalTodayPreview = staticCompositionLocalOf<MutableState<TodayLayout>?> { null }
internal val LocalOpenEditor = staticCompositionLocalOf { false }

private val layoutSaver = listSaver<TodayLayout, String>(
    save = { listOf(it.order.joinToString(",") { c -> c.name }, it.hidden.joinToString(",") { c -> c.name }) },
    restore = { TodayLayout.restore(it[0], it[1].split(',').toSet()) },
)

private val TodayCard.icon get() = when (this) {
    TodayCard.OVERVIEW -> Icons.Outlined.DonutLarge
    TodayCard.FOOD -> Icons.Outlined.Restaurant
    TodayCard.HEALTH -> Icons.Outlined.MonitorHeart
    TodayCard.ACTIVITY -> Icons.Outlined.Timeline
    TodayCard.TRAINING -> Icons.Outlined.DirectionsRun
    TodayCard.SHORTCUTS -> Icons.Outlined.Bolt
    TodayCard.SCHEDULE -> Icons.Outlined.Bedtime
    TodayCard.DASHBOARD -> Icons.Outlined.GridView
    TodayCard.STRESS -> Icons.Outlined.Air
}

private val TodayCard.summary get() = when (this) {
    TodayCard.OVERVIEW -> "Strain, recovery and sleep rings"
    TodayCard.STRESS -> "Daily stress and remaining energy"
    TodayCard.FOOD -> "Meals and energy balance"
    TodayCard.HEALTH -> "Vitals and your usual ranges"
    TodayCard.ACTIVITY -> "Meals, sleep and workouts in order"
    TodayCard.TRAINING -> "Recent training and longer-term load"
    TodayCard.SHORTCUTS -> "Quick access to your health metrics"
    TodayCard.SCHEDULE -> "Bedtime and daily strain guidance"
    TodayCard.DASHBOARD -> "Readings and seven-day trends"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodayEditor(
    state: UiState, layout: TodayLayout, onSave: (TodayLayout) -> Unit, close: () -> Unit,
    startInGallery: Boolean = false, startWith: TodayCard? = null,
) {
    var draft by rememberSaveable(stateSaver = layoutSaver) { mutableStateOf(layout) }
    var gallery by rememberSaveable { mutableStateOf(startInGallery) }
    var revealLast by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable { mutableStateOf<TodayCard?>(startWith) }
    val context = LocalContext.current
    val preview = LocalTodayPreview.current != null
    val selected = selection
    val back = { when { selected != null -> selection = null; gallery -> gallery = false; else -> close() } }
    val list = rememberScrollState()
    OpenHealthBottomSheet(
        onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        BackHandler(selected != null || gallery, back)
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (gallery || selected != null) {
                    GlassIconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary) }
                } else GlassTextButton(onClick = close) { Text("Cancel") }
                Text(when {
                    selected != null -> if (selected in draft.hidden) "Add card" else "Card preview"
                    gallery -> "Add card"
                    else -> "Edit Home"
                }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = Palette.textPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (gallery || selected != null) Spacer(Modifier.width(48.dp))
                else Button(onClick = {
                    if (!preview) context.getSharedPreferences("today_cards", 0).edit {
                        putString("order", draft.order.joinToString(",") { it.name })
                        putStringSet("hidden", draft.hidden.map { it.name }.toSet())
                    }
                    onSave(draft)
                    close()
                }) {
                    Text("Save")
                }
            }
            Spacer(Modifier.height(12.dp))
            when {
                selected != null -> {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text(selected.title, Modifier.fillMaxWidth().padding(top = 18.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                        Text(selected.summary, Modifier.align(Alignment.CenterHorizontally), color = Palette.textSecondary,
                            style = MaterialTheme.typography.bodyMedium)
                        Box(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = selected.title + " preview" }) {
                            HomeCardPreview(selected, state)
                            // Keep embedded controls out of the editor's navigation stack.
                            Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null) {})
                        }
                    }
                    val add = selected in draft.hidden
                    Button(onClick = {
                        draft = if (add) draft.add(selected) else draft.hide(selected)
                        revealLast = add
                        selection = null
                        gallery = false
                    }, modifier = Modifier.ownRow().padding(vertical = 12.dp).heightIn(min = 42.dp)) {
                        Text(if (add) "Add to Home" else "Remove from Home")
                    }
                }
                gallery -> LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(draft.galleryCards, key = { it.name }) { card ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Button) { selection = card }) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(card.title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                                if (card !in draft.hidden) Text("On Home", color = Palette.textSecondary,
                                    style = MaterialTheme.typography.labelMedium)
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
                            }
                            CardSample(card, state) { selection = card }
                        }
                    }
                }
                else -> {
                    LaunchedEffect(revealLast) {
                        if (revealLast) {
                            withFrameNanos { }
                            list.scrollTo(list.maxValue)
                            revealLast = false
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        ArrangeCards(state, draft, list, { draft = it }, { selection = it })
                    }
                    GlassButton({ gallery = true }, Modifier.ownRow().padding(top = 8.dp).heightIn(min = 42.dp)) {
                        Icon(if (draft.hidden.isEmpty()) Icons.Outlined.GridView else Icons.Outlined.Add, null, tint = Palette.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(if (draft.hidden.isEmpty()) "Browse cards" else "Add card", color = Palette.textPrimary)
                    }
                    TextButton({ draft = TodayLayout() }, Modifier.fillMaxWidth()) {
                        Text("Restore defaults", color = Palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun CardName(card: TodayCard, modifier: Modifier, showSummary: Boolean = true, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(card.icon, null, Modifier.size(22.dp), tint = Palette.accent)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(card.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            if (showSummary) Text(card.summary, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@Composable
private fun ArrangeCards(state: UiState, layout: TodayLayout, list: androidx.compose.foundation.ScrollState,
                         change: (TodayLayout) -> Unit, open: (TodayCard) -> Unit) {
    val cards = layout.visible
    val haptic = LocalHapticFeedback.current
    val reduced = rememberReduceMotion()
    val gap = with(LocalDensity.current) { 9.dp.toPx() }
    val heights = remember { mutableStateMapOf<TodayCard, Int>() }
    var moving by remember { mutableStateOf<TodayCard?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(layout)
    fun drag(delta: Float) {
        val card = moving ?: return
        offset += delta
        val current = latest.visible
        val at = current.indexOf(card)
        val dir = if (offset > 0) 1 else -1
        val neighbour = current.getOrNull(at + dir) ?: return
        val distance = (heights[neighbour] ?: return) + gap
        if (kotlin.math.abs(offset) > distance / 2f) {
            offset -= dir * distance
            change(latest.move(card, dir))
            if (!reduced) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    LaunchedEffect(moving) {
        val card = moving ?: return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val top = latest.visible.takeWhile { it != card }.sumOf { heights[it] ?: 0 } +
                latest.visible.indexOf(card) * gap + offset - list.value
            val bottom = top + (heights[card] ?: 0)
            val overflow = when {
                top < 0 -> top
                bottom > list.viewportSize -> bottom - list.viewportSize
                else -> 0f
            }
            if (overflow != 0f) {
                val amount = list.scrollBy(overflow.coerceIn(-gap, gap))
                if (amount != 0f) drag(amount)
            }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(list), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (cards.isEmpty()) Text("Choose a card to show on Home.", color = Palette.textSecondary,
            modifier = Modifier.fillMaxWidth().padding(20.dp))
        cards.forEachIndexed { i, card -> key(card) {
            val held = moving == card
            val showPreview = when (card) {
                TodayCard.OVERVIEW, TodayCard.STRESS, TodayCard.HEALTH, TodayCard.TRAINING, TodayCard.FOOD -> true
                else -> false
            }
            Column(Modifier.fillMaxWidth().onSizeChanged { heights[card] = it.height }.zIndex(if (held) 1f else 0f)
                .graphicsLayer {
                    translationY = if (held) offset else 0f
                    shadowElevation = if (held) 8.dp.toPx() else 0f
                    shape = RoundedCornerShape(18.dp)
                }.clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ change(layout.hide(card)) }) {
                        Icon(Icons.Outlined.RemoveCircleOutline, "Remove ${card.title}", tint = Palette.textSecondary)
                    }
                    CardName(card, Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Preview") {
                        open(card)
                    }.padding(vertical = 12.dp), showSummary = !showPreview) {}
                    Box(Modifier.size(48.dp).semantics {
                        contentDescription = "Reorder ${card.title}"
                        stateDescription = "${i+1} of ${cards.size}"
                        customActions = buildList {
                            if (i > 0) add(CustomAccessibilityAction("Move up") { change(layout.move(card, -1)); true })
                            if (i < cards.lastIndex) add(CustomAccessibilityAction("Move down") { change(layout.move(card, 1)); true })
                        }
                    }.draggable(rememberDraggableState { drag(it) }, Orientation.Vertical,
                        onDragStarted = { moving = card; offset = 0f },
                        onDragStopped = { moving = null; offset = 0f }),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.DragIndicator, null, tint = Palette.textSecondary)
                    }
                }
                if (showPreview) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 10.dp)) {
                        CardSample(card, state) { open(card) }
                    }
                }
            }
        } }
    }
}

/** Live content, with one action. Do not let the preview route into a detail screen. */
@Composable
private fun CardSample(card: TodayCard, state: UiState, open: () -> Unit) {
    Box(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "${card.title} preview"
        onClick { open(); true }
    }) {
        HomeCardPreview(card, state)
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClick = open))
    }
}
