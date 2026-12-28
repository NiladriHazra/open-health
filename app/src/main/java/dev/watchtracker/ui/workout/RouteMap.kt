package dev.watchtracker.ui.workout

import dev.watchtracker.domain.HeartZones
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.watchtracker.BuildConfig
import dev.watchtracker.domain.workout.HrPoint
import dev.watchtracker.domain.workout.RoutePoint
import dev.watchtracker.ui.theme.Palette
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import java.io.File
import kotlin.math.cos

/** One line on the map, drawn in [color] at [alpha]. */
data class MapRoute(val points: List<RoutePoint>, val color: Color, val width: Float = 5f, val alpha: Float = 1f)

private var configured = false

/** osmdroid needs a user agent and a cache dir before the first map is created. */
private fun ensureConfigured(context: Context) {
    if (configured) return
    val config = Configuration.getInstance()
    config.load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
    config.userAgentValue = "OpenHealth/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})"
    val base = File(context.cacheDir, "osmdroid")
    config.osmdroidBasePath = base
    config.osmdroidTileCache = File(base, "tiles")
    configured = true
}

/** Inverts and desaturates OSM's light tiles into a calm dark map. */
private val darkTiles: ColorMatrixColorFilter by lazy {
    val invert = ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
    val desat = ColorMatrix().apply { setSaturation(0.12f) }
    val dim = ColorMatrix(floatArrayOf(0.82f, 0f, 0f, 0f, 4f, 0f, 0.84f, 0f, 0f, 6f, 0f, 0f, 0.9f, 0f, 10f, 0f, 0f, 0f, 1f, 0f))
    invert.postConcat(desat)
    invert.postConcat(dim)
    ColorMatrixColorFilter(invert)
}

/** Softens OSM's light tiles so routes stand out. */
private val lightTiles: ColorMatrixColorFilter by lazy {
    ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.35f) })
}

/** Start and finish dots drawn above the route. */
private class EndpointsOverlay(private val start: GeoPoint, private val end: GeoPoint) : Overlay() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = android.graphics.Color.WHITE }

    override fun draw(canvas: android.graphics.Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val p = android.graphics.Point()
        listOf(start to 0xFF34A27C.toInt(), end to 0xFFC4553F.toInt()).forEach { (g, c) ->
            mapView.projection.toPixels(g, p)
            fill.color = c
            canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 11f, fill)
            canvas.drawCircle(p.x.toFloat(), p.y.toFloat(), 11f, ring)
        }
    }
}

/** Splits a route into runs of the same heart-rate zone, so each run can get its own colour. */
internal fun zoneSegments(route: List<RoutePoint>, hr: List<HrPoint>, zoneScale: HeartZones): List<Pair<Int?, List<RoutePoint>>> {
    if (hr.isEmpty()) return listOf(null to route)
    val sortedHr = hr.sortedBy { it.time }
    var j = 0
    fun zoneAt(p: RoutePoint): Int? {
        while (j + 1 < sortedHr.size && sortedHr[j + 1].time <= p.time) j++
        val sample = sortedHr[j]
        if (kotlin.math.abs(java.time.Duration.between(sample.time, p.time).seconds) > 120) return null
        return zoneScale.index(sample.bpm)
    }
    val out = mutableListOf<Pair<Int?, MutableList<RoutePoint>>>()
    route.forEach { p ->
        val z = zoneAt(p)
        if (out.isEmpty() || out.last().first != z) {
            out.lastOrNull()?.second?.lastOrNull()?.let { prev -> out += z to mutableListOf(prev) } ?: run { out += z to mutableListOf() }
        }
        out.last().second += p
    }
    return out
}

/** Zone colours from cool to hot, readable on both map styles. */
internal val zoneColors = dev.watchtracker.ui.components.HrZoneColors

/**
 * Interactive OpenStreetMap view showing one or more routes, styled for the current theme.
 * Pinch and pan work inside scrolling lists.
 */
@Composable
fun RouteMap(routes: List<MapRoute>, modifier: Modifier = Modifier, interactive: Boolean = true) {
    val context = LocalContext.current
    val dark = Palette.isDark
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val map = remember {
        ensureConfigured(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            // Let the map own gestures instead of the parent list.
            setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_DOWN || e.action == MotionEvent.ACTION_MOVE) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        map.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            map.onPause()
            map.onDetach()
        }
    }
    Box(modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(Palette.surfaceHigh)) {
        AndroidView(
            factory = { map },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                view.setMultiTouchControls(interactive)
                view.overlayManager.tilesOverlay.setColorFilter(if (dark) darkTiles else lightTiles)
                view.overlays.clear()
                val all = mutableListOf<GeoPoint>()
                routes.forEach { r ->
                    val pts = r.points.map { GeoPoint(it.lat, it.lon) }
                    if (pts.size < 2) return@forEach
                    all += pts
                    view.overlays += Polyline(view).apply {
                        setPoints(pts)
                        outlinePaint.color = r.color.copy(alpha = r.alpha).toArgb()
                        outlinePaint.strokeWidth = r.width * view.resources.displayMetrics.density
                        outlinePaint.strokeCap = Paint.Cap.ROUND
                        outlinePaint.strokeJoin = Paint.Join.ROUND
                        isGeodesic = false
                        infoWindow = null
                    }
                }
                if (routes.size == 1 && routes[0].points.size >= 2) {
                    val pts = routes[0].points
                    view.overlays += EndpointsOverlay(GeoPoint(pts.first().lat, pts.first().lon), GeoPoint(pts.last().lat, pts.last().lon))
                }
                if (all.size >= 2) {
                    val box = BoundingBox.fromGeoPointsSafe(all)
                    val pad = (36 * view.resources.displayMetrics.density).toInt()
                    if (view.width > 0) view.zoomToBoundingBox(box, false, pad) else view.addOnFirstLayoutListener { _, _, _, _, _ -> view.zoomToBoundingBox(box, false, pad) }
                }
                view.invalidate()
            },
        )
    }
}

/** Builds map lines for one session: zone-coloured when heart rate is available. */
fun sessionRoutes(route: List<RoutePoint>, hr: List<HrPoint>, zoneScale: HeartZones, fallback: Color): List<MapRoute> =
    zoneSegments(route, hr, zoneScale).filter { it.second.size >= 2 }.map { (zone, pts) ->
        MapRoute(pts, zone?.let { zoneColors[it] } ?: fallback, width = 5f)
    }

/** Lightweight route sketch for list rows: no tiles, just the shape. */
@Composable
fun RouteThumbnail(route: List<RoutePoint>, color: Color, modifier: Modifier = Modifier) {
    val shape = remember(route) {
        if (route.size < 2) return@remember emptyList<Pair<Float, Float>>()
        val step = (route.size / 120).coerceAtLeast(1)
        val pts = route.filterIndexed { i, _ -> i % step == 0 || i == route.lastIndex }
        val midLat = Math.toRadians(pts.map { it.lat }.average())
        val xs = pts.map { it.lon * cos(midLat) }
        val ys = pts.map { -it.lat }
        val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
        val span = maxOf(maxX - minX, maxY - minY).takeIf { it > 0 } ?: 1.0
        xs.indices.map { i -> (((xs[i] - minX) / span) + (1 - (maxX - minX) / span) / 2).toFloat() to (((ys[i] - minY) / span) + (1 - (maxY - minY) / span) / 2).toFloat() }
    }
    Canvas(modifier) {
        if (shape.size < 2) return@Canvas
        val inset = 6.dp.toPx()
        val w = size.minDimension - inset * 2
        val ox = (size.width - w) / 2
        val oy = (size.height - w) / 2
        val path = Path().apply {
            shape.forEachIndexed { i, (x, y) ->
                val px = ox + x * w
                val py = oy + y * w
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
        }
        drawPath(path, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val (sx, sy) = shape.first()
        drawCircle(Palette.background, 3.2.dp.toPx(), Offset(ox + sx * w, oy + sy * w))
        drawCircle(color, 2.dp.toPx(), Offset(ox + sx * w, oy + sy * w))
    }
}
