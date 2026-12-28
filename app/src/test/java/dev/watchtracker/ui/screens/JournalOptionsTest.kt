package dev.watchtracker.ui.screens

import dev.watchtracker.domain.Behavior.NAP
import dev.watchtracker.domain.Behavior.SUGAR
import dev.watchtracker.domain.Behavior.SUNLIGHT
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalOptionsTest {
    @Test fun savedOptionsIgnoreUnknownTagsAndInvalidAnswers() {
        val options = JournalOptions.decode(
            "SUGAR,UNKNOWN,SUGAR,NAP", true, setOf("NAP=false", "SUNLIGHT=true", "UNKNOWN=true", "SUGAR=1"),
        )
        assertEquals(listOf(SUGAR, NAP), options.pins)
        assertEquals(mapOf(NAP to false, SUNLIGHT to true), options.defaults)
    }

    @Test fun pinnedHabitsKeepTheirOrderAndDisabledHabitsStayHidden() {
        val options = JournalOptions(pins = listOf(NAP, SUGAR))
        assertEquals(listOf(SUGAR, SUNLIGHT), options.ordered(listOf(SUNLIGHT, SUGAR)))
        assertEquals(listOf(SUGAR, NAP), options.move(NAP, 1).pins)
        assertEquals(options, options.move(NAP, -1))
        assertEquals(options, options.move(SUGAR, 1))
        assertEquals(options, options.move(SUNLIGHT, 1))
    }

    @Test fun alphabeticalSortLeavesPinsFirst() {
        val habits = listOf(NAP, SUGAR, SUNLIGHT)
        val options = JournalOptions(pins = listOf(NAP), alphabetical = true)
        assertEquals(listOf(NAP, SUGAR, SUNLIGHT), options.ordered(habits))
        assertEquals(listOf(SUGAR, SUNLIGHT, NAP), JournalOptions(alphabetical = true).ordered(habits))
        assertEquals(habits, JournalOptions().ordered(habits))
    }

    @Test fun suggestionsPreserveExplicitNoAndSkipDisabledHabits() {
        val options = JournalOptions(defaults = mapOf(NAP to true, SUNLIGHT to false, SUGAR to true))
        val existing = mapOf(NAP to false)
        val suggestions = options.suggestions(listOf(NAP, SUNLIGHT), existing)
        assertEquals(mapOf(SUNLIGHT to false), suggestions)
        assertEquals(mapOf(NAP to false, SUNLIGHT to false), existing + suggestions)
    }

    @Test fun automaticTagsCannotBeHiddenAndPinnedAtOnce() {
        val pinned = JournalOptions().pinAuto(AutoTag.STEPS, true)
        val hidden = pinned.toggleAuto(AutoTag.STEPS)
        assertEquals(setOf(AutoTag.STEPS), hidden.hiddenAuto)
        assertEquals(emptySet<AutoTag>(), hidden.pinnedAuto)
        assertEquals(pinned, hidden.pinAuto(AutoTag.STEPS, true))
        assertEquals(JournalOptions(), hidden.toggleAuto(AutoTag.STEPS))
    }

    @Test fun decodeKeepsOnlyKnownVisibleAutomaticPins() {
        val options = JournalOptions.decode(null, false, emptySet(), setOf("FOOD", "OLD"), setOf("STEPS", "FOOD", "OLD"))
        assertEquals(setOf(AutoTag.STEPS), options.pinnedAuto)
        assertEquals(setOf(AutoTag.FOOD), options.hiddenAuto)
    }
}
