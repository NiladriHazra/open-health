package dev.watchtracker.wear

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TemplateBrowser(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context) { withContext(Dispatchers.IO) { WatchTemplates.load(context) } }
    val library by WatchTemplates.library.collectAsState()
    val saved = library ?: return
    key(saved.id) {
        var selected by rememberSaveable { mutableStateOf<Int?>(null) }
        val routine = selected?.let { saved.routines.getOrNull(it) }
        val back: () -> Unit = { if (routine == null) onBack() else selected = null }
        BackHandler(onBack = back)
        key(selected) {
            val state = rememberScalingLazyListState(initialCenterItemScrollOffset = with(LocalDensity.current) { 10.dp.roundToPx() })
            ScreenScaffold(scrollState = state) { padding ->
                ScalingLazyColumn(
                    state = state,
                    contentPadding = padding,
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item { ListHeader { Text(routine?.name ?: "Templates", textAlign = TextAlign.Center) } }
                    if (routine == null) {
                        if (saved.routines.isEmpty()) item {
                            val title = if (saved.id == "error") "Sync again" else "No templates yet"
                            WatchMessage(WristMark.STACK, title, "On your phone, go to Strength → Sync to watch.")
                        }
                        saved.routines.forEachIndexed { index, template ->
                            item {
                                FilledTonalButton(
                                    onClick = { selected = index },
                                    label = { Text(template.name) },
                                    secondaryLabel = {
                                        val exercises = template.exercises.size
                                        val sets = template.exercises.sumOf { it.sets.size }
                                        val moves = if (exercises == 1) "1 exercise" else "$exercises exercises"
                                        Text("$moves · " + if (sets == 1) "1 set" else "$sets sets")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        routine.exercises.forEachIndexed { i, exercise ->
                            item {
                                Text("${i + 1}. ${exercise.name}", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                            }
                            item {
                                val group = if (exercise.group > 0) "Superset ${exercise.group} · " else ""
                                val rest = if (exercise.sets.any { it.rest != null && it.rest != exercise.rest }) "Rest by set" else "Rest ${exercise.rest}s"
                                Text(group + rest, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            exercise.sets.forEachIndexed { index, set ->
                                item {
                                    val weight = if (set.kg > 0) " × ${set.kg.toString().removeSuffix(".0")} kg" else ""
                                    val unit = if (exercise.timed) "s" else " reps"
                                    val type = if (set.type == "Normal") "" else " · ${set.type}"
                                    val rest = if (exercise.sets.any { it.rest != null && it.rest != exercise.rest }) " · ${set.rest}s rest" else ""
                                    Text("${index + 1}  ·  ${set.reps}$unit$weight$type$rest", textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                    item {
                        WatchAction("Back", click = back)
                    }
                }
            }
        }
    }
}
