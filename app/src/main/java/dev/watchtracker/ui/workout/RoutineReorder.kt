package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineReorder(
    exercises: List<RoutineExercise>,
    initial: List<Int>?,
    dismiss: () -> Unit,
    apply: (List<Int>) -> Unit,
) {
    val original = exercises.indices.toList()
    var order by rememberSaveable { mutableStateOf(initial ?: original) }
    val state = rememberLazyListState()
    var dragging by remember { mutableStateOf<Int?>(null) }
    var dy by remember { mutableFloatStateOf(0f) }
    OpenHealthBottomSheet(
        onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reorder exercises", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
                GlassIconButton(onClick = dismiss) { Icon(Icons.Filled.Close, "Cancel", tint = Palette.textPrimary) }
            }
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp), state = state) {
                itemsIndexed(order, key = { _, id -> id }) { position, id ->
                    val exercise = exercises[id]
                    val ex = ExerciseLibrary.find(exercise.exerciseId)
                    val active = dragging == id
                    Row(
                        Modifier.fillMaxWidth().zIndex(if (active) 1f else 0f)
                            .then(if (active) Modifier.graphicsLayer { translationY = dy; shadowElevation = 8.dp.toPx(); shape = RoundedCornerShape(18.dp) }
                                else Modifier.animateItem())
                            .background(if (active) Palette.surfaceHigh else Palette.surface, when {
                                active || order.size == 1 -> RoundedCornerShape(18.dp)
                                position == 0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                                position == order.lastIndex -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                                else -> RectangleShape
                            })
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(48.dp).pointerInput(id) {
                            var before = order
                            detectDragGestures(
                                onDragStart = { before = order; dragging = id; dy = 0f },
                                onDragCancel = { order = before; dragging = null; dy = 0f },
                                onDragEnd = { dragging = null; dy = 0f },
                            ) { change, amount ->
                                change.consume()
                                dy += amount.y
                                val visible = state.layoutInfo.visibleItemsInfo
                                val row = visible.find { it.key == id } ?: return@detectDragGestures
                                val center = row.offset + row.size / 2f + dy
                                val target = visible.find { center >= it.offset && center < it.offset + it.size }
                                if (target != null && target.key != id && row.index == order.indexOf(id)) {
                                    order = order.moveExercise(row.index, target.index)
                                    dy -= if (target.index > row.index) target.offset + target.size - row.offset - row.size
                                        else target.offset - row.offset
                                }
                            }
                        }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.DragHandle, null, tint = Palette.textMuted)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ex?.name ?: exercise.exerciseId, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text("${position + 1} of ${order.size} · ${exercise.sets} sets", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        IconButton({ order = order.moveExercise(position, position - 1) }, enabled = position > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Move ${ex?.name ?: exercise.exerciseId} up")
                        }
                        IconButton({ order = order.moveExercise(position, position + 1) }, enabled = position < order.lastIndex) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Move ${ex?.name ?: exercise.exerciseId} down")
                        }
                    }
                }
            }
            BigButton("Save order", { apply(order) }, Modifier.padding(vertical = 12.dp), enabled = order != original && dragging == null)
        }
    }
}
