package dev.watchtracker.data.buddy

import dev.watchtracker.domain.buddy.BuddyDetail
import dev.watchtracker.domain.buddy.BuddyPersona
import dev.watchtracker.domain.buddy.BuddyPersonality
import dev.watchtracker.domain.buddy.BuddyTone
import org.json.JSONObject

internal fun BuddyPersonality.toJson(): JSONObject = JSONObject()
    .put("persona", persona.name)
    .put("tone", tone.name)
    .put("detail", detail.name)
    .put("custom", custom.take(BuddyPersonality.MAX_CUSTOM_LENGTH))

internal fun decodePersonality(row: JSONObject): BuddyPersonality {
    val defaults = BuddyPersonality.fromInstructions(row.optString("instructions"))
    val values = row.optJSONObject("personality") ?: return defaults
    return BuddyPersonality(
        tone = BuddyTone.entries.firstOrNull { it.name == values.optString("tone") } ?: defaults.tone,
        detail = BuddyDetail.entries.firstOrNull { it.name == values.optString("detail") } ?: defaults.detail,
        custom = (values.opt("custom") as? String).orEmpty().take(BuddyPersonality.MAX_CUSTOM_LENGTH),
        persona = BuddyPersona.entries.firstOrNull { it.name == values.optString("persona") } ?: defaults.persona,
    )
}
