package dev.watchtracker.ui.food

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.data.auth.GoogleAuth
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.CloudException
import dev.watchtracker.data.connectors.ComposioClient
import dev.watchtracker.data.connectors.ConnectedAccount
import dev.watchtracker.data.connectors.connectorPreview
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val DEXCOM = "dexcom"

internal enum class DexcomStage(val action: String?, val detail: String) {
    OFFLINE(null, "Sample only. Online actions are off."),
    LOCAL_ONLY(null, "This build supports Health Connect only."),
    SIGNED_OUT(null, "Sign in to Open Health in Settings for online access. Health Connect works without sign-in."),
    CHECK("Check availability", "Check for browser sign-in. Open Health won’t ask for a Dexcom password or Follow invitation."),
    UNAVAILABLE("Check again", "Online Dexcom linking isn’t enabled for Open Health. Try Health Connect if your sensor app supports it."),
    READY("Continue in browser", "Composio opens Dexcom sign-in. Review access there before linking."),
    WAITING("Check connection", "Finish signing in through your browser, then check the connection here."),
    NO_BROWSER("Check connection", "Couldn’t open the browser. Disconnect the pending link in Data sources before trying again."),
    MISSING("Check again", "We couldn’t find that link. Check again or close this preview to start over."),
    EXPIRED("Check again", "The Dexcom link expired. Disconnect it in Data sources before linking again."),
    DISABLED("Check again", "This Dexcom link is disabled. Check again later or use Health Connect."),
    FAILED("Check again", "The Dexcom link is inactive. Disconnect it in Data sources before linking again."),
    MANAGE("Check again", "We couldn’t verify a single Dexcom link. No reading was requested."),
    CONNECTED("Preview latest reading", "Dexcom linked · Read on request"),
}

internal fun dexcomEntry(signedIn: Boolean, canSignIn: Boolean): DexcomStage = when {
    signedIn -> DexcomStage.CHECK
    canSignIn -> DexcomStage.SIGNED_OUT
    else -> DexcomStage.LOCAL_ONLY
}

internal fun dexcomSetupUnavailable(error: Throwable): Boolean = error is CloudException && when (error.status) {
    422 -> error.type == "connector_setup_required" || error.type == "unsupported_connector"
    503 -> error.type == "connectors_unavailable"
    else -> false
}

/** Never guess between linked accounts, or mistake a browser return for a confirmed grant. */
internal fun dexcomStage(accounts: List<ConnectedAccount>, expectedId: String?): DexcomStage {
    val rows = accounts.filter { it.toolkitSlug == DEXCOM }
    val link = rows.singleOrNull()
    return when {
        rows.isEmpty() -> if (expectedId == null) DexcomStage.READY else DexcomStage.MISSING
        link == null || link.id.isBlank() || (expectedId != null && expectedId != link.id) -> DexcomStage.MANAGE
        link.active -> DexcomStage.CONNECTED
        link.pending -> DexcomStage.WAITING
        link.status.equals("EXPIRED", true) -> DexcomStage.EXPIRED
        link.status.equals("DISABLED", true) -> DexcomStage.DISABLED
        link.status.uppercase() in setOf("REVOKED", "INACTIVE", "FAILED") -> DexcomStage.FAILED
        else -> DexcomStage.MANAGE
    }
}

/** No catalogue, account or reading requests on entry or resume. Never save a grant or preview. */
@Composable
internal fun HostedDexcomPreview(artwork: Int) {
    val context = LocalContext.current
    val cloud = remember(context) { Cloud.get(context) }
    val session by cloud.connectorScope.collectAsStateWithLifecycle()
    key(session) {
        val client = remember { ComposioClient(cloud) }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val scope = rememberCoroutineScope()
        var stage by remember { mutableStateOf(dexcomEntry(client.signedIn, GoogleAuth().isConfigured)) }
        var accountId by remember { mutableStateOf<String?>(null) }
        var preview by remember { mutableStateOf<String?>(null) }
        var message by remember { mutableStateOf<String?>(null) }
        var pending by remember { mutableStateOf<Job?>(null) }
        fun visible() = client.signedIn && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            pending?.cancel()
            preview = null
        }
        DexcomPreviewContent(artwork, stage, preview, message, busy = pending != null) {
            if (!visible() || pending != null || stage.action == null) return@DexcomPreviewContent
            preview = null
            message = null
            val job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val requested = stage
                    if (requested != DexcomStage.READY && requested != DexcomStage.CONNECTED) {
                        val available = client.healthToolkits().any { it.slug == DEXCOM && it.ready }
                        if (!visible()) return@launch
                        if (!available) {
                            stage = DexcomStage.UNAVAILABLE
                            return@launch
                        }
                    }
                    // A browser return or a stale button cannot authorize a new link or select another account.
                    val accounts = client.accounts()
                    if (!visible()) return@launch
                    val verified = dexcomStage(accounts, accountId)
                    if (requested == DexcomStage.NO_BROWSER && verified == DexcomStage.WAITING) return@launch
                    stage = verified
                    if (stage == DexcomStage.CONNECTED || stage == DexcomStage.WAITING) {
                        accountId = accounts.single { it.toolkitSlug == DEXCOM }.id
                    }
                    if (stage != requested) return@launch
                    when (requested) {
                        DexcomStage.READY -> {
                            val link = client.link(DEXCOM)
                            if (!visible()) return@launch
                            if (link.connectedAccountId.isNullOrBlank()) {
                                stage = DexcomStage.MANAGE
                                return@launch
                            }
                            accountId = link.connectedAccountId
                            stage = DexcomStage.WAITING
                            try {
                                CustomTabsIntent.Builder().setShowTitle(true).build()
                                    .launchUrl(context, Uri.parse(link.redirectUrl))
                            } catch (_: ActivityNotFoundException) {
                                stage = DexcomStage.NO_BROWSER
                            } catch (_: SecurityException) {
                                stage = DexcomStage.NO_BROWSER
                            }
                        }
                        DexcomStage.CONNECTED -> {
                            val id = accountId ?: return@launch
                            val (_, json) = client.fetchLatest(DEXCOM, id)
                            if (visible() && accountId == id) {
                                preview = connectorPreview(DEXCOM, json, emptyList(), ZoneId.systemDefault())
                            }
                        }
                        else -> Unit
                    }
                } catch (error: Exception) {
                    val safe = ComposioClient.message(error)
                    if (visible()) {
                        if (dexcomSetupUnavailable(error)) {
                            stage = DexcomStage.UNAVAILABLE
                        } else {
                            message = safe
                            stage = DexcomStage.CHECK
                        }
                    }
                } finally {
                    pending = null
                }
            }
            pending = job
            job.start()
        }
    }
}

@Composable
internal fun DexcomPreviewContent(
    artwork: Int, stage: DexcomStage, preview: String? = null, message: String? = null,
    busy: Boolean = false, act: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Image(painterResource(artwork), null, Modifier.size(108.dp))
        Text("Dexcom preview", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall,
            color = Palette.textPrimary)
        Column(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.History, null, Modifier.size(22.dp), tint = Palette.accent)
                Text("Latest reading in the past 24 hours", style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(22.dp), tint = Palette.accent)
                Text("May be delayed · No alerts or chart imports", style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textPrimary)
            }
        }
        if (preview != null) Text(preview, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Palette.textPrimary)
        Text(message ?: stage.detail, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        if (act == null && stage != DexcomStage.OFFLINE) {
            Text("Sample only · Online actions are off", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodySmall)
        }
        stage.action?.let { label ->
            PrimaryButton(if (busy) "Checking…" else label, enabled = !busy && act != null,
                icon = if (stage == DexcomStage.READY) Icons.Outlined.OpenInNew else null) { act?.invoke() }
        }
        if (stage in setOf(DexcomStage.CONNECTED, DexcomStage.WAITING, DexcomStage.NO_BROWSER,
                DexcomStage.MANAGE, DexcomStage.EXPIRED, DexcomStage.FAILED, DexcomStage.DISABLED)) {
            Text("Manage links in Settings → Data sources → Dexcom.", style = MaterialTheme.typography.bodySmall,
                color = Palette.textSecondary, textAlign = TextAlign.Center)
        }
    }
}
