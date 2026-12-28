package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.hairline
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.watchtracker.data.weather.*
import dev.watchtracker.UiState
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal data class WeatherReview(
    val state: WeatherState,
    val now: Instant,
    val open: Boolean = false,
    val search: Boolean = false,
    val failure: WeatherFailure? = null,
    val candidates: List<WeatherPlace> = emptyList(),
)
internal val LocalWeatherReview = staticCompositionLocalOf<WeatherReview?> { null }

internal fun WeatherHour.condition(): String = when {
    "thunder" in symbol -> "Thunderstorms"
    "snow" in symbol -> "Snow"
    "sleet" in symbol -> "Sleet"
    "rainshowers" in symbol -> "Showers"
    "heavyrain" in symbol -> "Heavy rain"
    "lightrain" in symbol -> "Light rain"
    "rain" in symbol -> "Rain"
    "fog" in symbol -> "Fog"
    "partlycloudy" in symbol -> "Partly cloudy"
    "cloudy" in symbol -> "Cloudy"
    "clearsky" in symbol -> "Clear"
    "fair" in symbol -> "Mostly clear"
    else -> "Forecast"
}

internal class WeatherControls(val forecast: WeatherForecast?, val area: String?, val chip: @Composable () -> Unit)

/** Local preview data never initializes a location provider or a live session. */
@Composable
internal fun rememberHomeWeather(active: Boolean, home: UiState): WeatherControls {
    val account = home.account?.sub
    val units = home.profile.units
    val review = LocalWeatherReview.current
    val preview = review != null || isAtomPreview() || LocalTodayPreview.current != null || LocalCalendarSample.current != null
    val app = LocalContext.current.applicationContext
    val repo = remember(app, preview) { if (preview) null else WeatherRepository.get(app) }
    val saved = if (repo == null) review?.state ?: WeatherState()
        else repo.state.collectAsStateWithLifecycle().value
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cooldown = repo?.retry ?: remember { WeatherRetry() }
    var error by remember(account, saved.place, review, cooldown) { mutableStateOf(review?.failure ?: cooldown.reason) }
    var sheet by remember(account, saved.signedIn, review) { mutableStateOf(review?.open == true) }
    var retry by remember { mutableIntStateOf(0) }
    val place = saved.place
    // A sleeping phone can wake after both an hour change and cache expiry. Recheck before
    // presenting the old forecast, without resetting the picker or its permission callback.
    var resumedAt by remember { mutableStateOf(Instant.now()) }
    if (active && repo != null && place != null) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumedAt = Instant.now() }
    }
    val forecast = saved.forecast?.takeIf { (review?.now ?: resumedAt) < it.showUntil }
    // The repository drops expired data. Only a foreground Today screen can fetch the next forecast.
    LaunchedEffect(lifecycle, active, repo, place, forecast, retry, account, cooldown) {
        if (!active || repo == null || place == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                // Ask again once this forecast is due, and keep it on screen while waiting.
                val fresh = forecast?.let { java.time.Duration.between(Instant.now(), it.expiresAt).toMillis() } ?: 0L
                if (fresh > 0) {
                    delay(fresh.coerceAtMost(60_000L))
                    continue
                }
                delay(cooldown.remaining(SystemClock.elapsedRealtime()))
                try {
                    error = null
                    repo.fetch(place)
                    cooldown.reset()
                    break
                } catch (e: WeatherException) {
                    error = e.reason
                    if (e.reason == WeatherFailure.SIGN_IN || e.reason == WeatherFailure.LOCATION) break
                    cooldown.failed(e.reason, SystemClock.elapsedRealtime())
                }
            }
        }
    }
    if (sheet && active) {
        key(account, saved.signedIn) {
            val now = review?.now ?: key(resumedAt) { rememberMinuteTicker() }
            WeatherSheet(saved, review, repo, now, home, error, {
                cooldown.reset()
                retry++
            }, { sheet = false })
        }
    }
    return WeatherControls(forecast.takeIf { active }, place?.label?.substringBefore(',')) {
        val current = if (forecast != null) {
            forecast.current(review?.now ?: key(resumedAt) { rememberMinuteTicker() })
        } else null
        val label = if (current != null) "${current.degrees(units)}, ${current.condition()}, ${place?.label.orEmpty()}"
            else if (place != null) "Weather for ${place.label}" else "Add weather"
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            ActivityStatusChip(Modifier.weight(1f, fill = false), compact = true)
            Spacer(Modifier.width(8.dp))
            // The same quiet chip as the status beside it.
            Row(
                Modifier.minimumInteractiveComponentSize().heightIn(min = 38.dp).clip(CircleShape)
                    .background(Palette.surface).hairline(CircleShape)
                    .clickable(role = Role.Button) { sheet = true }.pressSquish()
                    .padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                    .clearAndSetSemantics { contentDescription = label },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WeatherSymbol(current?.symbol ?: "partlycloudy_day", Modifier.size(24.dp))
                Text(current?.degrees(units) ?: "Weather", maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
            }
        }
    }
}
