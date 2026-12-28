package dev.watchtracker.data

import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.UserProfile
import org.junit.Assert.*
import org.junit.Test

class FocusPriorityTest {
    @Test fun togglingAllOnlyTouchesTheCurrentGoal() {
        val initial = setOf(FocusPriority.STRENGTH, FocusPriority.FALL_ASLEEP)
        val selected = FocusPriority.toggleAll(initial, FocusArea.SLEEP)
        assertEquals(FocusPriority.options(FocusArea.SLEEP).toSet() + FocusPriority.STRENGTH, selected)
        assertEquals(setOf(FocusPriority.STRENGTH), FocusPriority.toggleAll(selected, FocusArea.SLEEP))
    }

    @Test fun prioritiesPersistAcrossEditsAndDropWhenTheGoalIsRemoved() {
        val original = UserProfile(name = "Alex", goals = setOf(FocusArea.SLEEP, FocusArea.WELLBEING),
            priorities = setOf(FocusPriority.EATING_HABITS, FocusPriority.SLEEP_QUALITY))
        val saved = requireNotNull(ProfileCodec.decode(ProfileCodec.encode(original)))
        assertEquals(original, saved)
        val renamed = saved.copy(name = "Amy")
        assertEquals(renamed, ProfileCodec.decode(ProfileCodec.encode(renamed)))
        val edited = renamed.copy(goals = setOf(FocusArea.WELLBEING))
        assertEquals(setOf(FocusPriority.EATING_HABITS), ProfileCodec.decode(ProfileCodec.encode(edited))?.priorities)
    }

    @Test fun missingUnknownOrInactivePreferencesNeverDiscardTheProfile() {
        assertTrue(requireNotNull(ProfileCodec.decode("""{"name":"Alex","goals":["SLEEP"]}""")).priorities.isEmpty())
        val saved = requireNotNull(ProfileCodec.decode("""{"name":"Alex","goals":["FITNESS","UNKNOWN"],
            "priorities":["SLEEP_SCHEDULE","UNKNOWN",null,"CARDIO","CARDIO"]}"""))
        assertEquals(setOf(FocusPriority.CARDIO), saved.priorities)
        assertEquals(setOf(FocusArea.FITNESS), saved.goals)
    }
}
