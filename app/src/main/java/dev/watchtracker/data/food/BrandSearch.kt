package dev.watchtracker.data.food

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal sealed interface BrandResult {
    data class Matches(val products: List<Product>, val more: Boolean) : BrandResult
    data object Unavailable : BrandResult
    data object Limited : BrandResult
}

/** Explicit searches only, never typeahead. Open Food Facts allows 10 searches per minute per IP. */
internal class SearchWindow {
    private val recent = ArrayDeque<Long>()
    @Synchronized fun reserve(nowMs: Long): Boolean {
        while (recent.isNotEmpty() && nowMs - recent.first() >= 60_000) recent.removeFirst()
        if (recent.size >= 10) return false
        recent.addLast(nowMs)
        return true
    }
}

internal object BrandSearch {
    private val window = SearchWindow()
    private const val FIELDS = "code,product_name,brands,nutriments,serving_size,serving_quantity,quantity"

    // Only the search text typed in the Products tab and the page number leave the device.
    internal fun url(query: String, page: Int): URL {
        require(query.trim().length in 2..80 && page > 0)
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return URL("https://search.openfoodfacts.org/search?q=$q&langs=en&page_size=20&page=$page&fields=$FIELDS")
    }

    suspend fun search(query: String, page: Int): BrandResult = withContext(Dispatchers.IO) {
        if (!window.reserve(System.nanoTime() / 1_000_000)) return@withContext BrandResult.Limited
        try {
            val connection = url(query, page).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 6_000
                connection.readTimeout = 10_000
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "OpenHealth/0.1 (https://github.com/NiladriHazra/open-health)")
                when (connection.responseCode) {
                    429 -> BrandResult.Limited
                    200 -> {
                        val body = ByteArrayOutputStream()
                        connection.inputStream.use { stream ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = stream.read(buffer)
                                if (n < 0) break
                                if (body.size() + n > 1_000_000) return@withContext BrandResult.Unavailable
                                body.write(buffer, 0, n)
                            }
                        }
                        parse(JSONObject(body.toString("UTF-8")))
                    }
                    else -> BrandResult.Unavailable
                }
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            BrandResult.Unavailable
        } catch (_: org.json.JSONException) {
            BrandResult.Unavailable
        }
    }

    internal fun parse(response: JSONObject): BrandResult {
        val hits = response.optJSONArray("hits") ?: return BrandResult.Unavailable
        if (response.optBoolean("timed_out")) return BrandResult.Unavailable
        val products = buildList {
            for (i in 0 until hits.length()) {
                val hit = hits.optJSONObject(i) ?: continue
                val code = hit.opt("code") as? String ?: continue
                if (code.length !in 4..18 || !code.all { it in '0'..'9' }) continue
                val name = (hit.opt("product_name") as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val brand = hit.optJSONArray("brands")?.optString(0)?.substringAfter(':')
                    ?.replace('-', ' ')?.trim()?.takeIf { it.isNotEmpty() }
                    ?.replaceFirstChar { it.uppercase() }
                val product = OpenFoodFacts.parse(code, hit) ?: continue
                if (!product.hasUsableNutrition()) continue
                add(product.copy(name = name.take(100), brand = brand?.take(60)))
            }
        }.distinctBy { it.barcode }
        return BrandResult.Matches(products, response.optInt("page_count") > response.optInt("page", 1))
    }
}

internal fun Product.hasUsableNutrition() =
    servingGrams in .01..100_000.0 && kcal100 in 0.0..1_000.0 &&
        listOf(fat100, carbs100, protein100, sugar100, fiber100).all { it in 0.0..100.0 } &&
        sodiumMg100 in 0.0..100_000.0
