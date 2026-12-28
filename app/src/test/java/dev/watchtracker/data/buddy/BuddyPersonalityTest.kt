package dev.watchtracker.data.buddy

import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.BuddyDetail
import dev.watchtracker.domain.buddy.BuddyPersona
import dev.watchtracker.domain.buddy.BuddyPersonality
import dev.watchtracker.domain.buddy.BuddyTone
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuddyPersonalityTest {
    @Test fun existingBuddiesKeepTheirCreatorTone() {
        assertEquals(BuddyPersonality(), decodePersonality(JSONObject()))
        val row = JSONObject().put("instructions", "You are Run Coach. Tone: direct. Plan my runs.")
        assertEquals(BuddyTone.DIRECT, decodePersonality(row).tone)
        row.put("instructions", "Tone: playful.")
        assertEquals(BuddyPersona.FRIEND, decodePersonality(row).persona)
    }

    @Test fun explicitSettingsOverrideLegacyToneAndRoundTripIndependently() {
        val row = JSONObject().put("instructions", "Tone: direct.")
        for (persona in BuddyPersona.entries) {
            val chosen = BuddyPersonality(BuddyTone.GENTLE, BuddyDetail.DETAILED, "Use short paragraphs.", persona)
            row.put("personality", chosen.toJson())
            assertEquals(chosen, decodePersonality(JSONObject(row.toString())))
        }
    }

    @Test fun unknownValuesDoNotDiscardValidSettings() {
        val values = JSONObject().put("persona", "UNKNOWN").put("tone", "DIRECT")
            .put("detail", "FUTURE").put("custom", JSONObject.NULL)
        val decoded = decodePersonality(JSONObject().put("personality", values))
        assertEquals(BuddyPersonality(tone = BuddyTone.DIRECT), decoded)
    }

    @Test fun selectedSpeakerOnlyChangesWritingStyle() {
        val atom = Buddies.builtIns.first { it.id == Buddies.ATOM }
        val style = BuddyPersonality(BuddyTone.DIRECT, BuddyDetail.CONCISE, "Use metric units", BuddyPersona.ANALYST)
        val edited = atom.copy(personality = style)
        assertEquals(atom, edited.copy(personality = atom.personality))
        assertEquals(atom.allowedTools(), edited.allowedTools())
        val prompt = edited.personality.prompt(includeCustom = false)
        assertTrue(prompt.contains("Analyst"))
        assertTrue(prompt.contains("Direct"))
        assertTrue(prompt.contains("Concise"))
        assertFalse(prompt.contains("Use metric units"))
        assertTrue(edited.personality.customPreference().contains("Use metric units"))
        assertFalse(atom.personality.prompt().contains("Use metric units"))
    }

    @Test fun customPreferencesAreBoundedAndStayOnOneLineInPrompts() {
        val style = BuddyPersonality(custom = "Hello\n" + "a".repeat(600))
        assertEquals(BuddyPersonality.MAX_CUSTOM_LENGTH, style.toJson().getString("custom").length)
        assertFalse(style.customPreference().contains('\n'))
        assertFalse(style.customPreference().contains("a".repeat(501)))
    }
}
