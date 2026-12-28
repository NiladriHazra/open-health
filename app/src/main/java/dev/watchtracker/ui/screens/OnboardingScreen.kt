package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import android.content.Context
import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.watchtracker.Phase
import dev.watchtracker.R
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.connectors.BrandLogo
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

@Composable
fun OnboardingScreen(
    phase: Phase,
    source: DataSource,
    onSelectSource: (DataSource) -> Unit,
    onConnect: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    installedSources: Set<DataSource>? = null,
) {
    val context = LocalContext.current
    val name = stringResource(R.string.app_name)
    var asked by rememberSaveable { mutableStateOf(false) }
    var launchError by remember(phase, source) { mutableStateOf<String?>(null) }
    val installed = installedSources ?: rememberInstalledSources()
    val missing = phase as? Phase.NeedsHealthConnect
    val title = when (phase) {
        Phase.Loading -> "Checking Health Connect"
        Phase.NeedsPermission -> "Where is your health data?"
        is Phase.NeedsHealthConnect -> if (phase.canInstall) "Set up Health Connect" else "Health Connect is unavailable"
        is Phase.Error -> "Couldn’t read your health data"
        Phase.Ready -> "Waiting for your first sync"
    }
    val detail = when (phase) {
        Phase.Loading -> "Looking for shared records on this phone."
        Phase.NeedsPermission -> "Choose which app $name should read first for sleep, heart rate and activity."
        is Phase.NeedsHealthConnect -> if (phase.canInstall)
            "Install or update Health Connect to share data from your watch and fitness apps."
            else "This phone doesn’t currently support Health Connect. Check for an Android update, then try again."
        is Phase.Error -> "Check that $name has permission to read Health Connect, then try again."
        Phase.Ready -> "Sync your watch in its companion app, then check again."
    }
    val manageAccess: () -> Unit = {
        if (installedSources != null) onRetry()
        else if (!openFirst(context, HealthConnectSource.manageAppIntents(context, context.packageName))) {
            launchError = "Open Health Connect in Android settings to review access."
        }
    }
    Column(
        Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()
            .padding(horizontal = 22.dp).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (phase == Phase.Loading) ActivityIndicator(Modifier.size(36.dp), color = Palette.textPrimary)
            else BrandLogo(R.drawable.logo_health_connect, "Health Connect", 50.dp)
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text(detail, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = Palette.textSecondary)
            if (phase == Phase.NeedsPermission) {
                Spacer(Modifier.height(24.dp))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DataSource.entries.forEach { option ->
                        SourceOption(option, option == source, option in installed) { onSelectSource(option) }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Crossfade(source, animationSpec = tween(170), label = "Sharing instructions") { choice ->
                    val hint = when {
                        choice == DataSource.HEALTH_CONNECT -> "Choose your watch’s sharing app after you grant read access."
                        choice !in installed -> "Install ${choice.title} to sync new records. You can still read existing Health Connect data."
                        else -> "Enable Health Connect sharing in ${choice.title}. Next, choose what $name can read."
                    }
                    Text(hint, Modifier.fillMaxWidth().padding(horizontal = 6.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
            launchError?.let {
                Text(it, Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
            }
        }
        if (phase == Phase.NeedsPermission && asked || phase is Phase.Error || phase == Phase.Ready) {
            TextButton(onClick = manageAccess) { Text("Review access in Health Connect", color = Palette.textPrimary) }
        }
        when {
            phase == Phase.Loading -> Unit
            missing?.canInstall == true -> BigButton("Get Health Connect", {
                if (runCatching(onInstall).isFailure && installedSources == null &&
                    !openFirst(context, HealthConnectSource.storeIntents("com.google.android.apps.healthdata"))) {
                    launchError = "Open the Play Store and search for Health Connect."
                }
            })
            phase == Phase.NeedsPermission -> BigButton(if (asked) "Request access again" else "Continue", {
                asked = true
                if (runCatching(onConnect).isFailure) manageAccess()
            })
            else -> BigButton(if (phase is Phase.Error) "Try again" else "Check again", onRetry)
        }
    }
}

private fun openFirst(context: Context, intents: List<Intent>) =
    intents.any { runCatching { context.startActivity(it) }.isSuccess }

@Composable
internal fun rememberInstalledSources(): Set<DataSource> {
    val context = LocalContext.current
    var installed by remember(context) { mutableStateOf(emptySet<DataSource>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installed = DataSource.entries.filterTo(mutableSetOf()) { it.isInstalled(context) }
    }
    return installed
}

@Composable
internal fun SourceOption(source: DataSource, selected: Boolean, installed: Boolean, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    val outline by animateColorAsState(if (selected) Palette.textPrimary else Color.Transparent,
        animationSpec = tween(150), label = "Source selection")
    val mark by animateColorAsState(if (selected) Palette.textPrimary else Palette.track,
        animationSpec = tween(150), label = "Source indicator")
    Row(
        Modifier.fillMaxWidth().pressSquish(0.985f)
            .cardSurface(shape).border(1.dp, outline, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (logo, devices) = when (source) {
            DataSource.HEALTH_CONNECT -> R.drawable.logo_health_connect to "Garmin, Polar, Wear OS and more"
            DataSource.FITBIT -> R.drawable.logo_fitbit to "Fitbit devices and Pixel Watch"
            DataSource.GOOGLE_FIT -> R.drawable.logo_google_fit to "Android phones and watches"
            DataSource.SAMSUNG_HEALTH -> R.drawable.logo_samsung_health to "Galaxy Watch and Galaxy Ring"
        }
        BrandLogo(logo, source.title, 36.dp, Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(source.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(if (installed || source == DataSource.HEALTH_CONNECT) devices else "Not installed on this phone",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(20.dp).clip(CircleShape).background(mark), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Filled.Check, null, tint = Palette.background, modifier = Modifier.size(14.dp))
        }
    }
}
