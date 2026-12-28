package dev.watchtracker.domain.social

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Friends rules. The contact-hash and scoring vectors are the same as the server's
 * (server/functions/social/test/rules.test.js), so phone and server always agree.
 */
class SocialRulesTest {

    // ---- usernames ------------------------------------------------------------------------------

    @Test fun usernames() {
        assertEquals("sam.lee", Usernames.normalize("  @Sam.Lee "))
        assertNull(Usernames.problem("sam.lee"))
        assertNull(Usernames.problem("sam_lee_99"))
        assertEquals("too_short", Usernames.problem("ab"))
        assertEquals("too_long", Usernames.problem("a".repeat(21)))
        assertEquals("bad_chars", Usernames.problem("sam lee"))
        assertEquals("bad_start", Usernames.problem("_sam"))
        assertEquals("bad_end", Usernames.problem("sam."))
        assertEquals("double_dot", Usernames.problem("sam..lee"))
        assertEquals("reserved", Usernames.problem("admin"))
    }

    // ---- contact hashing ------------------------------------------------------------------------

    @Test fun emailsNormalizeLikeTheServer() {
        assertEquals("johndoe@gmail.com", ContactHash.normalizeEmail(" John.Doe+runs@GoogleMail.com "))
        assertEquals("ann.lee@example.org", ContactHash.normalizeEmail("Ann.Lee@Example.org"))
        assertNull(ContactHash.normalizeEmail("not an email"))
        assertNull(ContactHash.normalizeEmail("@example.org"))
    }

    @Test fun phonesKeepTheLastTenDigits() {
        assertEquals("4155550100", ContactHash.normalizePhone("+1 (415) 555-0100"))
        assertEquals("4155550100", ContactHash.normalizePhone("415 555 0100"))
        assertEquals("7700900123", ContactHash.normalizePhone("0044 7700 900123"))
        assertNull(ContactHash.normalizePhone("12345"))
    }

    @Test fun hashesMatchTheServerVectors() {
        assertEquals("ce4155a6f5d4f9972e5826b9cfbe19dc8c6673bc46d4599fa139149e134ee19f", ContactHash.hash("test-salt", "email", "johndoe@gmail.com"))
        assertEquals("0b46581ef0d09dc3f2bd7d642d3dae11109f44d6730300f41e22dfa2168b540b", ContactHash.hash("test-salt", "phone", "4155550100"))
        val all = ContactHash.hashAll("test-salt", listOf("John.Doe@gmail.com", "johndoe+x@googlemail.com", "nope"), listOf("+1 415-555-0100", "123"))
        // Two spellings of one Gmail address collapse; junk is dropped; nothing raw survives.
        assertEquals(2, all.size)
        assertTrue(all.all { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } })
    }

    // ---- privacy filtering ----------------------------------------------------------------------

    private val full = SocialDay(
        date = LocalDate.of(2026, 10, 1), recovery = 71, sleepMin = 450, sleepScore = 88, strain = 12.3, steps = 9000,
        activeKcal = 500, workouts = 1, rhr = 52, hrv = 61.0, stress = 1.2, cyclePhase = "LUTEAL", foodKcal = 2100,
    )

    @Test fun defaultsShareTheBasicsOnly() {
        val d = SharePolicy.filter(full, ShareCategory.DEFAULTS)
        assertEquals(71, d.recovery)
        assertEquals(450, d.sleepMin)
        assertEquals(9000, d.steps)
        assertEquals(1, d.workouts)
        // Private until turned on.
        assertNull(d.rhr); assertNull(d.hrv); assertNull(d.stress); assertNull(d.cyclePhase); assertNull(d.foodKcal)
    }

    @Test fun oneCategoryRevealsOnlyItsFields() {
        val d = SharePolicy.filter(full, setOf(ShareCategory.HEART))
        assertEquals(52, d.rhr)
        assertEquals(61.0, d.hrv!!, 0.0)
        assertNull(d.recovery); assertNull(d.steps); assertNull(d.sleepMin)
        assertTrue(SharePolicy.filter(full, emptySet()).empty)
    }

    private fun me(paused: Boolean = false) = Me(Person("me", "me.test", "Me", "SKY"), paused, true, false, ShareCategory.DEFAULTS)
    private fun friend(id: String, shares: Set<ShareCategory>) =
        Friend(Person(id, id, id, "MINT"), null, false, emptySet(), shares, null, null, emptyList(), emptyList())

    private fun challenge(metric: ChallengeMetric, joined: Boolean = true, final: Boolean = false, start: LocalDate = LocalDate.of(2026, 10, 1)) =
        Challenge("c", null, metric, start, start.plusDays(6), ChallengePhase.ACTIVE, final, Person("me", "me.test", "Me", "SKY"), joined, !joined, emptyList(), emptyList(), emptyList())

    @Test fun uploadIsTheUnionOfWhatFriendsAndChallengesNeed() {
        val o = SocialOverview(
            signedIn = true, me = me(),
            friends = listOf(friend("a", setOf(ShareCategory.SLEEP)), friend("b", setOf(ShareCategory.HEART))),
            challenges = listOf(challenge(ChallengeMetric.STEPS), challenge(ChallengeMetric.RECOVERY, joined = false), challenge(ChallengeMetric.SLEEP7, final = true)),
        )
        assertEquals(setOf(ShareCategory.SLEEP, ShareCategory.HEART, ShareCategory.ACTIVITY), SharePolicy.toPublish(o))
        assertEquals(emptySet<ShareCategory>(), SharePolicy.toPublish(o.copy(me = me(paused = true))))
        assertEquals(emptySet<ShareCategory>(), SharePolicy.toPublish(o.copy(me = null)))
    }

    @Test fun uploadWindowCoversRunningChallenges() {
        val today = LocalDate.of(2026, 10, 20)
        val o = SocialOverview(signedIn = true, me = me(), challenges = listOf(challenge(ChallengeMetric.STEPS, start = LocalDate.of(2026, 9, 30))))
        assertEquals(21, SharePolicy.window(o, today))
        assertEquals(14, SharePolicy.window(o.copy(challenges = emptyList()), today))
    }

    @Test fun streaksCountBackFromTodayOrYesterday() {
        val today = LocalDate.of(2026, 10, 9)
        val days = (0..5).map { back ->
            SocialDay(today.minusDays(back.toLong()), sleepMin = if (back == 3) 360 else 450, steps = if (back == 0) 4000 else 12000, workouts = 0, activeKcal = 350)
        }
        val s = SharePolicy.streaks(days, today)
        assertEquals(3, s.sleep) // today, yesterday, the day before; then a short night
        assertEquals(5, s.steps) // today isn't done yet, so it counts from yesterday
        assertEquals(6, s.active)
    }

    // ---- challenge scoring ----------------------------------------------------------------------

    private val d1 = LocalDate.of(2026, 10, 1)
    private val days = listOf(
        SocialDay(d1, steps = 8000, sleepMin = 430, recovery = 60, workouts = 1),
        SocialDay(d1.plusDays(1), steps = 12000, sleepMin = 400, recovery = 70, workouts = 0),
        SocialDay(d1.plusDays(2), steps = 5000, sleepMin = 425, workouts = 2),
        SocialDay(d1.plusDays(3), steps = 9000, sleepMin = 440),
        SocialDay(d1.plusDays(4), steps = 7000, sleepMin = 421),
        SocialDay(d1.minusDays(1), steps = 99999, sleepMin = 600),
    )
    private val end = d1.plusDays(6)
    private val today = d1.plusDays(4)

    @Test fun scoresMatchTheServer() {
        assertEquals(Score(41000.0, 0, 5), ChallengeRules.score(ChallengeMetric.STEPS, days, d1, end, today))
        assertEquals(Score(20000.0, 0, 2), ChallengeRules.score(ChallengeMetric.STEPS, days, d1, end, d1.plusDays(1)))
        assertEquals(Score(65.0, 2, 2), ChallengeRules.score(ChallengeMetric.RECOVERY, days, d1, end, today))
        assertEquals(Score(3.0, 0, 3), ChallengeRules.score(ChallengeMetric.WORKOUTS, days, d1, end, today))
        assertEquals(Score(3.0, 4, 5), ChallengeRules.score(ChallengeMetric.SLEEP7, days, d1, end, today))
        assertEquals(Score(null, 0, 0), ChallengeRules.score(ChallengeMetric.STEPS, emptyList(), d1, end, today))
    }

    private fun st(id: String, score: Double?, tiebreak: Int = 0) = Standing(Person(id, id, id, "SKY"), score, tiebreak, 1, null, false)

    @Test fun ranksShareTiesAndWinnersNeedAScore() {
        val ranked = ChallengeRules.rank(listOf(st("b", 10.0, 2), st("a", 10.0, 2), st("c", 12.0), st("d", null), st("e", 10.0, 1)))
        assertEquals(listOf("c" to 1, "a" to 2, "b" to 2, "e" to 4, "d" to null), ranked.map { it.person.userId to it.rank })
        assertEquals(listOf("c"), ChallengeRules.winners(ranked))
        assertEquals(emptyList<String>(), ChallengeRules.winners(ChallengeRules.rank(listOf(st("a", 0.0)))))
    }

    @Test fun liveBoardOnlyMovesMyRowForward() {
        val c = Challenge(
            "c", null, ChallengeMetric.STEPS, d1, end, ChallengePhase.ACTIVE, false, Person("me", "", "Me", "SKY"), true, false, emptyList(),
            listOf(st("friend", 30000.0).copy(rank = 1), st("me", 20000.0).copy(rank = 2)), listOf("friend"),
        )
        val live = ChallengeRules.live(c, "me", days, today)
        assertEquals("me", live.standings.first().person.userId)
        assertEquals(41000.0, live.standings.first().score!!, 0.0)
        assertEquals(listOf("me"), live.winners)
        // Fewer local days than the server counted: keep the server's number.
        val behind = ChallengeRules.live(c.copy(standings = listOf(st("me", 50000.0).copy(rank = 1))), "me", days, today)
        assertEquals(50000.0, behind.standings.first().score!!, 0.0)
        // Final results never change.
        assertEquals(c.copy(final = true), ChallengeRules.live(c.copy(final = true), "me", days, today))
        assertFalse(ChallengeRules.live(c, "me", emptyList(), today) !== c)
    }

    // ---- workouts, requests, replies ------------------------------------------------------------

    @Test fun workoutsTravelWithActivityOnly() {
        val d = full.copy(workoutList = listOf(SharedWorkout("Running", "Morning run", 42, 11.3)))
        assertEquals(1, SharePolicy.filter(d, setOf(ShareCategory.ACTIVITY)).workoutList.size)
        assertTrue(SharePolicy.filter(d, setOf(ShareCategory.SLEEP)).workoutList.isEmpty())
    }

    @Test fun requestReasonsReadNaturally() {
        val p = Person("c", "cy.test", "Cy", "LEMON")
        assertEquals("You both know Ben", FriendRequest(p, null, 1, listOf("Ben")).reason)
        assertEquals("3 mutual friends, including Ben", FriendRequest(p, null, 3, listOf("Ben", "Ava")).reason)
        assertEquals("Wants to compete with you", FriendRequest(p, null).reason)
    }

    @Test fun repliesAreKnownPresets() {
        assertEquals("On it", NudgePresets.text("onit"))
        assertEquals("Thanks", NudgePresets.text("thanks"))
        assertFalse(NudgePresets.all.any { it.first == "onit" })
    }
}
