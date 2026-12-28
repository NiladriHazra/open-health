package dev.watchtracker.ui.connectors

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.watchtracker.data.connectors.*
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.domain.SourceCategory
import java.time.LocalDate

/** Synthetic Health Connect writers. Does not consult permissions, sync or device storage. */
@Composable
internal fun SourceReview(section: String, close: () -> Unit) = key(section) {
    if (section.startsWith("ONLINE_")) ConnectorReview(section, close)
    else HealthSourceReview(section, close)
}

@Composable
private fun HealthSourceReview(section: String, close: () -> Unit) {
    val sources = remember {
        val day = LocalDate.now()
        val apps = listOf(SourceWriter(SourcePolicy.SAMSUNG, "Samsung Health", day),
            SourceWriter(SourcePolicy.FITBIT, "Fitbit", day.minusDays(1)),
            SourceWriter(SourcePolicy.GOOGLE_FIT, "Google Fit", day.minusDays(7)))
        if (section == "EMPTY") emptyMap() else SourceMetric.entries.take(10).associateWith { metric ->
            apps.take(when (metric) {
                SourceMetric.ACTIVE, SourceMetric.SLEEP, SourceMetric.TOTAL -> 3
                SourceMetric.WORKOUTS, SourceMetric.STEPS -> 2
                else -> 1
            })
        }
    }
    val packages = listOf(SourcePolicy.SAMSUNG, SourcePolicy.FITBIT, SourcePolicy.GOOGLE_FIT)
    val swapped = listOf(packages.first(), packages.last(), packages[1])
    val defaults = SourcePolicy.detected(SourceCategory.entries.associateWith { packages.toSet() })
    var policy by remember {
        mutableStateOf(when (section) {
            "HIDDEN" -> defaults.showing(SourceMetric.ACTIVE, packages.toSet(), packages.take(2).toSet())
            "SAVED" -> defaults.reorder(SourceMetric.SLEEP, swapped)
            else -> defaults
        })
    }
    val metric = when (section) {
        "ENERGY", "VISIBILITY", "HIDE_SELECTED", "HIDDEN" -> SourceMetric.ACTIVE
        "SLEEP", "ORDER", "REORDERED", "SAVED" -> SourceMetric.SLEEP
        else -> null
    }
    val mode = when (section) {
        "VISIBILITY", "HIDE_SELECTED" -> SourceEdit.VISIBILITY
        "ORDER", "REORDERED" -> SourceEdit.ORDER
        "APPS" -> SourceEdit.APPS
        else -> null
    }
    val draft = when (section) {
        "HIDE_SELECTED" -> packages.take(2)
        "REORDERED" -> swapped
        else -> null
    }
    SourceManager(ConnectorsState(policy = policy, dataSources = sources), { policy = it },
        { policy = defaults.copy(hidden = policy.hidden, disabled = policy.disabled) }, {}, close, metric, mode, draft)
}

/** Exercise the real connector sheet with no account, network or device records. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectorReview(section: String, close: () -> Unit) {
    val slug = when (section) {
        "ONLINE_GOOGLE" -> "google_health"
        "ONLINE_DEXCOM_MULTIPLE", "ONLINE_DEXCOM_INACTIVE", "ONLINE_DEXCOM_PENDING" -> "dexcom"
        else -> section.substringAfter("ONLINE_").lowercase()
    }
    val app = remember(slug) {
        val toolkit = Toolkit(slug, slug, null, "", listOf("health"), false, 1, configured = true)
        ServiceCatalog.merge(listOf(toolkit)).first { it.online == slug }
    }
    val preview = when (slug) {
        "dexcom" -> if (section == "ONLINE_DEXCOM") "Sample · 104 mg/dL · 10:20\nDexcom preview · May be delayed" else null
        "google_health" -> "Walk · 28 min · Dec 18, 09:15\nRun · 42 min · Dec 17, 18:05"
        "exist" -> "Steps · 7811 · 2026-12-18\nWorkouts · 2 · 2026-12-18"
        else -> null
    }
    val status = when {
        section == "ONLINE_DEXCOM_PENDING" -> ServiceStatus.CONNECTING
        preview == null -> ServiceStatus.AVAILABLE
        else -> ServiceStatus.CONNECTED
    }
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        AppSheet(CatalogTile(app, ConnectWay.ONLINE, status),
            ConnectorsState(previews = if (preview == null) emptyMap() else mapOf(slug to preview),
                dexcomLinkCount = when {
                    section == "ONLINE_DEXCOM_MULTIPLE" -> 2
                    slug == "dexcom" -> 1
                    else -> 0
                }),
            installed = false, onConnect = close, onCheck = close, onConnectKey = {}, onFetch = close, onDisconnect = close,
            onOpenApp = close, onSharing = close, onClose = close)
    }
}
