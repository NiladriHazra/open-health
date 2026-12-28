package dev.watchtracker.data.workout

import dev.watchtracker.domain.workout.RoutePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant

class RouteStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `an allowed route survives a fresh store`() {
        val file = File(tmp.root, "routes.json")
        val t = Instant.parse("2026-10-01T07:00:00Z")
        val route = listOf(RoutePoint(t, 51.5, -0.12, 12.0), RoutePoint(t.plusSeconds(5), 51.5001, -0.1201, null))
        RouteStore(file).put("hc:abc", route)
        val back = RouteStore(file).get("hc:abc")!!
        assertEquals(2, back.size)
        assertEquals(51.5001, back[1].lat, 1e-6)
        assertEquals(12.0, back[0].altitudeM!!, 1e-6)
        assertNull(back[1].altitudeM)
        assertNull(RouteStore(file).get("hc:other"))
    }

    @Test
    fun `strava map lines are read from an activity list`() {
        // "_p~iF~ps|U_ulLnnqC_mqNvxq`@" is Google's sample line: three points.
        val json = """{"data":{"activities":[{"id":42,"start_date":"2026-10-01T07:00:00Z","elapsed_time":600,"map":{"summary_polyline":"_p~iF~ps|U_ulLnnqC_mqNvxq`@"}},{"id":43,"start_date":"2026-10-02T07:00:00Z","map":{"summary_polyline":""}}]}}"""
        val routes = StravaRoutes.parse(json)
        assertEquals(setOf("strava:42"), routes.keys)
        val r = routes.getValue("strava:42")
        assertEquals(3, r.size)
        assertEquals(38.5, r[0].lat, 1e-6)
        assertEquals(Instant.parse("2026-10-01T07:10:00Z"), r.last().time)
    }
}
