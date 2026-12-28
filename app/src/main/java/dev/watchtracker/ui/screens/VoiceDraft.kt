package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.ThinkingDots
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

internal data class VoiceIndicator(val seconds: Int, val volume: Float, val decoding: Boolean)
internal val LocalVoiceIndicator = staticCompositionLocalOf<VoiceIndicator?> { null }
internal val LocalMicrophoneBlocked = staticCompositionLocalOf { false }

internal fun voiceDraft(text: String, transcript: String?): String {
    val words = transcript?.trim().orEmpty()
    return if (words.isEmpty()) text else listOf(text.trimEnd(), words).filter(String::isNotEmpty).joinToString(" ")
}

/** Dictation never sends a message. Local recognition is preferred and the system fallback is explicit. */
@Composable
internal fun VoiceDraft(tint: Color, onActive: (Boolean) -> Unit, onText: (String) -> Unit) {
    val context = LocalContext.current
    val sample = LocalVoiceIndicator.current
    if (sample != null) {
        var active by remember { mutableStateOf(true) }
        LaunchedEffect(active) { onActive(active) }
        if (active) {
            DictationIndicator(sample, tint, { active = false }, { active = false })
            return
        }
    }
    val initiallyBlocked = LocalMicrophoneBlocked.current
    var denied by remember { mutableStateOf(initiallyBlocked) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val accept by rememberUpdatedState(onText)
    var fallback by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    var engine by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var decoding by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var volume by remember { mutableFloatStateOf(0f) }
    fun release() {
        val previous = engine
        engine = null
        if (previous != null) onActive(false)
        decoding = false
        previous?.cancel()
        previous?.destroy()
    }
    fun complete(words: String?) {
        release()
        if (words.isNullOrBlank()) issue = "No speech detected. Try again or type your message."
        else accept(words)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) release() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); release() }
    }
    fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    fun listen() {
        if (Build.VERSION.SDK_INT < 31 || engine != null) return
        seconds = 0
        volume = 0f
        runCatching {
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            engine = recognizer
            onActive(true)
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    if (engine === recognizer) volume = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { if (engine === recognizer) decoding = true }
                override fun onError(error: Int) {
                    if (engine !== recognizer) return
                    release()
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> complete(null)
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> denied = true
                        else -> fallback = true
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (engine === recognizer) complete(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(request())
        }.onFailure { release(); fallback = true }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else denied = true
    }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) complete(it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
    }
    fun finish() {
        decoding = true
        engine?.stopListening()
    }
    BackHandler(engine != null) { release() }
    LaunchedEffect(engine, decoding) {
        if (engine == null) return@LaunchedEffect
        if (decoding) {
            delay(12000)
            release()
            issue = "Dictation timed out. Try again."
        } else {
            while (seconds < 60) { delay(1000); seconds++ }
            finish()
        }
    }
    if (engine == null) {
        IconButton(onClick = {
            if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) fallback = true
            else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(Icons.Outlined.Mic, "Dictate message", tint = Palette.textPrimary, modifier = Modifier.size(21.dp)) }
    } else {
        DictationIndicator(VoiceIndicator(seconds, volume, decoding), tint, ::release, ::finish)
    }
    if (denied) AlertDialog(onDismissRequest = { denied = false },
        title = { Text("Microphone access is off") },
        text = { Text("Allow microphone access in Android settings to dictate. Your draft stays here.") },
        confirmButton = { TextButton({
            denied = false
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            runCatching { context.startActivity(intent) }.onFailure { issue = "Open Open Health in Android settings and allow microphone access." }
        }, enabled = !initiallyBlocked) { Text("Open settings") } },
        dismissButton = { TextButton({ denied = false }) { Text("Keep typing") } })
    if (fallback) AlertDialog(onDismissRequest = { fallback = false },
        title = { Text("Use Android voice input?") },
        text = { Text("On-device dictation is unavailable. Your speech provider may process audio online. Review the text before you send it.") },
        confirmButton = { TextButton({
            fallback = false
            runCatching { system.launch(request()) }.onFailure { issue = "No voice input app is available. You can still type a message." }
        }) { Text("Use voice input") } },
        dismissButton = { TextButton({ fallback = false }) { Text("Cancel") } })
    issue?.let { message ->
        AlertDialog(onDismissRequest = { issue = null }, title = { Text("Dictation") }, text = { Text(message) },
            confirmButton = { TextButton({ issue = null }) { Text("OK") } })
    }
}

@Composable
private fun DictationIndicator(state: VoiceIndicator, tint: Color, cancel: () -> Unit, finish: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(cancel) { Icon(Icons.Outlined.Close, "Cancel dictation", tint = Palette.textPrimary) }
        if (state.decoding) {
            Spacer(Modifier.width(6.dp))
            ThinkingDots(label = "Transcribing")
        } else {
            val level by animateFloatAsState(state.volume, label = "Voice level")
            Canvas(Modifier.size(9.dp)) { drawCircle(Palette.critical) }
            Spacer(Modifier.width(8.dp))
            Text("%d:%02d".format(state.seconds / 60, state.seconds % 60),
                style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            Canvas(Modifier.weight(1f).height(34.dp).padding(horizontal = 10.dp)) {
                val count = (size.width / 5.dp.toPx()).toInt().coerceIn(1, 48)
                repeat(count) { i ->
                    val y = size.height * (.045f + .38f * level * ((i * 3) % 5 + 1) / 5f)
                    val x = size.width * (i + .5f) / count
                    drawLine(tint, Offset(x, center.y-y), Offset(x, center.y+y), 2.dp.toPx(), StrokeCap.Round)
                }
            }
            GlassIconButton(finish) {
                Icon(Icons.Outlined.Check, "Finish dictation")
            }
        }
    }
}
