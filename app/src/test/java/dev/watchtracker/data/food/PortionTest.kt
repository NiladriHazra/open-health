package dev.watchtracker.data.food

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortionTest {
    private val rotis = Portion(
        base = FoodEntry(name = "Roti", portion = "2 rotis", kcal = 240.0, protein = 8.0, carbs = 44.0, fat = 4.0),
        grams = 80.0, servings = 2.0, unit = "roti", unitPlural = "rotis",
    )

    @Test fun stepsByHalfServingsAndScalesEveryNutrient() {
        val three = rotis.stepped(up = true).stepped(up = true)
        assertEquals(3.0, three.amount, 1e-9)
        val e = three.entry(Meal.LUNCH)
        assertEquals(360.0, e.kcal, 1e-9)
        assertEquals(12.0, e.protein, 1e-9)
        assertEquals("3 rotis (120 g)", e.portion)
        assertEquals(Meal.LUNCH, e.meal)
    }

    @Test fun neverStepsBelowOneStep() {
        var p = rotis
        repeat(10) { p = p.stepped(up = false) }
        assertEquals(0.5, p.amount, 1e-9)
        assertEquals("½ roti", p.amountLabel)
    }

    @Test fun togglesToGramsKeepingTheAmount() {
        val g = rotis.stepped(up = true).toggled()
        assertEquals(100.0, g.amount, 1e-9)
        assertEquals("100 g", g.amountLabel)
        val more = g.stepped(up = true)
        assertEquals(110.0, more.amount, 1e-9)
        assertEquals(330.0, more.entry(Meal.SNACK).kcal, 1e-9)
        assertEquals("1 glass", Portion(rotis.base, servings = 1.0, unit = "glass", grams = 245.0).countLabel(250.0 / 245.0))
    }

    @Test fun editingWorksBackToTheBaseSoSteppingStillScales() {
        val edited = rotis.stepped(up = true).edited("Phulka", kcal = 200.0, protein = 10.0, carbs = 30.0, fat = 2.0)
        assertEquals(200.0, edited.entry(Meal.DINNER).kcal, 1e-9)
        assertEquals("Phulka", edited.entry(Meal.DINNER).name)
        val back = edited.stepped(up = false)
        assertEquals(160.0, back.entry(Meal.DINNER).kcal, 1e-9)
    }

    @Test fun unitlessPortionScalesAsAMultiple() {
        val p = Portion(FoodEntry(name = "Thali", portion = "1 plate", kcal = 700.0)).stepped(up = true)
        assertEquals("1¼× 1 plate", p.amountLabel)
        assertEquals(875.0, p.entry(Meal.LUNCH).kcal, 1e-9)
    }

    @Test fun loggedPortionsAreReadBackIntoUnits() {
        val two = Portion.of(FoodEntry(name = "Roti", portion = "2 rotis", kcal = 200.0)).stepped(up = true)
        assertEquals("2½ rotis", two.amountLabel)
        assertEquals(250.0, two.entry(Meal.LUNCH).kcal, 1e-9)
        val bowl = Portion.of(FoodEntry(name = "Dal", portion = "1 bowl (200 g)", kcal = 180.0))
        assertEquals("1 bowl (200 g)", bowl.portionLabel)
        assertEquals("1½ bowls (300 g)", bowl.stepped(up = true).portionLabel)
        val glass = Portion.of(FoodEntry(name = "Lassi", portion = "2 glasses", kcal = 300.0))
        assertEquals("glass", glass.unit)
        val weighed = Portion.of(FoodEntry(name = "Rice", portion = "150 g", kcal = 195.0)).stepped(up = true)
        assertEquals("160 g", weighed.amountLabel)
        val banana = Portion.of(FoodEntry(name = "Banana", portion = "1 medium (118 g)", kcal = 105.0))
        assertEquals("118 g", banana.amountLabel)
        val odd = Portion.of(FoodEntry(name = "Thali", portion = "a full plate", kcal = 700.0))
        assertEquals("a full plate", odd.amountLabel)
    }

    @Test fun fractionsAndPlurals() {
        assertEquals("1½", Portion.fraction(1.5))
        assertEquals("¾", Portion.fraction(0.75))
        assertEquals("2", Portion.fraction(2.0))
        assertEquals("glasses", Portion.plural("glass"))
        assertEquals("cups", Portion.plural("cup"))
    }

    @Test fun productUsesTheLabelServingOrHundredGrams() {
        val json = JSONObject(
            """{"product_name":"Oats","brands":"Acme","serving_quantity":40,"serving_size":"40 g","nutriscore_grade":"a","nova_group":1,
               "nutriments":{"energy-kcal_100g":380,"proteins_100g":13,"carbohydrates_100g":60,"fat_100g":7,"salt_100g":0.025}}""",
        )
        val p = (OpenFoodFacts.classify("123", json) as BarcodeResult.Found).product
        assertTrue(p.servingKnown)
        assertEquals("a", p.nutriScore)
        assertEquals(1, p.nova)
        assertEquals(10.0, p.sodiumMg100, 1e-9)
        val serving = Portion.of(p, Meal.BREAKFAST)
        assertEquals(152.0, serving.entry(Meal.BREAKFAST).kcal, 1e-9)
        assertEquals("1 serving (40 g)", serving.portionLabel)

        val loose = OpenFoodFacts.parse("9", JSONObject("""{"product_name":"Rice","nutriments":{"energy-kcal_100g":350}}"""))!!
        val hundred = Portion.of(loose, Meal.LUNCH)
        assertEquals("100 g", hundred.portionLabel)
    }

    @Test fun kilojoulesInTheKcalFieldAreConverted() {
        val p = OpenFoodFacts.parse("1", JSONObject("""{"product_name":"Egg","nutriments":{"energy-kcal_100g":2348,"proteins_100g":8.4,"carbohydrates_100g":53,"fat_100g":35}}"""))!!
        assertEquals(561.2, p.kcal100, 0.1)
        val broken = OpenFoodFacts.parse("2", JSONObject("""{"product_name":"Egg","nutriments":{"energy-kcal_100g":2805,"proteins_100g":8.4,"carbohydrates_100g":53,"fat_100g":35}}"""))!!
        assertEquals(560.6, broken.kcal100, 0.1)
        val oil = OpenFoodFacts.parse("3", JSONObject("""{"product_name":"Oil","nutriments":{"energy-kcal_100g":884,"fat_100g":100}}"""))!!
        assertEquals(884.0, oil.kcal100, 0.1)
    }

    @Test fun listingWithoutNutritionIsNotLoggable() {
        val r = OpenFoodFacts.classify("5", JSONObject("""{"product_name":"Mystery bar","nutriments":{}}"""))
        assertTrue(r is BarcodeResult.NoNutrition)
        assertEquals("Mystery bar", (r as BarcodeResult.NoNutrition).name)
    }

    @Test fun mealEstimateReadsUnitsAndConfidence() {
        val e = parseMealEstimate(
            """{"summary":"Two rotis with dal.","items":[{"name":"roti","portion":"2 rotis","servings":2,"unit":"roti","unit_plural":"rotis","grams":80,
               "confidence":"high","note":"Standard size.","kcal":240,"protein_g":8,"carbs_g":44,"fat_g":4,"fiber_g":6,"sugar_g":1,"sodium_mg":-3},
               {"name":"  ","portion":"","servings":0,"unit":"","unit_plural":"","grams":0,"confidence":"low","note":"","kcal":0,"protein_g":0,"carbs_g":0,"fat_g":0,"fiber_g":0,"sugar_g":0,"sodium_mg":0}]}""",
            Meal.DINNER, FoodSource.TEXT,
        )
        assertEquals("Two rotis with dal", e.summary)
        assertEquals(1, e.items.size)
        val item = e.items.first()
        assertEquals("Roti", item.entry.name)
        assertEquals(Confidence.HIGH, item.confidence)
        assertEquals(0.0, item.entry.sodiumMg, 1e-9)
        assertEquals("Standard size", item.note)
        assertNull(parseMealEstimate("""{"summary":"","items":[]}""", Meal.SNACK, FoodSource.PHOTO).items.firstOrNull())
    }
}
