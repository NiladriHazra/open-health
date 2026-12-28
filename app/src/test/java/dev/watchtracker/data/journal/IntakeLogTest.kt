package dev.watchtracker.data.journal

import dev.watchtracker.ui.screens.DrinkGroup
import dev.watchtracker.ui.screens.DrinkOptions
import dev.watchtracker.ui.screens.drinkSuggestions
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class IntakeLogTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val base = IntakeEntry("glass", Intake.ALCOHOL, 1.5, Instant.parse("2026-08-05T18:32:00Z"), "Sample")

    @Test fun explicitZeroPersistsButMissingStaysMissing() {
        assertTrue(IntakeLog.decode("[]").isEmpty())
        val zero = base.copy(amount = 0.0, drink = "")
        val saved = IntakeLog.put(emptyList(), zero, zone)
        assertEquals(listOf(zero), IntakeLog.decode(IntakeLog.encode(saved)))
        assertEquals(1, IntakeLog.put(saved, zero.copy(id = "second"), zone).size)
    }

    @Test fun addingReplacesOnlySameKindSameLocalDayZero() {
        val zero = base.copy(id = "none", amount = 0.0, drink = "")
        val yesterday = zero.copy(id = "earlier", time = zero.time.minusSeconds(180))
        val water = zero.copy(id = "water", kind = Intake.WATER)
        val entries = IntakeLog.put(listOf(yesterday, zero, water), base, zone)
        assertEquals(listOf(yesterday, water, base), entries)
        assertEquals(entries, IntakeLog.put(entries, zero, zone))
    }

    @Test fun editUpdatesOneRecordAndRetainsFractionalDrinks() {
        assertEquals(0.5, Intake.ALCOHOL.step, 0.0)
        assertEquals(1.5, IntakeLog.step(Intake.ALCOHOL, 1.0, true), 0.0)
        assertEquals(90.0, IntakeLog.step(Intake.CAFFEINE, 100.0, false), 0.0)
        assertEquals(0.1, IntakeLog.step(Intake.ALCOHOL, 0.1, false), 0.0)
        val edited = base.copy(amount = 0.5, time = base.time.plusSeconds(3600))
        val updated = IntakeLog.put(listOf(base), edited, zone)
        assertEquals(listOf(edited), IntakeLog.decode(IntakeLog.encode(updated)))
        assertEquals(updated, IntakeLog.put(updated, edited.copy(amount = -1.0), zone))
    }

    @Test fun priorEntriesAndMalformedSiblingsCanCoexist() {
        val old = """[{"kind":"BAD"},{"id":"c","kind":"CAFFEINE","amount":70,"time":0}]"""
        assertEquals(IntakeEntry("c", Intake.CAFFEINE, 70.0, Instant.EPOCH), IntakeLog.decode(old).single())
    }

    @Test fun recentDrinksUseLastNamedAmountOfSameKind() {
        val coffee = base.copy(kind = Intake.CAFFEINE, drink = "Cold brew", amount = 90.0)
        val newer = coffee.copy(id = "recent", drink = "cold brew", amount = 100.0, time = base.time.plusSeconds(60))
        val entries = listOf(newer, coffee, base, coffee.copy(drink = ""))
        assertEquals(listOf(newer), IntakeLog.recentDrinks(entries, Intake.CAFFEINE))
    }

    @Test fun decimalAmountSupportsCommaAndRejectsInvalidText() {
        assertEquals(1.5, IntakeLog.amount("1,5")!!, 0.0)
        assertEquals(90.0, IntakeLog.amount("90")!!, 0.0)
        listOf("", "0", "-1", "1e6", "1.01", "NaN").forEach { assertNull(IntakeLog.amount(it)) }
    }

    @Test fun defaultsAllowExplicitNoneAndKeepTheQuickAmountSeparate() {
        assertEquals(0.0, IntakeLog.amount("0,0", allowZero = true)!!, 0.0)
        assertNull(IntakeLog.amount("0,0"))
        assertNull(IntakeLog.amount("-1", allowZero = true))
        val choice = DrinkOptions(1.0, night = true, defaultAmount = 1.5)
        val changed = choice.copy(quick = 2.0, pinned = true)
        assertEquals(1.5, changed.defaultAmount!!, 0.0)
        assertEquals(DrinkGroup.NIGHT, changed.copy(pinned = false).group)
    }

    @Test fun defaultReviewSkipsDisabledKindsExistingAnswersAndHealthConnectWater() {
        val options = mapOf(
            Intake.ALCOHOL to DrinkOptions(1.0, defaultAmount = 0.0),
            Intake.CAFFEINE to DrinkOptions(50.0, defaultAmount = 90.0),
            Intake.WATER to DrinkOptions(250.0, defaultAmount = 0.0),
        )
        assertEquals(mapOf(Intake.ALCOHOL to 0.0),
            drinkSuggestions(options, options.keys, setOf(Intake.CAFFEINE), 125.0))
        assertEquals(mapOf(Intake.CAFFEINE to 90.0),
            drinkSuggestions(options, setOf(Intake.CAFFEINE), emptySet(), 0.0))
        assertTrue(drinkSuggestions(emptyMap(), options.keys, emptySet(), 0.0).isEmpty())
    }

    @Test fun confirmedDefaultsNeverReplaceExistingAnswersOrDuplicateAfterRetry() {
        val date = base.time.atZone(zone).toLocalDate()
        val zero = base.copy(kind = Intake.CAFFEINE, id = "none", amount = 0.0)
        val answers = mapOf(Intake.CAFFEINE to 75.0, Intake.ALCOHOL to 0.0, Intake.WATER to 250.0)
        val logged = IntakeLog.fillMissing(listOf(base, zero), answers, date, zone, base.time)
        assertEquals(listOf(base, zero), logged.take(2))
        assertEquals(Intake.WATER, logged.single { it.amount == 250.0 }.kind)
        assertEquals(base.time, logged.last().time)
        assertEquals(logged, IntakeLog.fillMissing(logged, answers, date, zone, base.time))
        assertEquals(logged, IntakeLog.decode(IntakeLog.encode(logged)))
    }

    @Test fun historicalAmountsUseLocalNoonAndFutureDaysStayEmpty() {
        val today = base.time.atZone(zone).toLocalDate()
        val amounts = mapOf(Intake.ALCOHOL to 1.5, Intake.CAFFEINE to Double.NaN, Intake.WATER to -1.0)
        val yesterday = today.minusDays(1)
        val saved = IntakeLog.fillMissing(listOf(base), amounts, yesterday, zone, base.time)
        assertEquals(2, saved.size)
        assertEquals(yesterday.atTime(12, 0).atZone(zone).toInstant(), saved.last().time)
        assertEquals(1.5, saved.last().amount, 0.0)
        assertTrue(IntakeLog.fillMissing(emptyList(), amounts, today.plusDays(1), zone, base.time).isEmpty())
    }

    @Test fun unpinRestoresPreviousPlacement() {
        val night = DrinkOptions(1.5, night = true)
        assertEquals(DrinkGroup.NIGHT, night.group)
        assertEquals(DrinkGroup.PIN, night.copy(pinned = true).group)
        assertEquals(DrinkGroup.DAY, night.copy(night = false).group)
    }

    @Test fun choosingNoAlcoholLimitIsDifferentFromChoosingZero() {
        val ungraded = DrinkOptions(1.0)
        assertNull(ungraded.overAlcoholLimit(2.5))
        val zero = ungraded.copy(alcoholLimit = 0.0)
        assertEquals(false, zero.overAlcoholLimit(0.0))
        assertEquals(true, zero.overAlcoholLimit(0.5))
    }

    @Test fun changingQuickAmountPreservesThePersonalLimitAndDefault() {
        val options = DrinkOptions(1.0, alcoholLimit = 0.3, defaultAmount = 0.0)
        val updated = options.copy(quick = IntakeLog.step(Intake.ALCOHOL, options.quick, true), pinned = true)
        assertEquals(1.5, updated.quick, 0.0)
        assertEquals(false, updated.overAlcoholLimit(0.1 + 0.2))
        assertEquals(true, updated.overAlcoholLimit(0.4))
        assertEquals(options.defaultAmount, updated.defaultAmount)
    }
}
