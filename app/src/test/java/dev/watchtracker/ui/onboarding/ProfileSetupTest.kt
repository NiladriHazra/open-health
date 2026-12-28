package dev.watchtracker.ui.onboarding

import dev.watchtracker.data.ProfileCodec
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.domain.UnitConvert
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.roundToInt

class ProfileSetupTest {
    @Test fun finalReviewUsesActualTargetsInPrimaryFocusOrder() {
        val chosen = setupGoals(FocusArea.FITNESS, setOf(FocusArea.SLEEP, FocusArea.STRESS), false)
        val today = LocalDate.of(2026, 6, 12)
        val plan = setupPlan(chosen, mapOf("SLEEP_GOAL" to 7.5, "FITNESS_GOAL" to 3.0, "STEPS_GOAL" to 10000.0), today)
        assertEquals(listOf(FocusArea.FITNESS, FocusArea.SLEEP), plan.keys.toList())
        assertEquals("3 workouts a week", plan.getValue(FocusArea.FITNESS).title)
        val sleep = plan.getValue(FocusArea.SLEEP)
        assertEquals(GoalMetric.SLEEP_HOURS, sleep.metric)
        assertEquals(7.5, sleep.target, 0.0)
        assertEquals(today, sleep.createdOn)
    }

    @Test fun skippedAndUnavailableGoalsDoNotCreatePlanTargets() {
        val day = LocalDate.of(2026, 6, 12)
        assertTrue(setupPlan(setOf(FocusArea.SLEEP), emptyMap(), day).isEmpty())
        assertTrue(setupPlan(emptySet(), mapOf("SLEEP_GOAL" to 8.0), day).isEmpty())
        assertTrue(setupPlan(setOf(FocusArea.FITNESS), mapOf("FITNESS_GOAL" to 2.5), day).isEmpty())
    }

    @Test fun firstChoiceSurvivesSavingWithAdditionalGoalsAndUnits() {
        val extras = setOf(FocusArea.SLEEP, FocusArea.FITNESS, FocusArea.WELLBEING)
        val goals = setupGoals(FocusArea.FITNESS, extras, canTrackCycle = false)
        val profile = UserProfile(name = "Alex", goals = goals, units = Units.IMPERIAL)
        val restored = requireNotNull(ProfileCodec.decode(ProfileCodec.encode(profile)))
        assertEquals(listOf(FocusArea.FITNESS, FocusArea.SLEEP, FocusArea.WELLBEING), restored.goals.toList())
        assertEquals(Units.IMPERIAL, restored.units)
    }

    @Test fun skippingOptionalGoalsPreservesFirstAnswerAndRestoresOtherSavedChoices() {
        val current = setOf(FocusPriority.CARDIO, FocusPriority.SLEEP_QUALITY)
        val saved = setOf(FocusPriority.STRENGTH, FocusPriority.SLEEP_SCHEDULE)
        assertEquals(
            setOf(FocusPriority.CARDIO, FocusPriority.SLEEP_SCHEDULE),
            skipExtraPriorities(FocusArea.FITNESS, current, saved),
        )
        assertEquals(saved, skipExtraPriorities(null, current, saved))
    }

    @Test fun skippingFirstChoiceDoesNotForceOneOrAllowIneligibleGoals() {
        val extras = setOf(FocusArea.WEIGHT, FocusArea.CYCLE)
        assertEquals(setOf(FocusArea.WEIGHT), setupGoals(null, extras, canTrackCycle = false))
        assertEquals(extras, setupGoals(null, extras, canTrackCycle = true))
        assertEquals(emptySet<FocusArea>(), setupGoals(null, emptySet(), canTrackCycle = true))
    }

    @Test fun returningToPlaceholderAfterChoosingAnotherDateRequiresConfirmation() {
        val placeholder = LocalDate.of(1996, 1, 1)
        assertFalse(needsBirthConfirmation(null, placeholder.plusDays(1), placeholder, false))
        assertTrue(needsBirthConfirmation(null, placeholder, placeholder, false))
        assertFalse(needsBirthConfirmation(null, placeholder, placeholder, true))
        assertFalse(needsBirthConfirmation(placeholder, placeholder, placeholder, false))
    }

    @Test fun youngestBirthYearKeepsTheVisibleDayWhenMonthIsClamped() {
        val today = LocalDate.of(2026, 6, 12)
        val first = BirthWheelSelection(today, 2013, 10, 1)
        assertEquals(6, first.maxMonth)
        assertEquals(12, first.maxDay)
        assertEquals(LocalDate.of(2013, 6, 1), first.date)
        assertEquals(today.minusYears(13), BirthWheelSelection(today, 2013, 10, 31).date)
        assertEquals(LocalDate.of(2013, 5, 31), BirthWheelSelection(today, 2013, 5, 31).date)
    }

    @Test fun birthDayFollowsLeapYearsAndTheLengthOfTheSelectedMonth() {
        val today = LocalDate.of(2026, 6, 12)
        assertEquals(LocalDate.of(2000, 2, 29), BirthWheelSelection(today, 2000, 2, 29).date)
        assertEquals(LocalDate.of(2001, 2, 28), BirthWheelSelection(today, 2001, 2, 29).date)
        assertEquals(LocalDate.of(2001, 4, 30), BirthWheelSelection(today, 2001, 4, 31).date)
    }

    @Test fun changingCycleDecisionRestoresCycleWithoutAlteringOtherGoals() {
        val selected = setOf(FocusArea.SLEEP, FocusArea.CYCLE)
        val declined = selected.withCycleTracking(false)
        assertEquals(setOf(FocusArea.SLEEP), declined)
        assertEquals(selected, declined.withCycleTracking(true))
    }

    @Test fun clearingAPrefilledPriorityRequiresAnAnswerOnlyDuringFirstSetup() {
        val checked = setOf(FocusPriority.CARDIO)
        assertFalse(canSubmitPriority(FocusArea.FITNESS, emptySet(), checked, firstSetup = true))
        assertTrue(canSubmitPriority(FocusArea.FITNESS, checked, checked, firstSetup = true))
        assertTrue(canSubmitPriority(FocusArea.FITNESS, emptySet(), checked, firstSetup = false))
    }

    @Test fun heightValidationUsesBothFieldsAndAllowsClearing() {
        assertFalse(ImperialHeight(3, 0).valid)
        assertFalse(ImperialHeight(7, 11).valid)
        assertFalse(ImperialHeight(5, 12).valid)
        assertEquals(100.0, ImperialHeight(3, 3).cm!!, 0.0001)
        assertEquals(230.0, ImperialHeight(7, 7).cm!!, 0.0001)
        val partiallyCleared = ImperialHeight(5, 9).copy(feet = null)
        assertFalse(partiallyCleared.valid)
        assertNull(partiallyCleared.cm)
        val cleared = partiallyCleared.copy(inches = null)
        assertTrue(cleared.valid)
        assertNull(cleared.cm)
        assertEquals(152.4, ImperialHeight(5, null).cm!!, 0.0001)
    }

    @Test fun roundedImperialEndpointsAndRulerTicksRemainValidInBothSystems() {
        for (cm in 100..230) {
            val (feet, inches) = UnitConvert.cmToFeetInches(cm.toDouble())
            assertTrue(ImperialHeight(feet, inches).valid)
        }
        for (inches in BodyLimits.inches) {
            val cm = BodyLimits.height(inches.toDouble())
            assertTrue(cm in BodyLimits.cm)
            assertEquals(inches, (cm / UnitConvert.CM_PER_INCH).roundToInt())
        }
        assertEquals(66..551, BodyLimits.pounds)
        for (pounds in BodyLimits.pounds) {
            val kg = BodyLimits.weight(pounds.toDouble())
            assertTrue(kg in BodyLimits.kg)
            assertEquals(pounds, UnitConvert.kgToLb(kg).roundToInt())
        }
    }
}
