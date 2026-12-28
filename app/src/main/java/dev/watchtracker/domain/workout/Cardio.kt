package dev.watchtracker.domain.workout

import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class CardioSource(val label: String) { HEALTH_CONNECT("Watch"), STRAVA("Strava") }

enum class CardioType(val label: String) {
    RUN("Run"), WALK("Walk"), HIKE("Hike"), RIDE("Ride"), SWIM("Swim"), ROW("Row"), OTHER("Workout");

    /** Whether pace (min/km) reads better than speed (km/h). */
    val usesPace: Boolean get() = this == RUN || this == WALK || this == HIKE
}

data class RoutePoint(val time: Instant, val lat: Double, val lon: Double, val altitudeM: Double?)

data class HrPoint(val time: Instant, val bpm: Int)

data class CardioSession(
    /** Source-qualified id, e.g. "hc:abc" or "strava:123". */
    val id: String,
    val source: CardioSource,
    val type: CardioType,
    val title: String,
    val start: Instant,
    val end: Instant,
    /** Recorded distance, or null to derive it from the route. */
    val distanceM: Double?,
    val elevationGainM: Double?,
    val route: List<RoutePoint>,
    val heartRate: List<HrPoint>,
    val calories: Double? = null,
    /** Route exists but the user hasn't granted access to it yet (Health Connect consent). */
    val routeNeedsConsent: Boolean = false,
    /** Average heart rate from the source's summary, for records without the samples. */
    val summaryAvgHr: Int? = null,
    /**
     * Whether route points carry real timestamps. Strava's summary line is spread evenly over the
     * activity, fine for a map but not for pace; full streams replace it when the activity opens.
     */
    val routeTimed: Boolean = true,
) {
    val duration: Duration get() = Duration.between(start, end)
    val totalDistanceM: Double get() = distanceM ?: RouteMath.distance(route)
    val avgHr: Int? get() = heartRate.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.toInt() ?: summaryAvgHr
    val maxHr: Int? get() = heartRate.maxOfOrNull { it.bpm }

    /** Average pace in seconds per km, when there's distance. */
    val paceSecPerKm: Double? get() = totalDistanceM.takeIf { it > 50 }?.let { duration.seconds / (it / 1000.0) }

    /** How much detail this record carries; used to pick the better of two duplicates. */
    val richness: Int get() = route.size * 2 + heartRate.size + (if (distanceM != null) 50 else 0) + (if (elevationGainM != null) 10 else 0)
}

data class Split(val index: Int, val distanceM: Double, val seconds: Double, val avgHr: Int?, val elevationDeltaM: Double)

object RouteMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun haversine(a: RoutePoint, b: RoutePoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun distance(route: List<RoutePoint>): Double = route.zipWithNext().sumOf { (a, b) -> haversine(a, b) }

    /** Cumulative distance at each point. */
    fun cumulative(route: List<RoutePoint>): DoubleArray {
        val out = DoubleArray(route.size)
        for (i in 1 until route.size) out[i] = out[i - 1] + haversine(route[i - 1], route[i])
        return out
    }

    /** Elevation gain with a small dead band so GPS jitter doesn't add phantom climbing. */
    fun elevationGain(route: List<RoutePoint>, thresholdM: Double = 2.0): Double {
        val alts = route.mapNotNull { it.altitudeM }
        if (alts.size < 2) return 0.0
        var gain = 0.0
        var ref = alts.first()
        for (a in alts.drop(1)) {
            if (a - ref >= thresholdM) {
                gain += a - ref
                ref = a
            } else if (ref - a >= thresholdM) {
                ref = a
            }
        }
        return gain
    }

    /** Per-kilometre splits (last partial split included when over 100 m). */
    fun splits(route: List<RoutePoint>, heartRate: List<HrPoint>, splitM: Double = 1000.0): List<Split> {
        if (route.size < 2) return emptyList()
        val cum = cumulative(route)
        val out = mutableListOf<Split>()
        var startIdx = 0
        var target = splitM
        for (i in 1 until route.size) {
            val last = i == route.lastIndex
            if (cum[i] >= target || (last && cum[i] - cum[startIdx] > 100)) {
                val a = route[startIdx]
                val b = route[i]
                val hr = heartRate.filter { it.time >= a.time && it.time <= b.time }.map { it.bpm }
                out += Split(
                    index = out.size + 1,
                    distanceM = cum[i] - cum[startIdx],
                    seconds = Duration.between(a.time, b.time).toMillis() / 1000.0,
                    avgHr = hr.takeIf { it.isNotEmpty() }?.average()?.toInt(),
                    elevationDeltaM = (b.altitudeM ?: 0.0) - (a.altitudeM ?: 0.0),
                )
                startIdx = i
                target += splitM
            }
        }
        return out
    }

    /** Altitude against cumulative distance in km, downsampled for drawing. */
    fun elevationProfile(route: List<RoutePoint>, maxPoints: Int = 160): List<Pair<Double, Double>> {
        if (route.none { it.altitudeM != null }) return emptyList()
        val cum = cumulative(route)
        val step = (route.size / maxPoints).coerceAtLeast(1)
        return route.indices.filter { it % step == 0 || it == route.lastIndex }
            .mapNotNull { i -> route[i].altitudeM?.let { cum[i] / 1000.0 to it } }
    }
}

/** Decodes Google's encoded polyline format (used by Strava's summary_polyline). */
object Polyline {
    fun decode(encoded: String): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var result = 0
            var shift = 0
            var b: Int
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < encoded.length)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            result = 0
            shift = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < encoded.length)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            out += lat / 1e5 to lng / 1e5
        }
        return out
    }
}

/** Merges watch and Strava activities without double counting. */
object CardioMerge {
    private val WINDOW: Duration = Duration.ofMinutes(3)

    /**
     * Two sessions starting within 3 minutes of each other are the same workout; the richer one
     * (route, heart rate, distance) is kept. Result is newest first.
     */
    fun dedupe(sessions: List<CardioSession>): List<CardioSession> {
        val kept = mutableListOf<CardioSession>()
        for (s in sessions.sortedByDescending { it.richness }) {
            val clash = kept.indexOfFirst { abs(Duration.between(it.start, s.start).seconds) <= WINDOW.seconds }
            if (clash < 0) kept += s
        }
        return kept.sortedByDescending { it.start }
    }
}

data class CardioRecords(
    val longest: CardioSession?,
    val fastestKmPace: Pair<CardioSession, Double>?,
    val mostClimb: CardioSession?,
    val totalDistanceKm: Double,
)

object CardioStats {
    fun records(sessions: List<CardioSession>, type: CardioType? = null): CardioRecords {
        val list = if (type == null) sessions else sessions.filter { it.type == type }
        val fastest = list.filter { it.type.usesPace }.flatMap { s ->
            RouteMath.splits(s.route, emptyList()).filter { it.distanceM >= 950 }.map { s to it.seconds / (it.distanceM / 1000.0) }
        }.minByOrNull { it.second }
        return CardioRecords(
            longest = list.maxByOrNull { it.totalDistanceM },
            fastestKmPace = fastest,
            mostClimb = list.maxByOrNull { it.elevationGainM ?: RouteMath.elevationGain(it.route) }?.takeIf { (it.elevationGainM ?: RouteMath.elevationGain(it.route)) > 0 },
            totalDistanceKm = list.sumOf { it.totalDistanceM } / 1000.0,
        )
    }

    fun formatPace(secPerKm: Double): String {
        val s = secPerKm.toInt()
        return "%d:%02d /km".format(java.util.Locale.US, s / 60, s % 60)
    }
}
