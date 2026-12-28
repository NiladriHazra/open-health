package dev.watchtracker.data.food

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BrandSearchTest {
    @Test fun nameQueryCantOverrideFieldsOrPageAndPreservesUnicode() {
        val url = BrandSearch.url("  café &page=9  ", 2)
        assertEquals("https", url.protocol)
        assertEquals("search.openfoodfacts.org", url.host)
        assertTrue(url.query.startsWith("q=caf%C3%A9+%26page%3D9&"))
        assertTrue(url.query.contains("&page=2&"))
        assertTrue(runCatching { BrandSearch.url(" ", 1) }.isFailure)
        assertTrue(runCatching { BrandSearch.url("ab", 0) }.isFailure)
    }

    @Test fun resultsKeepDistinctBarcodesAndSkipEmptyOrImpossibleLabels() {
        val result = BrandSearch.parse(JSONObject("""{
            "page_count": 3, "page": 2,
            "hits": [
                {"code":"000100","product_name":"Oats","brands":["xx:brand-name"],"serving_quantity":40,
                 "nutriments":{"energy-kcal_100g":300,"iron_100g":0.005}},
                {"code":"000100","product_name":"Oats","nutriments":{"energy-kcal_100g":300}},
                {"code":"000101","product_name":"Oats","nutriments":{}},
                {"code":"000102","product_name":"Oats","nutriments":{"fat_100g":140}},
                {"code":"000103","product_name":"Tea","nutriments":{"energy-kcal_100g":0}}
            ]}""")) as BrandResult.Matches
        assertTrue(result.more)
        assertEquals(listOf("000100", "000103"), result.products.map { it.barcode })
        val selection = result.products.map { Portion.of(it, Meal.SNACK) }
        val logged = selection.map { it.entry(Meal.LUNCH) }
        assertEquals("Brand name Oats", logged.first().name)
        assertEquals("1 serving (40 g)", logged.first().portion)
        assertEquals(120.0, FoodTotals.of(logged).kcal, 0.0)
        assertEquals(2.0, Nutrient.IRON.total(logged, emptyList()), 1e-9)
        assertTrue(logged.all { it.meal == Meal.LUNCH })
    }

    @Test fun distinguishesMalformedResponsesAndEmptyResults() {
        assertEquals(BrandResult.Unavailable, BrandSearch.parse(JSONObject()))
        assertEquals(BrandResult.Unavailable, BrandSearch.parse(JSONObject("""{"timed_out":true,"hits":[]}""")))
        assertEquals(BrandResult.Matches(emptyList(), false), BrandSearch.parse(JSONObject("""{"hits":[]}""")))
    }

    @Test fun honorsRollingSearchLimit() {
        val limit = SearchWindow()
        repeat(10) { assertTrue(limit.reserve(1_000L * it)) }
        assertFalse(limit.reserve(59_999L))
        assertTrue(limit.reserve(60_000L))
        assertFalse(limit.reserve(60_001L))
    }
}
