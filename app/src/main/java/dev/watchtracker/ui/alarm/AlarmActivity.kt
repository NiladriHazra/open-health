package dev.watchtracker.ui.alarm

import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.alarm.AlarmHaptic
import dev.watchtracker.data.alarm.SleepAlarm
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.theme.Heading
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The wake-up screen: over the lock screen, alarm sound that ramps up, and the chosen vibration. */
class AlarmActivity : ComponentActivity() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val settings = SleepAlarm.load(this)
        start(settings.haptic)
        setContent {
            dev.watchtracker.ui.theme.WatchTrackerTheme {
                DarkGlass(Color(0xFF6B4E8E)) {
                    WakeScreen(
                        onSnooze = {
                            stop()
                            SleepAlarm.recheckRing(this, 9)
                            finish()
                        },
                        onStop = { stop(); finish() },
                    )
                }
            }
        }
    }

    private fun start(haptic: AlarmHaptic) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@AlarmActivity, uri)
                isLooping = true
                setVolume(if (haptic == AlarmHaptic.PROGRESSIVE || haptic == AlarmHaptic.GENTLE) 0.15f else 0.8f, if (haptic == AlarmHaptic.PROGRESSIVE || haptic == AlarmHaptic.GENTLE) 0.15f else 0.8f)
                prepare(); start()
            }
        }
        vibrator = getSystemService(Vibrator::class.java)
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(haptic.pattern, 1)) }
        // Progressive: the sound rises over a minute.
        if (haptic == AlarmHaptic.PROGRESSIVE || haptic == AlarmHaptic.GENTLE) {
            Thread {
                var v = 0.15f
                while (v < 1f && player != null) {
                    Thread.sleep(4000)
                    v = (v + 0.06f).coerceAtMost(1f)
                    runCatching { player?.setVolume(v, v) }
                }
            }.start()
        }
    }

    private fun stop() {
        runCatching { player?.stop(); player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        getSystemService(NotificationManager::class.java).cancel(SleepAlarm.ALARM_ID)
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }
}

@Composable
private fun WakeScreen(onSnooze: () -> Unit, onStop: () -> Unit) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalTime.now(); delay(1000) } }
    val t = rememberInfiniteTransition(label = "dawn")
    val glow by t.animateFloat(0.3f, 0.7f, infiniteRepeatable(tween(2400), RepeatMode.Reverse), label = "glow")
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1028), Color(0xFF26215A), Color(0xFF6B4E8E), Color(0xFFE79A7A))))) {
        Canvas(Modifier.fillMaxSize()) {
            val rnd = java.util.Random(3)
            repeat(70) { drawCircle(Color.White.copy(alpha = 0.2f + rnd.nextFloat() * 0.6f), 0.6.dp.toPx() + rnd.nextFloat() * 1.2f, Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height * 0.55f)) }
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC98A).copy(alpha = glow), Color.Transparent), Offset(size.width / 2, size.height * 1.05f), size.width * 0.9f), size.width * 0.9f, Offset(size.width / 2, size.height * 1.05f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(60.dp))
            Text("Good morning", style = TextStyle(fontSize = 18.sp), color = Color.White.copy(alpha = 0.8f))
            Text(DateTimeFormatter.ofPattern("h:mm", Locale.US).format(now), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 88.sp, letterSpacing = (-2).sp), color = Color.White)
            Text(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US).format(java.time.LocalDate.now()), style = TextStyle(fontSize = 16.sp), color = Color.White.copy(alpha = 0.75f))
            Spacer(Modifier.weight(1f))
            Atom(size = 96.dp, expression = AtomExpression.HAPPY, motion = AtomMotion.BOB)
            Spacer(Modifier.height(40.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton(onSnooze, Modifier.weight(1f).heightIn(min = 58.dp)) { Text("Snooze 9 min", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                Button(onStop, Modifier.weight(1f).heightIn(min = 58.dp)) { Text("Stop", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
