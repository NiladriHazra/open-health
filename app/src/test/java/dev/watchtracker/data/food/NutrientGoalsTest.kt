package dev.watchtracker.data.food

import org.junit.Assert.*
import org.junit.Test

class NutrientGoalsTest {
    @Test fun allNutrientGoalsAndContributionsSurviveSerialization() {
        val goals = Nutrient.entries.map { NutrientGoal(it, GoalKind.LIMIT, 100.25, 0.125) }
        val entries = Nutrient.entries.map { NutrientEntry(it, 0.125) }
        assertEquals(goals, NutritionCodec.readGoals(NutritionCodec.goals(goals)))
        assertEquals(entries, NutritionCodec.readEntries(NutritionCodec.entries(entries)))
        assertEquals(3, NutritionCodec.readGoals(null).size)
        assertTrue(NutritionCodec.readGoals("[]").isEmpty())
        assertTrue(NutritionCodec.readEntries("broken").isEmpty())
    }

    @Test fun savingAnUnrelatedGoalDoesNotAdoptTheStarterLimits() {
        val iron = NutrientGoal(Nutrient.IRON, GoalKind.TARGET, 15.0, 5.0)
        val saved = NutritionCodec.goals(NutritionCodec.defaults + iron)
        assertEquals(listOf(iron), NutritionCodec.readGoals(saved).filter { it.personal })
        val sodium = Nutrient.SODIUM.editedGoal(GoalKind.LIMIT, "2300", "100")!!
        assertTrue(NutritionCodec.readGoals(NutritionCodec.goals(listOf(sodium))).single().personal)
    }

    @Test fun oldGoalListsDistinguishStarterAmountsFromChangedLimits() {
        fun old(daily: Int) = NutritionCodec.readGoals(
            """[{"key":"SODIUM","kind":"LIMIT","daily":$daily,"quick":100}]"""
        ).single()
        assertFalse(old(2300).personal)
        assertTrue(old(1800).personal)
    }

    @Test fun targetAndLimitAreDifferentAndManualEntriesNeverChangeCalories() {
        val food = listOf(FoodEntry(name = "Oats", kcal = 160.0, fiber = 5.0, sodiumMg = 10.0))
        val entries = listOf(NutrientEntry(Nutrient.FIBER, 3.0), NutrientEntry(Nutrient.VITAMIN_D, 2.0))
        val goal = NutrientGoal(Nutrient.FIBER, GoalKind.TARGET, 7.0, 3.0)
        val quantity = Nutrient.FIBER.total(food, entries)
        assertEquals(8.0, quantity, 0.0)
        assertEquals("Target met", goal.status(quantity))
        assertEquals("1 g over", goal.copy(kind = GoalKind.LIMIT).status(quantity))
        assertEquals(10.0, Nutrient.SODIUM.total(food, entries), 0.0)
        assertEquals(2.0, Nutrient.VITAMIN_D.total(food, entries), 0.0)
        assertEquals(160.0, FoodTotals.of(food).kcal, 0.0)
    }

    @Test fun changingIntentRetainsAmountsAndManualEntries() {
        val n = Nutrient.CHOLESTEROL
        val target = NutrientGoal(n, GoalKind.TARGET, 300.0, 50.0)
        val entries = listOf(NutrientEntry(n, target.quick))
        val limit = n.editedGoal(GoalKind.LIMIT, amountText(target.daily), amountText(target.quick))
        assertEquals(target.copy(kind = GoalKind.LIMIT), limit)
        assertEquals("250 mg left", limit!!.status(n.total(emptyList(), entries)))
        assertEquals("50 mg over", limit.status(350.0))
    }

    @Test fun editedAmountsAreValidatedBeforeSaving() {
        val n = Nutrient.ADDED_SUGARS
        assertEquals(NutrientGoal(n, GoalKind.TARGET, 20.0, 5.0), n.editedGoal(GoalKind.TARGET, "20", "5"))
        assertEquals(NutrientGoal(n, GoalKind.LIMIT, 1.25, 1.25), n.editedGoal(GoalKind.LIMIT, "1,25", ""))
        assertNull(n.editedGoal(GoalKind.TARGET, "", "5"))
        assertNull(n.editedGoal(GoalKind.TARGET, "20", "0"))
        assertNull(n.editedGoal(GoalKind.LIMIT, "20", "2..1"))
    }

    @Test fun handlesDecimalsAndRejectsInvalidAmounts() {
        assertEquals(0.25, nutrientValue("0,25")!!, 0.0)
        for (bad in listOf("", "0", "NaN", "-2", "Infinity", "1000001")) assertNull(nutrientValue(bad))
        assertEquals("0.125", amountText(0.125))
        assertEquals("200", amountText(200.0))
    }

    @Test fun convertsSharesToGramsOnlyWithValidEnergyAndPercentages() {
        assertEquals(listOf(150, 200, 67), macroGrams(2000, listOf(30, 40, 30)))
        assertNull(macroGrams(0, listOf(30, 40, 30)))
        assertNull(macroGrams(2000, listOf(30, 40, 31)))
        assertNull(macroGrams(2000, listOf(101, -1, 0)))
        assertNull(macroGrams(2000, emptyList()))
    }
}
