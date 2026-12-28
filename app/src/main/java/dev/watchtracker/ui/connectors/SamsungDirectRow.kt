package dev.watchtracker.ui.connectors

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.data.samsung.SamsungDirectSync
import dev.watchtracker.data.samsung.SamsungHealthSource
import dev.watchtracker.data.samsung.SamsungStatus
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.ZoneId

/** One line per state: what's true now, and the single thing to do about it. */
internal fun SamsungStatus?.line(): String = when (this) {
    null -> "Checking…"
    SamsungStatus.NOT_INSTALLED -> "Samsung Health isn't installed"
    SamsungStatus.UPDATE_REQUIRED -> "Update Samsung Health to connect"
    SamsungStatus.NOT_READY -> "Open Samsung Health once"
    SamsungStatus.DEVELOPER_MODE_OFF -> "Turn on Samsung Health developer mode"
    SamsungStatus.NO_PERMISSION -> "Energy, sleep score, skin temp"
    SamsungStatus.PARTIAL -> "Some data allowed"
    SamsungStatus.READY -> "Energy, sleep score, skin temp"
    SamsungStatus.UNAVAILABLE -> "Samsung Health didn't answer"
}

private fun SamsungStatus?.action(): String? = when (this) {
    SamsungStatus.UPDATE_REQUIRED -> "Update"
    SamsungStatus.NOT_READY, SamsungStatus.DEVELOPER_MODE_OFF -> "Open"
    SamsungStatus.NO_PERMISSION, SamsungStatus.PARTIAL -> "Allow"
    SamsungStatus.UNAVAILABLE -> "Retry"
    else -> null
}

/** The developer mode path inside Samsung Health, one short line per step. */
internal val DeveloperModeSteps = listOf(
    "Samsung Health › ⋮ › Settings",
    "About Samsung Health › tap version 10 times",
    "Developer mode › agree",
    "Turn on Developer Mode for Data Read",
)

/**
 * "Samsung Health direct": the Data SDK connection that adds Samsung's own Energy Score, sleep
 * score and skin temperature. Shows its status in one line with a single action, and syncs as
 * soon as access is granted. [onConnected] runs after that first sync.
 */
@Composable
fun SamsungDirectRow(modifier: Modifier = Modifier, onConnected: () -> Unit = {}) {
    val context = LocalContext.current
    val sync = remember(context) { SamsungDirectSync(context) }
    val status by SamsungDirectSync.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var showSteps by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { sync.checkStatus() } }

    fun act() {
        when (status) {
            SamsungStatus.NOT_READY, SamsungStatus.DEVELOPER_MODE_OFF -> openSamsungHealth(context)
            SamsungStatus.UNAVAILABLE -> scope.launch { sync.checkStatus() }
            else -> {
                val activity = context.findActivity() ?: return
                busy = true
                scope.launch {
                    val result = runCatching { sync.requestPermissions(activity) }.getOrNull()
                    if (result?.canRead == true) {
                        runCatching { sync.refresh(SYNC_DAYS, ZoneId.systemDefault(), force = true) }
                        onConnected()
                    }
                    busy = false
                }
            }
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PackageLogo(SamsungHealthSource.PACKAGE, "Samsung Health", size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Samsung Health direct", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor(status)))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        status.line(),
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (status == SamsungStatus.DEVELOPER_MODE_OFF) {
                        Icon(
                            Icons.Outlined.Info,
                            "How to turn it on",
                            tint = Palette.textSecondary,
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { showSteps = !showSteps },
                        )
                    }
                }
            }
            when {
                busy -> ActivityIndicator(Modifier.size(20.dp), color = Palette.textSecondary)
                status.action() != null -> {
                    GlassTextButton(::act, prominent = true) { Text(status.action()!!) }
                }
            }
        }
        AnimatedVisibility(visible = showSteps && status == SamsungStatus.DEVELOPER_MODE_OFF) {
            Column(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .hairline(RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DeveloperModeSteps.forEachIndexed { i, step ->
                    Text("${i + 1}. $step", style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun dotColor(status: SamsungStatus?): Color = when (status) {
    SamsungStatus.READY -> Color(0xFF3FB97D)
    SamsungStatus.PARTIAL, SamsungStatus.NO_PERMISSION, SamsungStatus.DEVELOPER_MODE_OFF,
    SamsungStatus.UPDATE_REQUIRED, SamsungStatus.NOT_READY,
    -> Color(0xFFE5A53B)
    else -> Palette.textMuted
}

private fun openSamsungHealth(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(SamsungHealthSource.PACKAGE)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (intent != null) runCatching { context.startActivity(intent) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val SYNC_DAYS = 60
