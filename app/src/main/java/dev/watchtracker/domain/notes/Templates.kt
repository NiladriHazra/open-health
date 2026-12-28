package dev.watchtracker.domain.notes

/** Starting points for a new page: a title and a few structured blocks to fill in. */
enum class NoteTemplate(val label: String, val description: String) {
    DAILY_REFLECTION("Daily reflection", "Mood, sleep, wins and what drained you"),
    SYMPTOM_LOG("Symptom log", "What you feel, how bad, and what helped"),
    WORKOUT("Workout notes", "Sets, how it felt, and what to change"),
    MEALS("Meal notes", "What you ate and drank through the day"),
    DOCTOR_VISIT("Doctor visit", "Questions to ask and what you were told");

    /** The blocks this template adds. */
    fun blocks(): List<Block> = when (this) {
        DAILY_REFLECTION -> listOf(
            Block(type = BlockType.MOOD),
            Block(type = BlockType.HEADING2, text = "How I slept"),
            Block(),
            Block(type = BlockType.HEADING2, text = "What went well"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "What drained me"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "Tomorrow"),
            Block(type = BlockType.CHECKLIST),
        )
        SYMPTOM_LOG -> listOf(
            Block(type = BlockType.SYMPTOM),
            Block(type = BlockType.HEADING2, text = "When it started"),
            Block(),
            Block(type = BlockType.HEADING2, text = "Possible triggers"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "What helped"),
            Block(type = BlockType.BULLET),
        )
        WORKOUT -> listOf(
            Block(type = BlockType.HEADING2, text = "Session"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "How it felt"),
            Block(type = BlockType.MOOD),
            Block(type = BlockType.HEADING2, text = "Next time"),
            Block(type = BlockType.CHECKLIST),
        )
        MEALS -> listOf(
            Block(type = BlockType.HEADING2, text = "Breakfast"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "Lunch"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "Dinner"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "Snacks and drinks"),
            Block(type = BlockType.BULLET),
        )
        DOCTOR_VISIT -> listOf(
            Block(type = BlockType.HEADING2, text = "Why I went"),
            Block(),
            Block(type = BlockType.HEADING2, text = "Questions to ask"),
            Block(type = BlockType.CHECKLIST),
            Block(type = BlockType.HEADING2, text = "What the doctor said"),
            Block(type = BlockType.BULLET),
            Block(type = BlockType.HEADING2, text = "Medicines and follow-up"),
            Block(type = BlockType.CHECKLIST),
        )
    }

    /**
     * Applies the template to [doc]: its blocks replace the empty ones, and a page without a title
     * of its own takes the template's name (a day's page keeps its date).
     */
    fun applyTo(doc: NoteDoc): NoteDoc {
        val kept = doc.blocks.filterNot { it.isBlank }
        val title = if (doc.title.isBlank()) label else doc.title
        return doc.copy(title = title, blocks = kept + blocks())
    }
}
