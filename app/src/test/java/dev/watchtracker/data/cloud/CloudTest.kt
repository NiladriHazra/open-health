package dev.watchtracker.data.cloud

import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CloudTest {

    @Test
    fun dayIdMatchesServerMigrationFormat() {
        // The Worker validates day IDs as <userId>_<date without dashes>; both sides must agree.
        val id = CloudRows.dayId("g0123456789abcdef0123456", LocalDate.of(2026, 10, 8))
        assertEquals("g0123456789abcdef0123456_20261008", id)
        assertTrue(id.length <= 36)
    }

    @Test
    fun profileRowCarriesOnboardingAnswers() {
        val p = UserProfile(
            name = " Maya ",
            sex = Sex.FEMALE,
            birthDate = LocalDate.of(1996, 3, 14),
            heightCm = 165.0,
            weightKg = 58.0,
            goals = setOf(FocusArea.SLEEP),
            trackCycle = true,
        )
        val row = CloudRows.profile("u1", p, UserSettings(age = 30))
        assertEquals("Maya", row["name"])
        assertEquals("FEMALE", row["sex"])
        assertEquals("1996-03-14", row["birthDate"])
        assertEquals(listOf("SLEEP"), row["goals"])
        assertEquals(true, row["trackCycle"])
    }

    @Test
    fun blankNameIsNotUploaded() {
        assertNull(CloudRows.profile("u1", UserProfile(name = "  "), UserSettings())["name"])
    }

    @Test
    fun parsesReply() {
        val r = AtomCloud.parseReply(200, """{"reply":"Hi","model":"m","conversationId":"c1","memoriesUsed":3}""")
        assertEquals("Hi", r.text)
        assertEquals(3, r.memoriesUsed)
    }

    @Test
    fun serverErrorBecomesFailure() {
        assertThrows(IllegalStateException::class.java) { AtomCloud.parseReply(500, """{"error":"Atom could not answer"}""") }
        assertThrows(IllegalStateException::class.java) { AtomCloud.parseReply(502, "<html>") }
    }

    @Test
    fun conversationIdFitsRowId() {
        val id = AtomCloud.conversationId("550e8400-e29b-41d4-a716-446655440000")
        assertTrue(id.length <= 36)
        assertTrue(id.first().isLetterOrDigit())
    }
}
