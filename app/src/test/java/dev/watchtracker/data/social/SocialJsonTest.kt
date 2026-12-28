package dev.watchtracker.data.social

import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.ChallengePhase
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The social function's overview, in the shape it returns (captured from a live run), parses fully. */
class SocialJsonTest {
    private val sample = """
    {"signedIn":true,
     "me":{"userId":"u1","username":"ava.test","name":"Ava","color":"MINT","paused":false,"discoverEmail":true,"phoneSet":false,"defaults":["recovery","sleep","activity","streaks"]},
     "friends":[{"userId":"u2","username":"ben.test","name":"Ben","color":"PEACH","since":"2026-10-09T10:13:57.321+00:00","paused":false,
       "sharesWithMe":["sleep","heart"],"iShare":["recovery","sleep","activity","streaks"],"updatedAt":"2026-10-09T10:14:02.269+00:00","streaks":null,
       "days":[{"date":"2026-10-09","sleepMin":400,"sleepScore":80,"rhr":55,"hrv":60},{"date":"2026-10-08","sleepMin":410,"sleepScore":80,"rhr":55,"hrv":60}],
       "cheered":[{"date":"2026-10-09","preset":"fire"}]}],
     "incoming":[{"userId":"u3","username":"cy.test","name":"Cy","color":"LEMON","at":"2026-10-09T10:13:54.099+00:00"}],
     "outgoing":[],"blocked":[],
     "challenges":[{"id":"c1","title":"Step week","metric":"steps","start":"2026-10-09","end":"2026-10-15","phase":"active","final":false,
       "creator":{"userId":"u1","username":"ava.test","name":"Ava","color":"MINT"},"joined":true,"invited":false,"pending":[],
       "standings":[{"userId":"u1","username":"ava.test","name":"Ava","color":"MINT","score":10000,"tiebreak":0,"days":1,"rank":1,"paused":false},
                    {"userId":"u2","username":"ben.test","name":"Ben","color":"PEACH","score":null,"tiebreak":0,"days":0,"rank":null,"paused":true}],
       "winners":["u1"]},
       {"id":"c2","metric":"unknown","start":"2026-10-09","end":"2026-10-15"}],
     "nudges":[{"id":"n1","from":{"userId":"u2","username":"ben.test","name":"Ben","color":"PEACH"},"kind":"nudge","preset":"move","text":null,"date":null,"at":"2026-10-09T10:14:41.450+00:00","read":false},
               {"id":"n2","from":{"userId":"u2","username":"ben.test","name":"Ben","color":"PEACH"},"kind":"cheer","preset":"fire","text":null,"date":"2026-10-09","at":"2026-10-09T10:14:41.450+00:00","read":true}]}
    """.trimIndent()

    @Test fun overviewParses() {
        val o = SocialJson.overview(JSONObject(sample))
        assertTrue(o.signedIn)
        assertEquals("ava.test", o.me!!.person.username)
        assertEquals(ShareCategory.DEFAULTS, o.me!!.defaults)
        val ben = o.friends.single()
        assertEquals(setOf(ShareCategory.SLEEP, ShareCategory.HEART), ben.sharesWithMe)
        assertEquals(listOf(LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 9)), ben.days.map { it.date })
        assertNull(ben.days.last().steps)
        assertEquals(60.0, ben.days.last().hrv!!, 0.0)
        assertEquals(LocalDate.of(2026, 10, 9) to "fire", ben.cheered.single())
        assertEquals("cy.test", o.incoming.single().person.username)
        // The unknown metric is skipped rather than guessed.
        val c = o.challenges.single()
        assertEquals(ChallengeMetric.STEPS, c.metric)
        assertEquals(ChallengePhase.ACTIVE, c.phase)
        assertNull(c.standings[1].score)
        assertTrue(c.standings[1].paused)
        assertEquals("Time to move", o.nudges[0].message)
        assertTrue(o.nudges[1].cheer)
        // One unread nudge plus one incoming request.
        assertEquals(2, o.unread)
    }

    @Test fun workoutsAndMutualsParse() {
        val day = SocialJson.day(JSONObject("""{"date":"2026-10-09","workoutList":[{"type":"Running","title":"Morning run","min":42,"strain":11.3},{"type":"Walking","min":30,"strain":null}]}"""))!!
        assertEquals(2, day.workoutList.size)
        assertEquals("Morning run", day.workoutList[0].title)
        assertNull(day.workoutList[1].strain)
        val back = SocialJson.dayJson(day)
        assertEquals(42, back.getJSONArray("workoutList").getJSONObject(0).getInt("min"))
        val o = SocialJson.overview(JSONObject("""{"signedIn":true,"me":null,"incoming":[{"userId":"c","username":"cy.test","name":"Cy","color":"LEMON","mutual":{"count":1,"names":["Ben"]}}]}"""))
        assertEquals("You both know Ben", o.incoming.single().reason)
    }

    @Test fun signedOutParses() {
        val o = SocialJson.overview(JSONObject("""{"signedIn":false,"me":null}"""))
        assertFalse(o.signedIn)
        assertNull(o.me)
    }

    @Test fun uploadedDaysSendNullsSoTheServerClears() {
        val json = SocialJson.dayJson(SocialDay(LocalDate.of(2026, 10, 9), steps = 9000))
        assertEquals(9000, json.getInt("steps"))
        assertTrue(json.isNull("recovery"))
        assertTrue(json.isNull("cyclePhase"))
        assertEquals(SocialDay(LocalDate.of(2026, 10, 9), steps = 9000), SocialJson.day(json))
    }
}
