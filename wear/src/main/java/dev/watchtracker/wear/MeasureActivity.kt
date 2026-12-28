package dev.watchtracker.wear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

/** One on-demand measurement: instructions, the live measurement, then the result. */
class MeasureActivity : ComponentActivity() {
    private lateinit var measurer: Measurer

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) begin() else measurerFail()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val kind = runCatching { MeasureKind.valueOf(intent.getStringExtra(EXTRA_KIND).orEmpty()) }.getOrDefault(MeasureKind.SPO2)
        measurer = Measurer(this, lifecycleScope, kind)
        // Asks the phone for the latest profile; it answers on /openwatch/profile.
        if (kind == MeasureKind.BODY) lifecycleScope.launch(Dispatchers.IO) { PhoneLink.sendStatus(this@MeasureActivity) }
        setContent {
            val state by measurer.state.collectAsState()
            var profile by remember { mutableStateOf(WearState.bodyProfile(this)) }
            var editing by remember { mutableStateOf(false) }
            MeasureScreen(
                kind = kind,
                state = state,
                profile = profile,
                editingProfile = editing || (kind == MeasureKind.BODY && !profile.complete && state == MeasureState.Ready),
                onProfile = { p -> WearState.saveBodyProfile(this, p); profile = WearState.bodyProfile(this); editing = false },
                onEditProfile = { editing = true },
                onStart = { start() },
                onClose = { finish() },
            )
        }
    }

    private fun start() {
        val missing = MeasurePermissions.missing(this, measurer.kind)
        if (missing.isEmpty()) begin() else askPermissions.launch(missing.toTypedArray())
    }

    private fun begin() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        measurer.start(WearState.bodyProfile(this).takeIf { it.complete })
    }

    private fun measurerFail() = measurer.blocked("Allow the sensor permission to measure")

    override fun onStop() {
        super.onStop()
        // Leaving the screen ends the measurement; nothing half-done is kept.
        if (measurer.state.value is MeasureState.Measuring || measurer.state.value is MeasureState.Connecting) measurer.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private const val EXTRA_KIND = "kind"

        fun open(context: Context, kind: MeasureKind) {
            context.startActivity(Intent(context, MeasureActivity::class.java).putExtra(EXTRA_KIND, kind.name))
        }
    }
}

/** Runtime permissions each measurement needs on Wear OS 6 and later (none before). */
object MeasurePermissions {
    fun needed(kind: MeasureKind): List<String> = if (android.os.Build.VERSION.SDK_INT < 36) emptyList() else when (kind) {
        MeasureKind.ECG -> listOf(WearState.heartRatePermission)
        MeasureKind.SPO2 -> listOf("android.permission.health.READ_OXYGEN_SATURATION")
        MeasureKind.BODY -> listOf("android.permission.health.READ_BODY_FAT")
    }

    fun missing(context: Context, kind: MeasureKind): List<String> = needed(kind).filterNot { WearState.granted(context, it) }
}

private fun instructions(kind: MeasureKind): List<String> = when (kind) {
    MeasureKind.ECG -> listOf(
        "Sit and rest your arm on a table",
        "Wear the watch snug on your wrist",
        "Rest a fingertip of your other hand on the top button for 30 s",
    )
    MeasureKind.BODY -> listOf(
        "Sit still with your arms away from your body",
        "Middle and ring fingers on the two buttons",
        "Keep them there for about 15 s",
    )
    MeasureKind.SPO2 -> listOf(
        "Rest your arm on a table, wrist flat",
        "Wear the watch snug, a finger above the wrist bone",
        "Keep still for about 30 s",
    )
}

@Composable
private fun MeasureScreen(
    kind: MeasureKind,
    state: MeasureState,
    profile: BodyProfile,
    editingProfile: Boolean,
    onProfile: (BodyProfile) -> Unit,
    onEditProfile: () -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    MaterialTheme {
        AppScaffold {
            when {
                editingProfile -> ProfileEditor(profile, onProfile)
                state is MeasureState.Measuring || state is MeasureState.Connecting -> Live(kind, state)
                else -> {
                    val listState = rememberScalingLazyListState()
                    ScreenScaffold(scrollState = listState) { padding ->
                        ScalingLazyColumn(
                            state = listState,
                            contentPadding = padding,
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            when (state) {
                                is MeasureState.Done -> {
                                    item { ListHeader { Text(kind.title) } }
                                    item { Text(state.headline, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center) }
                                    state.lines.forEach { (label, value) ->
                                        item {
                                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(value, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                    item {
                                        Text(
                                            if (state.sent) "Sent to your phone" else "Sends when your phone is near",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                    if (kind == MeasureKind.ECG) item {
                                        Text("Not for diagnosis", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    item { Button(onClick = onClose, label = { Text("Done") }) }
                                }
                                is MeasureState.Failed -> {
                                    item { ListHeader { Text(kind.title) } }
                                    item { Text(state.message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
                                    item { Button(onClick = onStart, label = { Text("Try again") }) }
                                }
                                else -> {
                                    item { ListHeader { Text(kind.title) } }
                                    instructions(kind).forEachIndexed { i, line ->
                                        item {
                                            Text(
                                                "${i + 1}. $line",
                                                style = MaterialTheme.typography.bodySmall,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 6.dp),
                                            )
                                        }
                                    }
                                    if (kind == MeasureKind.BODY && profile.complete) item {
                                        FilledTonalButton(
                                            onClick = onEditProfile,
                                            label = { Text("About you") },
                                            secondaryLabel = { Text(profileLine(profile)) },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (kind == MeasureKind.ECG) item {
                                        Text("Not for diagnosis", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    item { Button(onClick = onStart, label = { Text("Start") }, modifier = Modifier.fillMaxWidth()) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun profileLine(p: BodyProfile) =
    "${p.heightCm?.toInt()} cm, ${String.format(Locale.US, "%.1f", p.weightKg)} kg, ${p.age}, ${if (p.sex == "male") "male" else "female"}"

/** The measurement in progress: a ring filling up, one line of guidance, and the ECG trace live. */
@Composable
private fun Live(kind: MeasureKind, state: MeasureState) {
    val measuring = state as? MeasureState.Measuring
    val ink = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(progress = { measuring?.progress ?: 0f }, modifier = Modifier.fillMaxSize().padding(4.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
            Text(kind.title, style = MaterialTheme.typography.titleSmall)
            if (kind == MeasureKind.ECG && !measuring?.trace.isNullOrEmpty()) {
                val trace = measuring!!.trace
                Canvas(Modifier.fillMaxWidth().height(56.dp).padding(vertical = 6.dp)) {
                    val lo = trace.min(); val hi = trace.max().let { if (it - lo < 0.05f) lo + 0.05f else it }
                    val path = Path()
                    trace.forEachIndexed { i, v ->
                        val p = Offset(i * size.width / (trace.size - 1).coerceAtLeast(1), size.height - (v - lo) / (hi - lo) * size.height)
                        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                    }
                    drawPath(path, Color(0xFFFF5A6E), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            } else {
                Box(Modifier.size(8.dp))
            }
            Text(
                if (state is MeasureState.Connecting) "Getting ready" else measuring?.hint.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = if (measuring?.progress == 0f) ink else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Height, weight, age and sex for body composition, when the phone hasn't shared them. */
@Composable
private fun ProfileEditor(start: BodyProfile, onSave: (BodyProfile) -> Unit) {
    var height by remember { mutableStateOf(start.heightCm?.toInt() ?: 170) }
    var weight by remember { mutableStateOf(start.weightKg ?: 70.0) }
    var age by remember { mutableStateOf(start.age ?: 30) }
    var sex by remember { mutableStateOf(start.sex) }
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState) { padding ->
        ScalingLazyColumn(state = listState, contentPadding = padding, modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            item { ListHeader { Text("About you") } }
            item { Text("Needed to work out body composition", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
            item { Stepper("Height", "$height cm", { height = (height - 1).coerceAtLeast(100) }, { height = (height + 1).coerceAtMost(250) }) }
            item { Stepper("Weight", String.format(Locale.US, "%.1f kg", weight), { weight = (weight - 0.5).coerceAtLeast(25.0) }, { weight = (weight + 0.5).coerceAtMost(300.0) }) }
            item { Stepper("Age", "$age", { age = (age - 1).coerceAtLeast(10) }, { age = (age + 1).coerceAtMost(100) }) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("female" to "Female", "male" to "Male").forEach { (key, label) ->
                        if (sex == key) Button(onClick = { sex = key }, label = { Text(label) })
                        else FilledTonalButton(onClick = { sex = key }, label = { Text(label) })
                    }
                }
            }
            item {
                Button(
                    onClick = { onSave(BodyProfile(height.toDouble(), weight, sex, age)) },
                    enabled = sex != null,
                    label = { Text("Save") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        FilledTonalButton(onClick = onMinus, label = { Text("-") }, modifier = Modifier.size(44.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
        FilledTonalButton(onClick = onPlus, label = { Text("+") }, modifier = Modifier.size(44.dp))
    }
}
