package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.hatch
import dev.watchtracker.ui.components.CardPill
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.LoadingRow
import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.watchtracker.UiState
import dev.watchtracker.data.weather.*
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private fun WeatherFailure.copyForDisplay() = when (this) {
    WeatherFailure.SIGN_IN -> "Sign in from Profile to use weather."
    WeatherFailure.PERMISSION -> "No location access. Try a city instead."
    WeatherFailure.LOCATION -> "Area unavailable. Try a city instead."
    WeatherFailure.SEARCH -> "City lookup failed. Try another name or nearby."
    WeatherFailure.NETWORK -> "Connection failed. Try again later."
    WeatherFailure.UNAVAILABLE -> "Forecast unavailable. Try again later."
    WeatherFailure.LIMITED -> "Request limit reached. We’ll retry later."
}

private enum class PlacePage { OVERVIEW, SEARCH }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeatherSheet(
    state: WeatherState, review: WeatherReview?, repo: WeatherRepository?, now: Instant, home: UiState,
    failure: WeatherFailure?, retry: () -> Unit, dismiss: () -> Unit,
) {
    val preview = repo == null
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(if (review?.search == true) PlacePage.SEARCH else PlacePage.OVERVIEW) }
    var choices by remember { mutableStateOf(review?.candidates.orEmpty()) }
    var term by remember { mutableStateOf(if (choices.isEmpty()) "" else "London") }
    var error by remember { mutableStateOf<WeatherFailure?>(null) }
    var busy by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var lookupJob by remember { mutableStateOf<Job?>(null) }
    // Keeping Home in composition does not mean the user is still in the foreground.
    // Cancel one-shot location and geocoder work on stop, without replaying it on resume.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { lookupJob?.cancel() }
    fun request(lookup: Boolean = false, task: suspend WeatherRepository.() -> Unit) {
        if (repo == null || busy || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        busy = true
        error = null
        val job = scope.launch {
            try { repo.task() }
            catch (e: WeatherException) { error = e.reason }
            finally { busy = false }
        }
        if (lookup) lookupJob = job
    }
    /** The page above the list already says who gets the area, so one tap is the whole choice. */
    fun use(place: WeatherPlace) = request {
        select(place)
        choices = emptyList()
        term = ""
        page = PlacePage.OVERVIEW
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) request(lookup = true) { select(nearby()); page = PlacePage.OVERVIEW } else error = WeatherFailure.PERMISSION
    }
    fun search() {
        if (term.isBlank() || busy) return
        keyboard?.hide()
        if (preview) {
            choices = review?.candidates.orEmpty()
            if (choices.isEmpty()) error = WeatherFailure.SEARCH
            return
        }
        choices = emptyList()
        val query = term.trim()
        request(lookup = true) {
            choices = search(query)
            if (choices.isEmpty()) error = WeatherFailure.SEARCH
        }
    }
    fun back() {
        when {
            !busy && page == PlacePage.SEARCH && state.place != null -> page = PlacePage.OVERVIEW
            else -> dismiss()
        }
        error = null
    }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val choosing = state.signedIn && (state.place == null || page == PlacePage.SEARCH)
        val forecast = state.forecast?.takeIf { now < it.showUntil }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (choosing && state.place != null) GlassIconButton(::back, Modifier.align(Alignment.CenterStart), enabled = !busy) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Palette.textPrimary)
                }
                Text(if (choosing && state.place != null) "Change city" else state.place?.title() ?: "Weather",
                    Modifier.padding(horizontal = 46.dp).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.signedIn) {
                    WeatherSymbol("partlycloudy_day", Modifier.size(84.dp))
                    WeatherCaption(WeatherFailure.SIGN_IN.copyForDisplay())
                } else if (choosing) {
                    TextField(
                        value = term, onValueChange = { term = it.take(80); choices = emptyList(); error = null },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                        placeholder = { Text("City or town") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search() }),
                        trailingIcon = {
                            IconButton(::search, enabled = term.isNotBlank() && !busy) {
                                Icon(Icons.Outlined.Search, "Search cities")
                            }
                        })
                    Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(22.dp))) {
                        PlaceRow(Icons.Outlined.MyLocation, "Use my location", "Checked once, never tracked", !busy) {
                            if (!preview) permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        choices.forEach { place ->
                            HorizontalDivider(Modifier.padding(start = 60.dp), color = Palette.divider)
                            PlaceRow(Icons.Outlined.Place, place.title(),
                                place.label.substringAfter(',', "").trim(), !busy) { if (!preview) use(place) }
                        }
                    }
                    WeatherCaption("Open Health shares the area you pick with MET Norway, rounded to about 10 km." +
                        if (home.ai.ready) " Atom can use the forecast on your phone." else "")
                } else if (state.place != null && forecast != null) {
                    WeatherOutlook(forecast, now, home, preview)
                } else {
                    WeatherSymbol("cloudy", Modifier.size(84.dp))
                    if (failure != null) {
                        WeatherCaption(failure.copyForDisplay())
                        if (failure != WeatherFailure.SIGN_IN && failure != WeatherFailure.LIMITED)
                            CardPill("Try again", { if (!preview && !busy) retry() })
                    } else LoadingRow("Updating forecast…")
                }
                if (busy) LoadingRow(if (choosing) "Looking…" else "Checking the weather…")
                error?.let { WeatherCaption(it.copyForDisplay()) }
                if (state.signedIn && !choosing) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ choices = emptyList(); term = ""; error = null; page = PlacePage.SEARCH }, enabled = !busy) {
                        Text("Change city", color = Palette.textPrimary)
                    }
                    TextButton({ request { clear(); dismiss() } }, enabled = !preview && !busy) {
                        Text("Turn off", color = Palette.textSecondary)
                    }
                }
            }
        }
    }
}

/** A fix from the phone has no city name, so it reads as the user's own area. */
private fun WeatherPlace.title() = label.substringBefore(',').let { if (it == "Saved area") "My area" else it }

@Composable
private fun PlaceRow(icon: ImageVector, title: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 58.dp).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        dev.watchtracker.ui.workout.GlyphTile(icon, Color(0xFF3E8BF7), 34.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
    }
}

@Composable
private fun WeatherCaption(label: String) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
        textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** Missing observations are gaps, never a reason to shift a later hour into the current slot. */
internal fun WeatherForecast.visibleHours(now: Instant): List<WeatherHour> {
    if (now >= showUntil) return emptyList()
    val start = now.truncatedTo(ChronoUnit.HOURS)
    return hours.dropWhile { it.at < start }.take(12)
}

internal class WeatherClock(private val now: ZonedDateTime, use24h: Boolean) {
    private val pattern = if (use24h) "HH:mm" else "h:mm a"
    private val time = DateTimeFormatter.ofPattern(pattern)
    private val dayTime = DateTimeFormatter.ofPattern("EEE $pattern")

    fun label(instant: Instant): String {
        val local = instant.atZone(now.zone)
        val label = if (local.toLocalDate() == now.toLocalDate()) time.format(local) else dayTime.format(local)
        // A repeated wall time during fall-back refers to two distinct forecast instants.
        val repeated = now.zone.rules.getValidOffsets(local.toLocalDateTime()).size > 1
        return if (repeated) "$label ${local.offset.id}" else label
    }
}

@Composable
private fun WeatherOutlook(
    data: WeatherForecast, now: Instant, home: UiState, preview: Boolean,
) {
    val units = home.profile.units
    val context = LocalContext.current
    val use24 = DateFormat.is24HourFormat(context)
    val zone = ZoneId.systemDefault()
    val local = now.atZone(zone)
    val clock = remember(local.toLocalDate(), zone, use24) { WeatherClock(local, use24) }
    val current = data.current(now)
    val hours = data.visibleHours(now)
    val temps = hours.map { it.temperatureC }
    // The sky as it is, the way a window shows it: the symbol, one big number and the day's range.
    if (current != null) {
        WeatherSymbol(current.symbol, Modifier.size(96.dp))
        Text(current.degrees(units).dropLast(1), Modifier.padding(start = 12.dp),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 68.sp, lineHeight = 70.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp), color = Palette.textPrimary)
        Text(current.condition(), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    } else {
        WeatherSymbol("cloudy", Modifier.size(84.dp))
        WeatherCaption(if (hours.isEmpty()) "No hours available" else "No forecast for this hour")
    }
    if (hours.isNotEmpty()) {
        HourStrip(hours, current, clock, units)
        val rain = hours.mapNotNull { it.precipitationMm }
        Row(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(22.dp)).padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val any = current ?: hours.first()
            listOf(
                "High" to any.copy(temperatureC = temps.max()).degrees(units).dropLast(1),
                "Low" to any.copy(temperatureC = temps.min()).degrees(units).dropLast(1),
                "Rain" to (if (rain.isEmpty()) "–" else any.copy(precipitationMm = rain.sum()).precipitation(units) ?: "–"),
                "Wind" to any.windSpeed(units),
            ).forEachIndexed { i, (label, value) ->
                if (i > 0) Box(Modifier.size(1.dp, 26.dp).background(Palette.divider))
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, maxLines = 1, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
            }
        }
    }
    if (current != null && home.ai.ready && rememberAtomFollowUps()) {
        val version by ActivityStatusStore.version.collectAsState()
        val active = remember(version, preview, local.toLocalDate()) {
            preview || ActivityStatusStore.schedule(context, local.toLocalDate()).status == ActivityStatus.ACTIVE
        }
        val snooze = rememberAtomSnooze(home.account?.sub, preview)
        // Use the same schedule, training focus, data consent and step-goal rules as Home.
        val advice = remember(home, local, active, use24, data, snooze.until) {
            if (active && now.epochSecond >= snooze.until)
                atomTodayPlan(home, local, ActivityStatus.ACTIVE, use24, data)?.weather
            else null
        }
        advice?.let { advice ->
            var why by remember(advice) { mutableStateOf(false) }
            val shape = RoundedCornerShape(18.dp)
            Column(Modifier.fillMaxWidth().cardSurface(shape)
                .clickable(role = Role.Button, onClickLabel = if (why) "Hide details" else "Why this suggestion") { why = !why }
                .padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(advice.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Icon(if (why) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        null, tint = Palette.textSecondary)
                }
                androidx.compose.animation.AnimatedVisibility(why) {
                    Text(advice.reason, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
        }
    }
    val zoneLabel = DateTimeFormatter.ofPattern("z").format(local)
    val uri = LocalUriHandler.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Next ${hours.size} hours · Issued ${clock.label(data.updatedAt)} $zoneLabel · Rounded",
            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Row {
            TextButton({ runCatching { uri.openUri("https://api.met.no/weatherapi/locationforecast/2.0/documentation") } }) {
                Text("MET Norway", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
            TextButton({ runCatching { uri.openUri("https://creativecommons.org/licenses/by/4.0/") } }) {
                Text("CC BY 4.0", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
        }
    }
}

/** Twelve hours side by side: the sky, a temperature line over a threaded fill, and rain as raised keys. */
@Composable
private fun HourStrip(hours: List<WeatherHour>, current: WeatherHour?, clock: WeatherClock, units: dev.watchtracker.domain.Units) {
    val measurer = rememberTextMeasurer()
    val figure = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
    val wet = hours.any { (it.precipitationMm ?: 0.0) > 0 }
    val warm = Color(0xFFFF9330)
    val blue = Color(0xFF3E8BF7)
    val cell = 62.dp
    Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(22.dp)).padding(vertical = 14.dp)) {
        Column(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
            Row {
                hours.forEach { hour ->
                    Column(Modifier.width(cell).semantics(mergeDescendants = true) {
                        contentDescription = "${hour.condition()}, ${hour.degrees(units)}" +
                            hour.precipitation(units)?.let { ", $it" }.orEmpty()
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val isNow = hour.at == current?.at
                        Text(if (isNow) "Now" else clock.label(hour.at), maxLines = 1,
                            color = if (isNow) Palette.textPrimary else Palette.textSecondary, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp))
                        WeatherSymbol(hour.symbol, Modifier.size(30.dp))
                    }
                }
            }
            Canvas(Modifier.width(cell * hours.size).height(if (wet) 116.dp else 88.dp)) {
                val step = cell.toPx()
                val top = 30.dp.toPx()
                val low = 74.dp.toPx()
                val min = hours.minOf { it.temperatureC }
                val span = (hours.maxOf { it.temperatureC } - min).coerceAtLeast(3.0)
                val spots = hours.mapIndexed { i, h -> Offset(step * (i + .5f), low - ((h.temperatureC - min) / span).toFloat() * (low - top)) }
                val line = Path().apply {
                    spots.forEachIndexed { i, p ->
                        if (i == 0) moveTo(p.x, p.y) else spots[i - 1].let { cubicTo(it.x + step / 2, it.y, p.x - step / 2, p.y, p.x, p.y) }
                    }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(spots.last().x, low + 10.dp.toPx())
                    lineTo(spots.first().x, low + 10.dp.toPx())
                    close()
                }
                clipPath(fill) {
                    drawPath(fill, warm.copy(alpha = if (Palette.isDark) .12f else .08f))
                    drawPath(hatch(0f, size.width, top, low + 10.dp.toPx(), 5.dp.toPx()), warm.copy(alpha = .26f), style = Stroke(.8.dp.toPx()))
                }
                translate(top = 2.dp.toPx()) { drawPath(line, Color.Black.copy(alpha = .08f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round)) }
                drawPath(line, warm, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
                hours.forEachIndexed { i, h ->
                    val text = measurer.measure(h.degrees(units).dropLast(1), figure)
                    drawText(text, topLeft = Offset(spots[i].x - text.size.width / 2, spots[i].y - text.size.height - 6.dp.toPx()))
                }
                if (wet) with(dev.watchtracker.ui.workout.KeyArt) {
                    // 4 mm in an hour is heavy rain, so that fills the slot.
                    val slotTop = low + 16.dp.toPx()
                    val tall = size.height - slotTop - 2.dp.toPx()
                    val wide = 14.dp.toPx()
                    hours.forEachIndexed { i, h ->
                        val x = step * (i + .5f) - wide / 2
                        slot(Offset(x, slotTop), Size(wide, tall), 5.dp.toPx())
                        val mm = h.precipitationMm ?: 0.0
                        if (mm > 0) (tall * (mm / 4).toFloat().coerceIn(.28f, 1f)).let { t ->
                            raised(blue, Offset(x, slotTop + tall - t), Size(wide, t), 5.dp.toPx())
                        }
                    }
                }
            }
        }
    }
}
