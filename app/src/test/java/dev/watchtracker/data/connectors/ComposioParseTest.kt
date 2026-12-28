package dev.watchtracker.data.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** Payloads trimmed from real Composio v3.1 responses. */
class ComposioParseTest {
    private val stravaDetail = """
        {"name":"Strava","slug":"strava","type":"native","enabled":true,
         "composio_managed_auth_schemes":["OAUTH2"],"auth_guide_url":null,
         "meta":{"description":"Strava is a fitness platform","logo":"https://logos.composio.dev/api/strava",
           "categories":[{"name":"Fitness","slug":"fitness"}],"tools_count":36,"triggers_count":0,"version":"20260101_00"}}
    """.trimIndent()

    private val whoopDetail = """
        {"name":"Whoop","slug":"whoop","type":"native","composio_managed_auth_schemes":[],
         "meta":{"description":"Whoop","logo":"https://logos.composio.dev/api/whoop",
           "categories":[{"name":"Health & Fitness","slug":"health-&-fitness"}],"tools_count":0}}
    """.trimIndent()

    private val categoryList = """
        {"items":[
          {"name":"Exist","slug":"exist","composio_managed_auth_schemes":["OAUTH2"],"meta":{"description":"","logo":"x","categories":[{"name":"Fitness","slug":"fitness"}],"tools_count":12}},
          {"name":"Slack","slug":"slack","composio_managed_auth_schemes":["OAUTH2"],"meta":{"description":"","logo":"y","categories":[{"name":"Communication","slug":"communication"}],"tools_count":120}}
        ],"next_cursor":null,"total_pages":1,"current_page":1,"total_items":2}
    """.trimIndent()

    @Test
    fun `parses a toolkit detail object and a list`() {
        val strava = ComposioParse.toolkits(stravaDetail).single()
        assertEquals("strava", strava.slug)
        assertEquals("https://logos.composio.dev/api/strava", strava.logo)
        assertEquals(listOf("Fitness"), strava.categories)
        assertTrue(strava.composioManaged)
        assertEquals(36, strava.toolsCount)
        assertTrue(strava.ready)
        assertEquals(2, ComposioParse.toolkits(categoryList).size)
    }

    @Test
    fun `keeps health toolkits, ready ones first`() {
        val all = ComposioParse.toolkits(categoryList) + ComposioParse.toolkits(whoopDetail) + ComposioParse.toolkits(stravaDetail)
        val health = ComposioParse.healthToolkits(all)
        assertEquals(listOf("strava", "exist", "whoop"), health.map { it.slug })
        assertFalse(health.last().ready)
    }

    @Test
    fun `parses connected accounts and auth configs`() {
        val accounts = ComposioParse.accounts(
            """{"items":[{"id":"ca_1","toolkit":{"slug":"strava"},"status":"ACTIVE"},{"id":"ca_2","toolkit":{"slug":"fitbit"},"status":"INITIATED"}],"total_items":2}""",
        )
        assertTrue(accounts[0].active)
        assertTrue(accounts[1].pending)
        assertNull(ComposioParse.firstAuthConfigId("""{"items":[],"total_items":0}"""))
        assertEquals("ac_1", ComposioParse.firstAuthConfigId("""{"items":[{"id":"ac_1","status":"ENABLED","toolkit":{"slug":"strava"}}]}"""))
        assertEquals("ac_9", ComposioParse.createdAuthConfigId("""{"toolkit":{"slug":"strava"},"auth_config":{"id":"ac_9","is_composio_managed":true}}"""))
        assertEquals("https://x/y", ComposioParse.link("""{"redirect_url":"https://x/y","connected_account_id":"ca_3"}""").redirectUrl)
    }

    @Test
    fun `picks the athlete activities list among real Strava tools`() {
        val slugs = listOf(
            "STRAVA_ADD_ACTIVITY_LAPS", "STRAVA_CREATE_AN_ACTIVITY", "STRAVA_GET_ACTIVITY", "STRAVA_GET_ACTIVITY_STREAMS",
            "STRAVA_GET_ATHLETE_STATS", "STRAVA_LIST_ACTIVITY_COMMENTS", "STRAVA_LIST_ACTIVITY_LAPS", "STRAVA_LIST_ATHLETE_ACTIVITIES",
            "STRAVA_LIST_CLUB_ACTIVITIES", "STRAVA_LIST_STARRED_SEGMENTS", "STRAVA_STAR_SEGMENT", "STRAVA_UPLOAD_ACTIVITY",
        )
        val pick = ComposioParse.pickReadTool(slugs.map { ToolInfo(it, it, "") })
        assertEquals("STRAVA_LIST_ATHLETE_ACTIVITIES", pick?.slug)
        assertNull(ComposioParse.pickReadTool(listOf(ToolInfo("STRAVA_UPDATE_ATHLETE", "", ""))))
    }

    @Test
    fun `builds list arguments from the tool schema`() {
        val tool = ComposioParse.tools(
            """{"items":[{"slug":"STRAVA_LIST_ATHLETE_ACTIVITIES","name":"List","description":"",
               "input_parameters":{"type":"object","properties":{"page":{},"after":{},"before":{},"per_page":{}}}}]}""",
        ).single()
        val args = ComposioParse.listArguments(tool, 1_000_000_000)
        assertEquals(100, args.getInt("per_page"))
        assertEquals(1_000_000_000L - 60L * 86_400, args.getLong("after"))
        assertFalse(args.has("limit"))
    }

    @Test
    fun `execute returns data or throws the error`() {
        assertEquals("""{"a":1}""", ComposioParse.execute("""{"data":{"a":1},"successful":true,"error":null}"""))
        val e = runCatching { ComposioParse.execute("""{"data":{},"successful":false,"error":"Token expired"}""") }.exceptionOrNull()
        assertEquals("Token expired", e?.message)
        assertEquals("Bad key", ComposioParse.error("""{"error":{"message":"Bad key","code":401}}""", 401))
    }

    @Test
    fun `normalises Strava activities nested in tool data`() {
        val json = """
            {"details":[
              {"id":12345,"name":"Morning Run","sport_type":"Run","start_date":"2026-10-07T01:52:00Z",
               "elapsed_time":1980,"moving_time":1900,"distance":6012.4,"average_heartrate":152.3,"kilojoules":800.0},
              {"id":12346,"name":"Ride","type":"Ride","start_date":"2026-10-06T10:00:00Z","elapsed_time":3600,"distance":20000}
            ]}
        """.trimIndent()
        val list = ActivityNormalizer.normalize("strava", json, ZoneOffset.UTC)
        assertEquals(2, list.size)
        val run = list.first()
        assertEquals("12345", run.id)
        assertEquals(Instant.parse("2026-10-07T01:52:00Z"), run.start)
        assertEquals(33.0, run.durationMin, 0.01)
        assertEquals(6012.4, run.distanceM!!, 0.01)
        assertEquals(152, run.avgHr)
        assertEquals(191.2, run.kcal!!, 0.1)
        assertEquals("Run", run.type)
    }

    @Test
    fun `normalises Fitbit style activities and round trips the cache format`() {
        val json = """{"activities":[{"logId":9,"activityName":"Walk","startTime":"2026-10-05T07:30:00.000","duration":1800000,"distance":2.5,"distanceUnit":"Kilometer","calories":120,"averageHeartRate":98}]}"""
        val walk = ActivityNormalizer.normalize("fitbit", json, ZoneOffset.UTC).single()
        assertEquals(30.0, walk.durationMin, 0.01)
        assertEquals(2500.0, walk.distanceM!!, 0.01)
        assertEquals(98, walk.avgHr)
        assertEquals(walk, ExternalActivity.fromJson(walk.toJson()))
        assertTrue(ActivityNormalizer.normalize("x", "not json").isEmpty())
    }
}
