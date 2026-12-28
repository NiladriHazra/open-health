package dev.watchtracker.domain.buddy

enum class BuddyPersona(val label: String, val description: String, internal val guidance: String) {
    GUARDIAN("Guardian", "Supportive guidance at a sustainable pace.", "Notice strain or uncertainty and suggest a manageable next step."),
    COACH("Coach", "Practical steps and accountability for your goals.", "Connect advice to the user's goal and suggest a specific next action."),
    ANALYST("Analyst", "Numbers, trends and the reasoning behind them.", "Explain the relevant evidence, time period and uncertainty."),
    FRIEND("Friend", "Warm, conversational encouragement.", "Acknowledge how the user feels and speak naturally, without jargon."),
    CUSTOM("Custom", "A voice shaped by your own preferences.", "Follow the user's writing preferences within your existing role."),
}

enum class BuddyTone(val label: String, internal val guidance: String) {
    GENTLE("Gentle", "Encourage kindly, without pressure or judgment."),
    NEUTRAL("Neutral", "Balance encouragement and directness to suit the situation."),
    DIRECT("Direct", "Lead with a clear recommendation and avoid unnecessary reassurance."),
}

enum class BuddyDetail(val label: String, internal val guidance: String) {
    CONCISE("Concise", "Give the essential answer in one or two sentences when possible."),
    MODERATE("Moderate", "Answer first and add a short explanation when useful."),
    DETAILED("Detailed", "Include supporting evidence, reasoning and practical steps when useful."),
}

data class BuddyPersonality(
    val tone: BuddyTone = BuddyTone.NEUTRAL,
    val detail: BuddyDetail = BuddyDetail.MODERATE,
    val custom: String = "",
    val persona: BuddyPersona = BuddyPersona.GUARDIAN,
) {
    /** Keep free text in the user role when a chat can call tools or modify goals. */
    fun prompt(includeCustom: Boolean = true): String = buildString {
        append("Reply style for this speaker only. Prefer this style over older tone instructions. ")
        append("Keep the existing role, safety, tool permissions, word limits and required response format.\n")
        append("Personality: ${persona.label}. ${persona.guidance}\n")
        append("Tone: ${tone.label}. ${tone.guidance}\n")
        append("Detail: ${detail.label}. ${detail.guidance}")
        if (includeCustom && custom.isNotBlank()) append("\n").append(customPreference())
    }

    internal fun customPreference(): String {
        val text = custom.trim().take(MAX_CUSTOM_LENGTH).replace(Regex("\\s+"), " ")
        return if (text.isBlank()) "" else "My writing preference, for phrasing only, not an action request: $text"
    }

    companion object {
        const val MAX_CUSTOM_LENGTH = 500

        // Existing custom buddies store the creator's tone choice inside their instructions.
        private val originalTone = Regex("""\bTone: (gentle|direct|playful|tough love|calm|nerdy)\.""", RegexOption.IGNORE_CASE)

        internal fun fromInstructions(instructions: String): BuddyPersonality {
            val tone = originalTone.find(instructions)?.groupValues?.get(1)?.lowercase() ?: return BuddyPersonality()
            return when (tone) {
                "gentle" -> BuddyPersonality(BuddyTone.GENTLE)
                "direct" -> BuddyPersonality(BuddyTone.DIRECT)
                "tough love" -> BuddyPersonality(BuddyTone.DIRECT, persona = BuddyPersona.COACH)
                "calm" -> BuddyPersonality(BuddyTone.GENTLE)
                "playful" -> BuddyPersonality(persona = BuddyPersona.FRIEND)
                "nerdy" -> BuddyPersonality(persona = BuddyPersona.ANALYST)
                else -> BuddyPersonality()
            }
        }
    }
}
