package dev.watchtracker.data.connectors

import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.CloudException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** Bound to one OpenWatch session. Only the Worker chooses the provider user, auth config and read tool. */
internal class ComposioClient(private val cloud: Cloud) {
    val scope = cloud.connectorScope.value
    val current: Boolean get() = scope === cloud.connectorScope.value
    val signedIn: Boolean get() = current && scope.signedIn

    private suspend fun request(action: String, toolkit: String? = null, accountId: String? = null,
        values: Map<String, String>? = null): JSONObject {
        val body = JSONObject().put("action", action)
        toolkit?.let { body.put("toolkit", it) }
        accountId?.let { body.put("accountId", it) }
        values?.let { body.put("values", JSONObject(it)) }
        return cloud.connectorRequest(scope, body)
    }

    private fun JSONObject.items(): String {
        if (optJSONArray("items") == null) invalid()
        return toString()
    }

    suspend fun healthToolkits(): List<Toolkit> =
        ComposioParse.healthToolkits(ComposioParse.toolkits(request("catalog").items()))

    suspend fun accounts(): List<ConnectedAccount> =
        ComposioParse.accounts(request("accounts").items())

    suspend fun link(toolkit: String): LinkResult {
        val result = ComposioParse.link(request("link", toolkit).toString())
        if (!HOSTED_LINK.matches(result.redirectUrl)) invalid()
        return result
    }

    suspend fun connectWithKey(toolkit: String, values: Map<String, String>): String {
        val fields = ServiceCatalog.KNOWN.singleOrNull { it.online == toolkit }?.keyFields.orEmpty()
        require(fields.isNotEmpty() && fields.all { !values[it.name].isNullOrBlank() })
        val allowed = fields.associate { it.name to values.getValue(it.name).trim() }
        return (request("connectKey", toolkit, values = allowed).opt("id") as? String)
            ?.takeIf(String::isNotBlank) ?: invalid()
    }

    suspend fun disconnect(accountId: String) {
        if (request("disconnect", accountId = accountId).opt("ok") != true) invalid()
    }

    suspend fun fetchLatest(toolkit: String, accountId: String): Pair<ToolInfo, String> {
        val reply = request("latest", toolkit, accountId)
        val tool = reply.optJSONObject("tool") ?: invalid()
        val slug = (tool.opt("slug") as? String)?.takeIf(String::isNotBlank) ?: invalid()
        val data = reply.opt("data")
        if (data !is JSONObject && data !is JSONArray) invalid()
        return ToolInfo(slug, tool.optString("name", slug), "") to data.toString()
    }

    private fun invalid(): Nothing = throw ComposioException("Invalid connector response.")

    companion object {
        private val HOSTED_LINK = Regex("https://connect[.]composio[.]dev/link/ln_[a-zA-Z0-9_-]+")

        /** Provider replies may include credentials. Only show local, allowlisted messages. */
        fun message(error: Throwable): String {
            if (error is CancellationException) throw error
            return when ((error as? CloudException)?.status) {
                401 -> "Sign in to Open Health to connect online."
                404, 409 -> "This connection needs to be linked again."
                422, 503 -> "Online linking is unavailable. Try Health Connect."
                429 -> "Please wait before connecting again."
                else -> "Couldn’t reach the service. Try again."
            }
        }
    }
}
