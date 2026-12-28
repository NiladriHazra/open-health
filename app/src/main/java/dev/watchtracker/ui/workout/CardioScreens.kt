package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.domain.HeartZones
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.description
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Rowing
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.workout.RouteStore
import dev.watchtracker.domain.workout.CardioFitness
import dev.watchtracker.domain.workout.CardioRecords
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioStats
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.domain.workout.RouteMath
import dev.watchtracker.domain.workout.RoutePoint
import dev.watchtracker.domain.workout.TrainingCalendar
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.LegendItem
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val rowDate = DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", Locale.US)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val StravaOrange = Color(0xFFFC4C02)

internal fun CardioType.icon(): ImageVector = when (this) {
    CardioType.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
    CardioType.WALK -> Icons.AutoMirrored.Filled.DirectionsWalk
    CardioType.HIKE -> Icons.Filled.Hiking
    CardioType.RIDE -> Icons.AutoMirrored.Filled.DirectionsBike
    CardioType.SWIM -> Icons.Filled.Pool
    CardioType.ROW -> Icons.Filled.Rowing
    CardioType.OTHER -> Icons.Filled.FitnessCenter
}

/** Cardio tab body: the week's distance, Strava, every route on a map, records, then each activity. */
internal fun LazyListScope.cardioTab(
    state: CardioState,
    days: List<DayMetrics>,
    stravaConnected: Boolean,
    stravaReady: Boolean,
    stravaName: String?,
    zoneScale: HeartZones,
    onOpen: (CardioSession) -> Unit,
    onGrant: () -> Unit,
    onConnectStrava: () -> Unit,
    onDisconnectStrava: () -> Unit,
) {
    if (state.missingPermissions.isNotEmpty()) {
        item(key = "perm") {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingIcon(Icons.Outlined.MonitorHeart, FitInk.cardio, size = 50.dp, progress = 0f)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Allow workout access", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text("Runs, rides and heart rate from your watch", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    PillButton("Allow", onGrant)
                }
            }
        }
    }
    item(key = "hero") { CardioHero(state.sessions, state.loaded) }
    if (state.sessions.isNotEmpty()) {
        item(key = "recent") { RecentCardio(state.sessions, onOpen) }
        item(key = "focus") { CardioOverview(state.sessions, days, zoneScale) }
    }

    val needConsent = state.sessions.count { it.routeNeedsConsent }
    if (needConsent > 0 && state.canAskAllRoutes && !state.allRoutes) {
        item(key = "routesAll") {
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingIcon(Icons.Outlined.Map, FitInk.cardio, size = 50.dp, progress = 0f)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("$needConsent ${if (needConsent == 1) "route" else "routes"} waiting", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text("Allow once to show every map", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    PillButton("Allow", onGrant)
                }
            }
        }
    }

    val withRoutes = state.sessions.filter { it.route.size >= 2 }
    if (withRoutes.isNotEmpty()) {
        item(key = "heat") {
            SoftCard {
                CardTitle("Where you move", "${withRoutes.size} ${if (withRoutes.size == 1) "route" else "routes"} from the last 90 days")
                Spacer(Modifier.height(12.dp))
                RouteMap(
                    withRoutes.take(60).map { MapRoute(it.route, it.type.theme().fill, width = 3.5f, alpha = 0.6f) },
                    Modifier.fillMaxWidth().height(240.dp),
                )
            }
        }
    }
    if (state.sessions.isNotEmpty()) {
        item(key = "records") { RecordsGrid(CardioStats.records(state.sessions), onOpen) }
    }
    when {
        state.loading && state.sessions.isEmpty() -> item(key = "loading") { ThinkingDots(Modifier.padding(16.dp), "Reading your workouts") }
        state.sessions.isEmpty() && state.loaded -> item(key = "empty") {
            SoftCard {
                EmptyCardRow(CardioType.RUN.icon(), FitInk.cardio, "No runs or rides yet", "Record on your watch or connect Strava", dev.watchtracker.R.drawable.art_workout)
            }
        }
    }
    item(key = "strava") { StravaCard(stravaConnected, stravaReady, stravaName, onConnectStrava, onDisconnectStrava) }
    state.error?.let { err -> item(key = "err") { Text(err, Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = Palette.critical, maxLines = 2) } }
}

@Composable
internal fun EmptyAtom(title: String, body: String, showAtom: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showAtom) Atom(size = 64.dp, color = AtomColor.PEACH, expression = AtomExpression.CURIOUS, motion = AtomMotion.LOOK_AROUND)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Distance this week on the gauge against your usual week, the days you moved and the totals. */
@Composable
private fun CardioHero(sessions: List<CardioSession>, loaded: Boolean) {
    val unit = distanceUnit()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekly = remember(sessions) { CardioFitness.weeklyKm(sessions, zone) }
    val thisWeek = sessions.filter { !it.start.atZone(zone).toLocalDate().isBefore(monday) }
    val km = weekly[monday] ?: 0.0
    val usual = (1..4).map { weekly[monday.minusWeeks(it.toLong())] ?: 0.0 }.average()
    val minutes = thisWeek.sumOf { it.duration.toMinutes() }
    val climb = thisWeek.sumOf { it.elevationGainM ?: RouteMath.elevationGain(it.route) }
    val weeks = (11 downTo 0).map { monday.minusWeeks(it.toLong()) }.map { it to (weekly[it] ?: 0.0) }
    WeekCard(
        CardioType.RUN.icon(), "Distance this week",
        if (unit.fromKm(km) >= 100) "%.0f".format(Locale.US, unit.fromKm(km)) else "%.1f".format(Locale.US, unit.fromKm(km)), unit.symbol,
        when {
            !loaded -> "Reading your workouts"
            sessions.isEmpty() -> "Nothing recorded yet"
            usual <= 0.05 -> "Nothing in the past 4 weeks"
            km >= usual -> "Past your usual ${unit.formatKm(usual, 1)}"
            else -> "Usually ${unit.formatKm(usual, 1)}"
        },
        usual > 0.05 && km >= usual, weeks, usual, FitInk.cardio, { unit.formatKm(it, 0) },
    ) {
        StatCell("Time", if (minutes >= 60) "${minutes / 60}h ${minutes % 60}" else "$minutes", if (minutes >= 60) "m" else "min")
        StatDivider()
        StatCell("Activities", "${thisWeek.size}")
        StatDivider()
        StatCell("Climb", "${climb.toInt()}", "m")
    }
}

/** The last three, with everything older one tap away. */
@Composable
private fun RecentCardio(sessions: List<CardioSession>, onOpen: (CardioSession) -> Unit) {
    val zone = ZoneId.systemDefault()
    val rows = remember(sessions, zone) { summaryRows(emptyList(), sessions, emptyList(), zone) }
    var all by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun open(row: SummaryRow) { sessions.firstOrNull { it.id == row.id }?.let(onOpen) }
    if (all) ActivitySummarySheet(rows, LocalDate.now(zone), { all = false }, { all = false; open(it) }, startAtList = true)
    SoftCard(padding = 0.dp) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 5.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "See all activities") { all = true }.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("See all ${rows.size}", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Spacer(Modifier.width(6.dp))
                dev.watchtracker.ui.components.CardArrow()
            }
            rows.take(3).forEachIndexed { i, row ->
                if (i > 0) RowDivider()
                ActivityLine(row, rowDate.format(row.at)) { open(row) }
            }
        }
    }
}

@Composable
private fun StravaCard(connected: Boolean, ready: Boolean, name: String?, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(StravaOrange), contentAlignment = Alignment.Center) {
                // Strava's chevrons, drawn simply rather than as a logo.
                Canvas(Modifier.size(26.dp)) {
                    val w = size.width; val h = size.height
                    val big = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.42f, h * 0.08f); lineTo(w * 0.72f, h * 0.66f); lineTo(w * 0.56f, h * 0.66f); lineTo(w * 0.42f, h * 0.38f); lineTo(w * 0.28f, h * 0.66f); lineTo(w * 0.12f, h * 0.66f); close() }
                    val small = androidx.compose.ui.graphics.Path().apply { moveTo(w * 0.72f, h * 0.66f); lineTo(w * 0.80f, h * 0.82f); lineTo(w * 0.88f, h * 0.66f); lineTo(w * 0.98f, h * 0.66f); lineTo(w * 0.80f, h * 0.98f); lineTo(w * 0.62f, h * 0.66f); close() }
                    drawPath(big, Color.White)
                    drawPath(small, Color.White.copy(alpha = 0.7f))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Strava", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(
                    if (connected) "Syncing${name?.let { " for $it" } ?: ""}, duplicates merged" else "Runs and rides with maps",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (connected) {
                PillButton("Disconnect", onDisconnect, primary = false)
            } else {
                Text(
                    "Connect",
                    Modifier.clip(RoundedCornerShape(50)).background(StravaOrange)
                        .clickable(enabled = ready, role = Role.Button, onClick = onConnect).pressSquish()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                )
            }
        }
    }
}

/** The 90-day bests as four ringed tiles. */
@Composable
private fun RecordsGrid(records: CardioRecords, onOpen: (CardioSession) -> Unit) {
    val unit = distanceUnit()
    data class Tile(val icon: ImageVector, val color: Color, val value: String, val unit: String, val label: String, val session: CardioSession?)
    val tiles = listOfNotNull(
        Tile(Icons.Outlined.Straighten, FitInk.cardio, "%.0f".format(Locale.US, unit.fromKm(records.totalDistanceKm)), unit.symbol, "Total, 90 days", null),
        records.longest?.let { s -> Tile(s.type.icon(), s.type.mark().color, "%.1f".format(Locale.US, unit.fromKm(s.totalDistanceM / 1000)), unit.symbol, "Longest, ${shortDate.format(s.start.atZone(ZoneId.systemDefault()))}", s) },
        records.fastestKmPace?.let { (s, pace) -> Tile(Icons.Outlined.Speed, FitInk.strength, paceText(unit.pace(pace)), "/${unit.symbol}", "Fastest 1 km split", s) },
        records.mostClimb?.let { s -> Tile(Icons.Outlined.Terrain, FitInk.good, "${(s.elevationGainM ?: RouteMath.elevationGain(s.route)).toInt()}", "m", "Most climbing", s) },
    )
    SoftCard {
        Text("Best of 90 days", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        tiles.chunked(2).forEach { row ->
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    Row(Modifier.weight(1f).then(t.session?.let { s -> Modifier.clickable(role = Role.Button) { onOpen(s) } } ?: Modifier), verticalAlignment = Alignment.CenterVertically) {
                        GlyphTile(t.icon, t.color)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Row {
                                Text(t.value, Modifier.alignByBaseline(), style = headingStyle(20.sp), color = Palette.textPrimary, maxLines = 1)
                                Text(" ${t.unit}", Modifier.alignByBaseline(), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
                            }
                            Text(t.label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A route's outline on a quiet map-like tile: faint street grid, the line, its start. */
@Composable
private fun MapSketch(route: List<RoutePoint>, color: Color, modifier: Modifier) {
    val grid = Palette.ink.copy(alpha = 0.05f)
    Box(modifier.background(color.copy(alpha = 0.08f))) {
        Canvas(Modifier.matchParentSize()) {
            val step = 11.dp.toPx()
            var x = step / 2
            while (x < size.width) { drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f); x += step }
            var y = step / 2
            while (y < size.height) { drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f); y += step }
        }
        RouteThumbnail(route, color, Modifier.matchParentSize())
    }
}

/** No route: the activity's icon on a soft gradient in its colour. */
@Composable
private fun ActivityArt(type: CardioType, modifier: Modifier) {
    val c = type.mark().color
    Box(
        modifier.background(c.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(type.icon(), null, Modifier.size(30.dp), tint = FitInk.deep(c))
    }
}

@Composable
internal fun CardioRow(s: CardioSession, zoneScale: HeartZones, onClick: () -> Unit) {
    val unit = distanceUnit()
    val theme = s.type.theme()
    SoftCard(onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tile = Modifier.size(78.dp).clip(RoundedCornerShape(18.dp))
            if (s.route.size >= 2) MapSketch(s.route, theme.fill, tile) else ActivityArt(s.type, tile)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (s.source == CardioSource.STRAVA) {
                        Spacer(Modifier.width(6.dp))
                        Text("Strava", style = MaterialTheme.typography.labelSmall, color = StravaOrange)
                    }
                }
                Text(rowDate.format(s.start.atZone(ZoneId.systemDefault())), style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    if (s.totalDistanceM > 50) {
                        Text("%.2f".format(Locale.US, unit.fromKm(s.totalDistanceM / 1000)), style = headingStyle(20.sp), color = Palette.textPrimary)
                        Text(" ${unit.symbol}", Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        listOfNotNull(
                            clock(s.duration),
                            s.paceSecPerKm?.takeIf { s.type.usesPace }?.let { "${paceText(unit.pace(it))} /${unit.symbol}" },
                            s.avgHr?.let { "$it bpm" },
                        ).joinToString(" · "),
                        Modifier.padding(bottom = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (s.routeNeedsConsent) {
                    Text("Route recorded, tap to show", style = MaterialTheme.typography.labelSmall, color = Palette.accent, maxLines = 1)
                } else if (s.heartRate.size >= 2 && zoneScale.maximum > 0) {
                    Spacer(Modifier.height(6.dp))
                    MiniZones(remember(s.heartRate, s.end, zoneScale) {
                        CardioFitness.timeInZones(s.heartRate, zoneScale, s.end)
                    })
                }
            }
        }
    }
}

/** A thin stacked strip of time in zones for list rows. */
@Composable
private fun MiniZones(seconds: DoubleArray) {
    val total = seconds.sum().takeIf { it > 0 } ?: return
    Row(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Palette.track), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        seconds.forEachIndexed { i, s -> if (s > 0) Box(Modifier.weight((s / total).toFloat()).height(5.dp).background(zoneColors[i])) }
    }
}

/** One run or ride: zone-coloured map, the headline numbers, zones, heart rate, pace, splits and climb. */
@Composable
internal fun CardioDetail(
    session: CardioSession,
    zoneScale: HeartZones,
    onBack: () -> Unit,
    onLoadDetail: (CardioSession) -> Unit,
    onRequestRoute: (CardioSession) -> Unit,
) {
    val unit = distanceUnit()
    BackHandler(onBack = onBack)
    LaunchedEffect(session.id) { if (session.source == CardioSource.STRAVA && (session.heartRate.isEmpty() || !session.routeTimed)) onLoadDetail(session) }
    val context = LocalContext.current
    val store = remember { RouteStore(context) }
    // A route allowed before stays on the phone; one allowed here now is kept for next time.
    var stored by remember(session.id) { mutableStateOf<List<RoutePoint>?>(null) }
    var asked by remember(session.id) { mutableStateOf(false) }
    LaunchedEffect(session.id, session.routeNeedsConsent) {
        if (session.route.size < 2 && session.routeNeedsConsent) stored = withContext(Dispatchers.IO) { store.get(session.id) }
    }
    LaunchedEffect(session.route) {
        if (asked && session.route.size >= 2) withContext(Dispatchers.IO) { store.put(session.id, session.route) }
    }
    val route = session.route.takeIf { it.size >= 2 } ?: stored.orEmpty()
    val theme = session.type.theme()
    val timed = session.routeTimed && session.route.size >= 2
    val splits = remember(route, session.heartRate, timed, unit) { if (timed) RouteMath.splits(route, session.heartRate, unit.metres) else emptyList() }
    val profile = remember(route) { RouteMath.elevationProfile(route) }
    val mapRoutes = remember(route, session.heartRate, zoneScale) { sessionRoutes(route, session.heartRate, zoneScale, theme.fill) }
    val zones = remember(session.heartRate, session.end, zoneScale) { CardioFitness.timeInZones(session.heartRate, zoneScale, session.end) }
    val hrCurve = remember(session.heartRate) { CardioFitness.hrCurve(session.heartRate, session.start) }
    val pace = remember(route, timed) { if (timed && session.type.usesPace) CardioFitness.paceCurve(route) else emptyList() }
    val gain = session.elevationGainM ?: RouteMath.elevationGain(route).takeIf { it > 0 }

    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "head") {
                ScreenHeader(session.title, onBack, "${rowDate.format(session.start.atZone(ZoneId.systemDefault()))} · ${session.source.label}",
                    action = { WorkoutShare(session.shareCard(unit)) })
            }
            item(key = "map") {
                when {
                    route.size >= 2 -> Column {
                        RouteMap(mapRoutes, Modifier.fillMaxWidth().height(320.dp))
                        if (session.heartRate.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                zoneColors.forEachIndexed { i, c -> LegendItem(c, "Z${i + 1}") }
                            }
                        }
                    }
                    session.routeNeedsConsent -> SoftCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RingIcon(Icons.Outlined.Map, theme.fill, size = 50.dp, progress = 0f)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Route recorded", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text("Allow once, then it stays on this phone", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            PillButton("Show", { asked = true; onRequestRoute(session) })
                        }
                    }
                    else -> Unit
                }
            }
            item(key = "stats") { DetailStats(session, gain, theme.fill) }
            if (zones.sum() > 60) {
                item(key = "zones") {
                    SoftCard {
                        CardTitle("Heart rate zones", zoneScale.description)
                        Spacer(Modifier.height(14.dp))
                        ZoneRows(zones, scale = zoneScale)
                    }
                }
            }
            if (hrCurve.size >= 3) {
                item(key = "hr") {
                    SoftCard {
                        CardTitle("Heart rate", "Average ${session.avgHr ?: "-"} bpm, peak ${session.maxHr ?: "-"} bpm")
                        Spacer(Modifier.height(12.dp))
                        LineChart(
                            hrCurve.map { it.first to it.second.toDouble() },
                            Palette.critical,
                            xLabel = { "${it.toInt()} min" },
                            yLabel = { "${it.toInt()}" },
                            dots = false,
                            average = false,
                            zoneColor = { bpm -> zoneScale.index(bpm.toInt())?.let { zoneColors[it] } ?: Palette.textMuted },
                        )
                    }
                }
            }
            if (pace.size >= 3) {
                item(key = "pace") {
                    SoftCard {
                        CardTitle("Pace", "Faster is higher")
                        Spacer(Modifier.height(12.dp))
                        LineChart(pace, theme.fill, xLabel = { unit.formatKm(it, 1) }, yLabel = { paceText(unit.pace(it)) }, invert = true, dots = false)
                    }
                }
            }
            if (splits.isNotEmpty()) {
                item(key = "splits") {
                    SoftCard {
                        CardTitle("Splits", if (session.type.usesPace) "Pace and heart rate per ${unit.symbol}" else "Speed and heart rate per ${unit.symbol}")
                        Spacer(Modifier.height(12.dp))
                        SplitBars(splits, theme.fill, session.type.usesPace)
                    }
                }
            }
            if (profile.size >= 2) {
                item(key = "elev") {
                    SoftCard {
                        CardTitle("Elevation", gain?.let { "${it.toInt()} m climbed" })
                        Spacer(Modifier.height(12.dp))
                        ElevationProfile(profile, FitInk.good)
                    }
                }
            }
        }
        StatusBarScrim()
    }
}

/** The headline: distance big beside the activity's ring, then the rest as labelled numbers. */
@Composable
private fun DetailStats(session: CardioSession, gain: Double?, color: Color) {
    val unit = distanceUnit()
    val hasDistance = session.totalDistanceM > 50
    val hours = session.duration.seconds / 3600.0
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingIcon(session.type.icon(), color, size = 62.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(if (hasDistance) "%.2f".format(Locale.US, unit.fromKm(session.totalDistanceM / 1000)) else clock(session.duration), style = headingStyle(40.sp, -1f), color = Palette.textPrimary)
                    if (hasDistance) Text(" ${unit.symbol}", Modifier.padding(bottom = 7.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                }
                Text(if (session.title != session.type.label) session.type.label else if (hasDistance) "Distance" else "Duration",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatCell("Time", clock(session.duration))
            StatDivider()
            when {
                !hasDistance -> StatCell("Pace", "-")
                session.type.usesPace -> StatCell("Avg pace", paceText(unit.pace(session.paceSecPerKm ?: 0.0)), "/${unit.symbol}")
                else -> StatCell("Avg speed", "%.1f".format(Locale.US, unit.fromKm(session.totalDistanceM / 1000) / hours.coerceAtLeast(1e-6)), "${unit.symbol}/h")
            }
            StatDivider()
            StatCell("Avg HR", session.avgHr?.toString() ?: "-", if (session.avgHr != null) "bpm" else null)
        }
        // Only what this activity recorded.
        val more = listOfNotNull(
            gain?.let { Triple("Climb", "${it.toInt()}", "m") },
            session.maxHr?.let { Triple("Max HR", "$it", "bpm") },
            session.calories?.let { Triple("Energy", "${it.toInt()}", "kcal") },
        )
        if (more.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                more.forEachIndexed { i, (label, value, unit) ->
                    if (i > 0) StatDivider()
                    StatCell(label, value, unit)
                }
            }
        }
    }
}

@Composable
internal fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .cardSurface(shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
    }
}

/** Training days shared by the hero and progress screens. */
internal fun trainingDays(strength: List<dev.watchtracker.domain.workout.StrengthSession>, cardio: List<CardioSession>): Map<LocalDate, TrainingCalendar.Day> =
    TrainingCalendar.days(strength, cardio, ZoneId.systemDefault())
