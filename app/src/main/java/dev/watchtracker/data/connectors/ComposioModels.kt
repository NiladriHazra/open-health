package dev.watchtracker.data.connectors

import org.json.JSONArray
import org.json.JSONObject

class ComposioException(message: String) : Exception(message)

/** A service Composio can connect (e.g. Strava, Fitbit). */
data class Toolkit(
    val slug: String,
    val name: String,
    val logo: String?,
    val description: String,
    val categories: List<String>,
    /** Composio runs the OAuth app itself, so no dashboard setup is needed. */
    val composioManaged: Boolean,
    /** Number of tools Composio offers; 0 means the service can't be read yet. */
    val toolsCount: Int = 0,
    val configured: Boolean? = null,
) {
    /** Connectable without extra setup and has tools to read data with. */
    val ready: Boolean get() = configured ?: (composioManaged && toolsCount > 0)
}

data class ConnectedAccount(val id: String, val toolkitSlug: String, val status: String) {
    val active: Boolean get() = status.equals("ACTIVE", ignoreCase = true)
    val pending: Boolean get() = status.equals("INITIATED", ignoreCase = true) || status.equals("INITIALIZING", ignoreCase = true)
}

data class ToolInfo(val slug: String, val name: String, val description: String, val params: Set<String> = emptySet())

data class LinkResult(val redirectUrl: String, val connectedAccountId: String?)

/** Pure JSON parsing for Composio v3.1 responses, separate from networking so it can be tested. */
object ComposioParse {
    /** Fitness slugs worth showing even when their category doesn't say "health". */
    val FALLBACK_SLUGS = listOf(
        "strava", "exist", "google_health", "fitbit", "whoop", "oura", "garmin", "withings", "polar", "googlefit",
        "mindbody", "alltrails_mcp", "myfitnesspal", "cronometer", "peloton", "eight_sleep", "calm", "headspace", "dexcom",
    )

    /** Composio categories that hold health, fitness, food, sport and wellness services. */
    val CATEGORIES = listOf("fitness", "health-&-fitness", "healthcare", "food-&-nutrition", "sports", "sports-data")

    /** Search words for services filed elsewhere; results still have to pass the category check. */
    val SEARCHES = listOf("fitness", "health", "wellness", "sleep", "nutrition", "workout", "meditation")
    private val HEALTH_WORDS = listOf("health", "fitness", "wellness", "sport", "exercise", "workout", "sleep", "nutrition", "food", "medical")

    /** Parses a toolkit list (`items`) or a single toolkit detail object. */
    fun toolkits(json: String): List<Toolkit> {
        val root = JSONObject(json)
        val items = root.optJSONArray("items") ?: if (root.has("slug")) JSONArray().put(root) else return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val slug = o.optString("slug").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val meta = o.optJSONObject("meta") ?: JSONObject()
            val cats = meta.optJSONArray("categories") ?: JSONArray()
            val managed = (o.optJSONArray("composio_managed_auth_schemes")?.length() ?: 0) > 0
            Toolkit(
                slug = slug,
                name = o.optString("name").ifBlank { slug },
                logo = meta.optString("logo").takeIf { it.isNotBlank() && it != "null" },
                description = meta.optString("description"),
                categories = (0 until cats.length()).mapNotNull { k ->
                    when (val c = cats.opt(k)) {
                        is JSONObject -> c.optString("name").ifBlank { c.optString("id") }
                        is String -> c
                        else -> null
                    }
                },
                composioManaged = managed,
                configured = o.opt("configured") as? Boolean,
                toolsCount = meta.optInt("tools_count", 0),
            )
        }
    }

    /** Health, fitness and wellness toolkits, known fitness services first. */
    fun healthToolkits(all: List<Toolkit>): List<Toolkit> = all
        .filter { t ->
            t.slug.lowercase() in FALLBACK_SLUGS ||
                t.categories.any { c -> HEALTH_WORDS.any { c.contains(it, ignoreCase = true) } }
        }
        .distinctBy { it.slug }
        .sortedWith(compareBy({ !it.ready }, { FALLBACK_SLUGS.indexOf(it.slug.lowercase()).let { i -> if (i < 0) 99 else i } }, { it.name.lowercase() }))

    /** Serialises toolkits in the API's own list shape, so [toolkits] reads them back from the cache. */
    fun toolkitsJson(list: List<Toolkit>): String {
        val items = JSONArray()
        list.forEach { t ->
            val cats = JSONArray().also { a -> t.categories.forEach { a.put(JSONObject().put("name", it)) } }
            val meta = JSONObject()
                .put("description", t.description)
                .put("logo", t.logo ?: "")
                .put("categories", cats)
                .put("tools_count", t.toolsCount)
            items.put(
                JSONObject()
                    .put("slug", t.slug)
                    .put("name", t.name)
                    .put("configured", t.configured)
                    .put("composio_managed_auth_schemes", if (t.composioManaged) JSONArray().put("OAUTH2") else JSONArray())
                    .put("meta", meta),
            )
        }
        return JSONObject().put("items", items).toString()
    }

    fun accounts(json: String): List<ConnectedAccount> {
        val items = JSONObject(json).optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ConnectedAccount(id, o.optJSONObject("toolkit")?.optString("slug").orEmpty(), o.optString("status"))
        }
    }

    fun firstAuthConfigId(json: String): String? {
        val items = JSONObject(json).optJSONArray("items") ?: return null
        return (0 until items.length()).mapNotNull { items.optJSONObject(it) }
            .firstOrNull { it.optString("status", "ENABLED").equals("ENABLED", ignoreCase = true) }
            ?.optString("id")?.takeIf { it.isNotBlank() }
    }

    fun createdAuthConfigId(json: String): String? =
        JSONObject(json).optJSONObject("auth_config")?.optString("id")?.takeIf { it.isNotBlank() }

    fun link(json: String): LinkResult {
        val o = JSONObject(json)
        val url = o.optString("redirect_url").ifBlank { o.optString("redirectUrl") }
        if (url.isBlank()) throw ComposioException("Composio didn't return a sign-in link.")
        return LinkResult(url, o.optString("connected_account_id").takeIf { it.isNotBlank() })
    }

    fun tools(json: String): List<ToolInfo> {
        val items = JSONObject(json).optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val props = o.optJSONObject("input_parameters")?.optJSONObject("properties")
            ToolInfo(o.optString("slug"), o.optString("name"), o.optString("description"), props?.keys()?.asSequence()?.toSet().orEmpty())
        }.filter { it.slug.isNotBlank() }
    }

    /** The read tool most likely to list recent activity; sleep, heart or workout data otherwise. */
    fun pickReadTool(tools: List<ToolInfo>): ToolInfo? {
        fun score(t: ToolInfo): Int {
            val s = t.slug.uppercase()
            if (listOf("CREATE", "UPDATE", "DELETE", "UPLOAD", "STAR", "FOLLOW", "LOG_").any { it in s }) return -1
            var score = 0
            if ("LIST" in s) score += 3
            if ("GET" in s) score += 1
            if ("ACTIVIT" in s) score += 6
            if ("ATHLETE" in s && "ACTIVIT" in s) score += 2
            if (listOf("SLEEP", "HEART", "WORKOUT", "EXERCISE").any { it in s }) score += 3
            if (listOf("STREAM", "ZONE", "LAP", "KUDO", "COMMENT", "PHOTO").any { it in s }) score -= 4
            if ("BY_ID" in s || "DETAIL" in s) score -= 2
            return score
        }
        return tools.map { it to score(it) }.filter { it.second > 2 }.maxByOrNull { it.second }?.first
    }

    /** Arguments for a list tool: a generous page and roughly the last two months. */
    fun listArguments(tool: ToolInfo, nowEpochSec: Long): JSONObject = JSONObject().apply {
        if ("per_page" in tool.params) put("per_page", 100)
        if ("after" in tool.params) put("after", nowEpochSec - 60L * 86_400)
        if ("limit" in tool.params) put("limit", 100)
    }

    /** The `data` of a tool execution as JSON text, or an error. */
    fun execute(json: String): String {
        val o = JSONObject(json)
        if (!o.optBoolean("successful", false)) {
            val error = o.opt("error")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            throw ComposioException(error ?: "The service returned an error.")
        }
        return o.opt("data")?.toString() ?: "{}"
    }

    /** A short, plain reason for a key the service turned down. */
    fun keyRejection(raw: String?): String {
        val text = raw.orEmpty().lowercase()
        return when {
            listOf("401", "403", "unauthor", "forbidden", "invalid", "api key", "apikey").any { it in text } ->
                "That key or site ID wasn't accepted. Check both and try again."
            listOf("timeout", "timed out", "unavailable", "502", "503").any { it in text } ->
                "The service didn't answer. Try again in a moment."
            else -> "That didn't connect. Check the key and site ID and try again."
        }
    }

    fun error(json: String, code: Int): String = runCatching {
        when (val e = JSONObject(json).opt("error")) {
            is JSONObject -> e.optString("message").ifBlank { e.optString("slug") }
            null -> null
            else -> e.toString()
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Composio request failed (HTTP $code)."
}
