package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.Exercise
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

internal data class ExerciseSection(val title: String, val rows: List<Exercise>)

/** Filters the whole catalogue, then splits it by initial. The reader's own exercises come first. */
internal class ExerciseIndex(catalog: List<Exercise>, query: String, filters: ExerciseFilters) {
    val sections: List<ExerciseSection>
    val total: Int

    init {
        val (custom, builtIn) = filters.search(query, catalog).partition { it.id.startsWith("custom:") }
        total = custom.size + builtIn.size
        sections = buildList {
            if (custom.isNotEmpty()) add(ExerciseSection("Custom", custom))
            builtIn.groupBy { it.initial() }.toSortedMap(compareBy({ it == "#" }, { it }))
                .forEach { (letter, rows) -> add(ExerciseSection(letter, rows)) }
        }
    }

    private fun Exercise.initial() = name.trimStart().firstOrNull()?.takeIf { it.isLetter() }?.uppercase() ?: "#"
}

internal fun List<String>.toggleExercise(id: String, single: Boolean = false): List<String> = when {
    id in this -> this - id
    single -> listOf(id)
    else -> this + id
}

@Composable
internal fun ExerciseBrowser(
    catalog: List<Exercise>,
    modifier: Modifier = Modifier,
    start: ExercisePickerStart = ExercisePickerStart(),
    bottomInset: Dp = 12.dp,
    create: (@Composable (String) -> Unit)? = null,
    row: @Composable (Exercise) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(start.query) }
    var filters by rememberSaveable { mutableStateOf(start.filters) }
    val index = remember(query, filters, catalog) { ExerciseIndex(catalog, query, filters) }
    val scroll = rememberLazyListState()
    var shown by remember { mutableStateOf(index) }
    LaunchedEffect(index) {
        if (shown !== index) scroll.scrollToItem(0)
        shown = index
    }
    // A short result needs no letters beside it.
    val rail = index.total > 24 && index.sections.size > 4
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(query, { query = it }, "Search exercises")
        ExerciseFilterRow(filters, start.openMuscles) { filters = it }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = scroll,
                contentPadding = PaddingValues(end = if (rail) 14.dp else 0.dp, bottom = bottomInset)) {
                // Always present, so the letters' positions don't depend on it.
                item(key = "create", contentType = "create") { Column { create?.invoke(query) } }
                if (catalog.isEmpty()) item(key = "none") {
                    Text("No exercises left to choose.", Modifier.padding(vertical = 12.dp), color = Palette.textSecondary)
                } else if (index.total == 0) item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No matching exercises", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        TextButton({
                            query = ""
                            filters = ExerciseFilters()
                        }) { Text("Show all exercises") }
                    }
                }
                index.sections.forEach { section ->
                    item(key = "title:${section.title}", contentType = "title") {
                        Text(section.title, Modifier.padding(start = 6.dp, top = 16.dp, bottom = 6.dp).semantics { heading() },
                            style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                    }
                    itemsIndexed(section.rows, key = { _, ex -> ex.id }, contentType = { _, _ -> "exercise" }) { position, exercise ->
                        val top = if (position == 0) 18.dp else 0.dp
                        val last = position == section.rows.lastIndex
                        val bottom = if (last) 18.dp else 0.dp
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(Palette.surface)) {
                            row(exercise)
                            if (!last) HorizontalDivider(Modifier.padding(start = 64.dp), color = Palette.divider)
                        }
                    }
                }
            }
            if (rail) LetterRail(index.sections, scroll, Modifier.align(Alignment.CenterEnd))
        }
    }
}

/** The iOS index: touch or slide along the letters to jump through the list. */
@Composable
private fun LetterRail(sections: List<ExerciseSection>, list: LazyListState, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val starts = remember(sections) { sections.runningFold(1) { at, section -> at + 1 + section.rows.size } }
    var height by remember { mutableIntStateOf(1) }
    Column(
        // The page's own gutter widens the touch target without covering the rows.
        modifier.offset(x = 12.dp).width(26.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(starts) {
                awaitEachGesture {
                    var last = -1
                    fun jump(y: Float) {
                        val at = (y / height * sections.size).toInt().coerceIn(sections.indices)
                        if (at == last) return
                        last = at
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        scope.launch { list.scrollToItem(if (at == 0) 0 else starts[at]) }
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    jump(down.position.y)
                    drag(down.id) { it.consume(); jump(it.position.y) }
                }
            }.clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        sections.forEach {
            Text(if (it.title.length == 1) it.title else "★", Modifier.padding(vertical = 1.dp),
                fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.textSecondary)
        }
    }
}

@Composable
internal fun ExerciseBrowserRow(
    exercise: Exercise, onClick: () -> Unit, checked: Boolean? = null, inRoutine: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val action = if (checked == null) Modifier.clickable(role = Role.Button, onClick = onClick)
        else Modifier.toggleable(checked, role = Role.Checkbox) { onClick() }
    Row(Modifier.fillMaxWidth().background(if (checked == true) Palette.accent.copy(.09f) else Palette.surface)
        .then(action).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ExerciseThumb(exercise, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(exercise.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(exercise.equipmentLabel, exercise.primary.label, "In routine".takeIf { inRoutine })
                .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}
