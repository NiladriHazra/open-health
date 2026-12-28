package dev.watchtracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.HistoryWindow
import dev.watchtracker.data.ThemeMode
import dev.watchtracker.data.auth.GoogleAccount
import dev.watchtracker.domain.DayPhase
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** No device requests, account changes, cache operations or preference writes. */
@Composable
internal fun SettingsReview(sample: UiState, section: String, close: () -> Unit) {
    val sectionName = section.uppercase()
    var zones by rememberSaveable(sectionName) { mutableStateOf(sectionName in setOf("ZONES", "ZONE_METHOD", "ZONE_CUSTOM", "ZONE_RESERVE", "ZONE_MANUAL", "ZONE_THRESHOLD")) }
    val year = HistoryWindow.YEAR
    val two = HistoryWindow.TWO_YEARS
    val route = remember(sectionName) {
        SettingsStart(
            appearance = sectionName in setOf("LIGHT", "DARK", "SYSTEM", "WIDGETS"),
            widgets = sectionName == "WIDGETS",
            shortcuts = sectionName == "SHORTCUTS",
            customize = sectionName in setOf("CUSTOMIZE", "WINDOW", "PERIOD", "PERIOD_TWO", "TWO_YEARS", "SAVED"),
            window = when (sectionName) {
                "WINDOW", "PERIOD", "PERIOD_TWO" -> year
                "TWO_YEARS" -> two
                else -> null
            },
            picker = when (sectionName) {
                "PERIOD" -> year
                "PERIOD_TWO" -> two
                else -> null
            },
            saved = sectionName == "SAVED",
            resources = sectionName == "RESOURCES",
            reload = sectionName in setOf("RELOAD", "CONFIRM"),
            confirmReload = sectionName == "CONFIRM",
            account = sectionName in setOf("ACCOUNT", "DELETE", "DELETE_ERROR"),
            confirmDelete = sectionName == "DELETE",
            confirmSignOut = sectionName == "LOGOUT",
        )
    }
    var state by remember(sectionName) {
        mutableStateOf(sample.copy(
            account = GoogleAccount("sample", "alex@example.invalid", "Alex"),
            profile = sample.profile.copy(name = "Alex", birthDate = LocalDate.of(1995, 2, 18)),
            settings = if (sectionName in setOf("ZONE_RESERVE", "ZONE_MANUAL", "ZONE_THRESHOLD"))
                sample.settings.copy(maxHrOverride = 190, zonePreferences = dev.watchtracker.domain.ZonePreferences(
                    method = dev.watchtracker.domain.ZoneMethod.valueOf(sectionName.removePrefix("ZONE_")),
                    resting = 68, threshold = 164, manual = listOf(92, 118, 134, 150, 169),
                )) else sample.settings,
            deletingAccount = false,
            deletionIssue = if (sectionName == "DELETE_ERROR") "Verification canceled. Nothing was deleted." else null,
            themeMode = when (sectionName) {
                "DARK" -> ThemeMode.DARK
                "SYSTEM" -> ThemeMode.SYSTEM
                "LIGHT" -> ThemeMode.LIGHT
                else -> if (Palette.isDark) ThemeMode.DARK else ThemeMode.LIGHT
            },
            historyWindow = if (route.saved) two else year,
            refreshing = false, reloadMessage = null,
        ))
    }
    var signedOut by remember(sectionName) { mutableStateOf(sectionName == "SIGNED_OUT") }
    var reloaded by remember(sectionName) { mutableStateOf(sectionName == "RELOADED") }
    var banner by remember(sectionName) { mutableStateOf(true) }
    val previous = remember { Palette.isDark }
    DisposableEffect(Unit) { onDispose { Palette.isDark = previous } }
    Palette.isDark = when (state.themeMode) {
        ThemeMode.AUTO -> DayPhase.at(LocalTime.now()).dark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    BackHandler { close() }
    CompositionLocalProvider(LocalSettingsStart provides route) {
        WatchTrackerTheme {
            if (signedOut) {
                dev.watchtracker.ui.onboarding.IntroTour(onFinish = close, onGoogle = close, returningUser = true)
            } else if (reloaded) {
                val timestamp = remember { state.lastUpdated ?: Instant.now() }
                Box(Modifier.fillMaxSize()) {
                    HomeLayoutReview(state, "homeoverview", close)
                    if (banner) ReloadBanner(timestamp) { banner = false }
                }
            } else if (sectionName.startsWith("PIN_")) {
                val parts = sectionName.removePrefix("PIN_").split('_')
                val style = dev.watchtracker.widget.WidgetStyle.entries.firstOrNull { it.name == parts.first() }
                    ?: dev.watchtracker.widget.WidgetStyle.LIGHT
                WidgetPinSheet(preview = true, initial = style,
                    initialExample = WidgetExample.entries.firstOrNull { it.name in parts } ?: WidgetExample.FULL,
                    initialWidget = GalleryWidget.entries.firstOrNull { it.name in parts },
                    initialWide = "WIDE" in parts, onDismiss = close)
            } else SettingsScreen(state, onSettingsChange = { state = state.copy(settings = it) },
                onOpenHealthConnect = {}, onSelectSource = {}, onAiConsent = { state = state.copy(ai = state.ai.copy(consent = it)) },
                onSaveAiKey = {}, onThemeMode = { state = state.copy(themeMode = it) },
                onHistoryWindow = { state = state.copy(historyWindow = it) },
                onSync = {}, onOpenConnectors = {}, bottomInset = 16.dp, preview = true,
                onDeleteCloud = {}, onPreviewExit = { signedOut = true },
                onReload = {
                    state = state.copy(lastUpdated = Instant.now(), syncFailed = false, reloadMessage = "Sample data reloaded")
                }, onReloaded = { reloaded = true })
            if (sectionName == "GOALS") GoalsOverview(state, true,
                { state = state.copy(settings = it) }, close)
            if (zones) HeartZoneSettings(state.settings, save = { state = state.copy(settings = it) },
                close = { zones = false }, recentResting = 68, initial = when (sectionName) {
                    "ZONE_METHOD" -> ZoneEditor.METHOD
                    "ZONE_CUSTOM" -> ZoneEditor.MAXIMUM
                    else -> null
                })
        }
    }
}
