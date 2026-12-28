package dev.watchtracker.domain.notes

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** Which part of the block menu a block type sits in. */
enum class BlockGroup(val label: String) { BASIC("Basic blocks"), HEALTH("Health") }

/** Kinds of block a note is made of, Notion style. */
enum class BlockType(val label: String, val hint: String, val description: String, val keywords: String, val group: BlockGroup = BlockGroup.BASIC) {
    PARAGRAPH("Text", "", "Plain text, the way you would type it", "text paragraph body plain"),
    HEADING1("Heading 1", "#", "A big section heading", "heading h1 title"),
    HEADING2("Heading 2", "##", "A smaller section heading", "heading h2 subtitle section"),
    BULLET("Bulleted list", "-", "A simple bulleted list", "bullet list unordered"),
    NUMBERED("Numbered list", "1.", "A list with numbering", "numbered list ordered"),
    CHECKLIST("To-do", "[ ]", "Track tasks with a checkbox", "todo task check checkbox"),
    QUOTE("Quote", ">", "Set a line apart", "quote blockquote"),
    CALLOUT("Callout", "!", "Make something stand out", "callout note tip info"),
    DIVIDER("Divider", "---", "Split the page into parts", "divider line separator hr"),
    MOOD("Mood", "", "Rate how you feel from 1 to 5", "mood feeling emotion rating", BlockGroup.HEALTH),
    SYMPTOM("Symptom", "", "Note a symptom and how bad it is", "symptom pain sick headache severity", BlockGroup.HEALTH);

    /** Lists continue onto the next line when you press Enter; everything else becomes text. */
    val continuesOnEnter: Boolean get() = this == BULLET || this == NUMBERED || this == CHECKLIST

    /** Blocks that carry a rating in [Block.value]. */
    val rated: Boolean get() = this == MOOD || this == SYMPTOM
}

/** Words for the 1 to 5 mood scale and the 1 to 3 symptom severity. */
object BlockScales {
    val mood = listOf("Awful", "Low", "Okay", "Good", "Great")
    val severity = listOf("Mild", "Moderate", "Severe")
}

data class Block(
    val id: String = UUID.randomUUID().toString(),
    val type: BlockType = BlockType.PARAGRAPH,
    val text: String = "",
    val checked: Boolean = false,
    /** Mood 1 to 5 or symptom severity 1 to 3; 0 when not set. */
    val value: Int = 0,
) {
    val isBlank: Boolean get() = text.isBlank() && type != BlockType.DIVIDER && value == 0

    val isHeading: Boolean get() = type == BlockType.HEADING1 || type == BlockType.HEADING2
}

/**
 * A note. There is one kind: every note is a page. The page for a day ("today's page") is just a
 * page with the stable id from [NoteDoc.dailyId] and the date as its title, created on demand.
 */
data class NoteDoc(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    /** The day the page is about: the day it was started (used for Atom's read and the list). */
    val date: LocalDate = LocalDate.now(),
    val blocks: List<Block> = listOf(Block()),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val pinned: Boolean = false,
) {
    /** Plain text of the page, one block per line, for search and AI parsing. */
    fun plainText(): String = buildString {
        if (title.isNotBlank()) appendLine(title)
        append(bodyText())
    }.trim()

    /** The blocks as plain text, without the title. */
    fun bodyText(): String = buildString {
        var n = 0
        blocks.forEach { b ->
            n = if (b.type == BlockType.NUMBERED) n + 1 else 0
            val line = when (b.type) {
                BlockType.BULLET -> "- ${b.text}"
                BlockType.NUMBERED -> "$n. ${b.text}"
                BlockType.CHECKLIST -> "[${if (b.checked) "x" else " "}] ${b.text}"
                BlockType.HEADING1 -> "# ${b.text}"
                BlockType.HEADING2 -> "## ${b.text}"
                BlockType.QUOTE -> "> ${b.text}"
                BlockType.CALLOUT -> "! ${b.text}"
                BlockType.DIVIDER -> "---"
                BlockType.PARAGRAPH -> b.text
                BlockType.MOOD -> buildString {
                    append("Mood:")
                    BlockScales.mood.getOrNull(b.value - 1)?.let { append(" $it (${b.value}/5).") }
                    if (b.text.isNotBlank()) append(" ${b.text}")
                }
                BlockType.SYMPTOM -> buildString {
                    append("Symptom: ${b.text}")
                    BlockScales.severity.getOrNull(b.value - 1)?.let { append(" (${it.lowercase()})") }
                }
            }
            appendLine(line)
        }
    }.trim()

    /** First line of real writing, for list previews. */
    val preview: String
        get() = (
            blocks.firstOrNull { !it.isBlank && it.type != BlockType.DIVIDER && !it.isHeading }
                ?: blocks.firstOrNull { !it.isBlank && it.type != BlockType.DIVIDER }
            )?.let { b ->
            when (b.type) {
                BlockType.MOOD -> listOfNotNull(BlockScales.mood.getOrNull(b.value - 1)?.let { "Mood: ${it.lowercase()}" }, b.text.takeIf { it.isNotBlank() }).joinToString(". ")
                BlockType.SYMPTOM -> b.text.ifBlank { "Symptom" } + (BlockScales.severity.getOrNull(b.value - 1)?.let { ", ${it.lowercase()}" } ?: "")
                else -> b.text
            }
        }.orEmpty().lineSequence().firstOrNull().orEmpty().trim()

    /** True when nothing has been written in the blocks. */
    val hasNoContent: Boolean get() = blocks.all { it.isBlank }

    /** The page for a day, as opposed to one the user started themselves. */
    val isDaily: Boolean get() = id == dailyId(date)

    /**
     * Nothing worth keeping: nothing written beyond headings, and no title of the user's own (a
     * day's date or a template's name don't count). An untouched template page is empty.
     */
    val isEmpty: Boolean
        get() = blocks.all { it.isBlank || it.isHeading } &&
            (title.isBlank() || (isDaily && title == dailyTitle(date)) || NoteTemplate.entries.any { it.label == title })

    companion object {
        private val dailyFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US)

        /** Stable id of the page for [date], so the same day always opens the same page. */
        fun dailyId(date: LocalDate) = "day-$date"

        /** Title of the page for a day, e.g. "Friday, 9 October 2026". */
        fun dailyTitle(date: LocalDate): String = dailyFormat.format(date)

        /** A fresh page for [date] (not saved until something is written). */
        fun daily(date: LocalDate, now: Long = System.currentTimeMillis()) =
            NoteDoc(id = dailyId(date), title = dailyTitle(date), date = date, createdAt = now, updatedAt = now)
    }
}

/** Result of an edit: the new blocks, which block should hold focus, and where its cursor goes. */
data class EditResult(val blocks: List<Block>, val focus: Int, val cursor: Int)

/** Pure block-editing operations; the editor UI only calls these. */
object BlockOps {
    private val shortcuts = listOf(
        "## " to BlockType.HEADING2,
        "# " to BlockType.HEADING1,
        "[] " to BlockType.CHECKLIST,
        "[ ] " to BlockType.CHECKLIST,
        "- " to BlockType.BULLET,
        "* " to BlockType.BULLET,
        "1. " to BlockType.NUMBERED,
        "> " to BlockType.QUOTE,
        "! " to BlockType.CALLOUT,
    )

    /** Enter at [cursor]: splits the block; an empty list item turns back into text instead. */
    fun split(blocks: List<Block>, index: Int, cursor: Int): EditResult {
        val block = blocks[index]
        if (block.type.continuesOnEnter && block.text.isEmpty()) {
            return EditResult(blocks.replace(index, block.copy(type = BlockType.PARAGRAPH, checked = false)), index, 0)
        }
        val at = cursor.coerceIn(0, block.text.length)
        val head = block.copy(text = block.text.substring(0, at))
        val nextType = if (block.type.continuesOnEnter) block.type else BlockType.PARAGRAPH
        val tail = Block(type = nextType, text = block.text.substring(at))
        val out = blocks.toMutableList().apply {
            set(index, head)
            add(index + 1, tail)
        }
        return EditResult(out, index + 1, 0)
    }

    /**
     * Backspace at the start of a block: a styled block first turns back into text; plain text
     * merges into the block above (or a divider above is removed).
     */
    fun backspaceAtStart(blocks: List<Block>, index: Int): EditResult {
        val block = blocks[index]
        if (block.type != BlockType.PARAGRAPH && block.type != BlockType.DIVIDER) {
            return EditResult(blocks.replace(index, block.copy(type = BlockType.PARAGRAPH, checked = false, value = 0)), index, 0)
        }
        if (index == 0) return EditResult(blocks, 0, 0)
        val above = blocks[index - 1]
        if (above.type == BlockType.DIVIDER) {
            return EditResult(blocks.toMutableList().apply { removeAt(index - 1) }, index - 1, 0)
        }
        val merged = above.copy(text = above.text + block.text)
        val out = blocks.toMutableList().apply {
            set(index - 1, merged)
            removeAt(index)
        }
        return EditResult(out, index - 1, above.text.length)
    }

    /** Changes a block's type, keeping its text (a divider has none, so it opens a text block under it). */
    fun convert(blocks: List<Block>, index: Int, type: BlockType): EditResult {
        val block = blocks[index]
        if (type == BlockType.DIVIDER) {
            val out = blocks.toMutableList().apply {
                set(index, Block(id = block.id, type = BlockType.DIVIDER))
                add(index + 1, Block(text = block.text))
            }
            return EditResult(out, index + 1, block.text.length)
        }
        val converted = block.copy(
            type = type,
            checked = block.checked && type == BlockType.CHECKLIST,
            value = if (type == block.type) block.value else 0,
        )
        return EditResult(blocks.replace(index, converted), index, block.text.length)
    }

    /** Applies a markdown shortcut typed at the start of a text block ("# ", "- ", "[] ", "> "). */
    fun markdown(block: Block): Block? {
        if (block.type != BlockType.PARAGRAPH) return null
        if (block.text == "---") return Block(id = block.id, type = BlockType.DIVIDER)
        val (prefix, type) = shortcuts.firstOrNull { block.text.startsWith(it.first) } ?: return null
        return block.copy(type = type, text = block.text.removePrefix(prefix))
    }

    /** The "/" query when a text block holds only a slash command, else null. */
    fun slashQuery(block: Block): String? {
        val t = block.text
        if (!t.startsWith("/") || t.contains('\n') || t.length > 25) return null
        return t.drop(1)
    }

    /** Block types matching a slash query, best first. */
    fun slashMatches(query: String): List<BlockType> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return BlockType.entries
        return BlockType.entries
            .filter { it.label.lowercase().contains(q) || it.keywords.contains(q) }
            .sortedBy { if (it.label.lowercase().startsWith(q)) 0 else 1 }
    }

    /** Puts a fresh block holding "/" after [index] (or turns an empty text block into one) so the block menu opens. */
    fun openSlash(blocks: List<Block>, index: Int): EditResult {
        val block = blocks.getOrNull(index) ?: return EditResult(blocks + Block(text = "/"), blocks.size, 1)
        if (block.type == BlockType.PARAGRAPH && block.text.isEmpty()) {
            return EditResult(blocks.replace(index, block.copy(text = "/")), index, 1)
        }
        val out = blocks.toMutableList().apply { add(index + 1, Block(text = "/")) }
        return EditResult(out, index + 1, 1)
    }

    /** Sets a mood or symptom rating; tapping the current value clears it. */
    fun rate(blocks: List<Block>, index: Int, value: Int): List<Block> {
        val b = blocks[index]
        return blocks.replace(index, b.copy(value = if (b.value == value) 0 else value))
    }

    fun move(blocks: List<Block>, from: Int, to: Int): List<Block> {
        if (from == to || from !in blocks.indices) return blocks
        val out = blocks.toMutableList()
        val b = out.removeAt(from)
        out.add(to.coerceIn(0, out.size), b)
        return out
    }

    fun delete(blocks: List<Block>, index: Int): List<Block> =
        blocks.toMutableList().apply { removeAt(index) }.ifEmpty { listOf(Block()) }

    private fun List<Block>.replace(index: Int, block: Block) = toMutableList().apply { set(index, block) }
}
