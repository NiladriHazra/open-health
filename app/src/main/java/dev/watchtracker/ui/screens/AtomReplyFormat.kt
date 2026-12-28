package dev.watchtracker.ui.screens

/** A small, non-HTML Markdown subset for chat, also used by the copy action. */
internal sealed interface ReplyBlock {
    data class Line(
        val text: String,
        val heading: Int = 0,
        val marker: String = "",
        val nested: Boolean = false,
        val quote: Boolean = false,
    ) : ReplyBlock
    data class Table(val rows: List<List<String>>) : ReplyBlock
    data class Code(val text: String) : ReplyBlock
    data class Graphic(val visual: AtomVisual?, val pending: Boolean = false) : ReplyBlock
    data object Divider : ReplyBlock
}

internal enum class ReplyStyle { BODY, STRONG, EMPHASIS, CODE }
internal data class ReplyRun(val text: String, val style: ReplyStyle = ReplyStyle.BODY)

private val headingLine = Regex("""^(#{1,6})\s+(.+)$""")
private val listLine = Regex("""^([-*+•]|\d{1,4}[.)])\s+(.+)$""")
private val tableRule = Regex(""":?-{3,}:?""")
private val tableSplit = Regex("""(?<!\\)\|""")
private val divider = Regex("""(?:-{3,}|\*{3,}|_{3,})""")
private val markup = Regex("""(`[^\n`]+`|\*\*(?=\S).+?(?<!\s)\*\*|__(?=\S).+?(?<!\s)__|(?<!\*)\*(?!\*|\s)[^*]+?(?<!\s)\*(?!\*)|(?<!\w)_(?!_|\s)[^_]+?(?<!\s)_(?!\w))""")

internal fun replyRuns(text: String): List<ReplyRun> = buildList {
    var start = 0
    for (match in markup.findAll(text)) {
        if (match.range.first > start) add(ReplyRun(text.substring(start, match.range.first)))
        val token = match.value
        val style = when {
            token.startsWith('`') -> ReplyStyle.CODE
            token.startsWith("**") || token.startsWith("__") -> ReplyStyle.STRONG
            else -> ReplyStyle.EMPHASIS
        }
        val width = if (style == ReplyStyle.STRONG) 2 else 1
        add(ReplyRun(token.substring(width, token.length - width), style))
        start = match.range.last + 1
    }
    if (start < text.length) add(ReplyRun(text.substring(start)))
}

private fun cells(line: String): List<String> = line.trim().removePrefix("|").removeSuffix("|")
    .split(tableSplit).map { it.trim().replace("\\|", "|") }

internal fun replyBlocks(text: String): List<ReplyBlock> = parseReplyBlocks(text, 0, null)

/**
 * A stream can still turn the previous line into a table header, or complete a partial row.
 * Reparse those last two blocks, retaining earlier blocks by identity. Code fences and tables
 * have one start offset per whole block, so a token never starts parsing in the middle of one.
 */
internal class StreamingReply {
    private var previous = ""
    private var blocks = emptyList<ReplyBlock>()
    private val offsets = mutableListOf<Int>()

    fun parse(text: String): List<ReplyBlock> {
        if (text == previous) return blocks
        val keep = if (text.startsWith(previous)) (blocks.size - 2).coerceAtLeast(0) else 0
        val start = if (keep == 0) 0 else offsets[keep]
        offsets.subList(keep, offsets.size).clear()
        val graphics = blocks.subList(0, keep).count { it is ReplyBlock.Graphic }
        val suffix = parseReplyBlocks(text.substring(start), graphics) { offsets.add(start + it) }
        blocks = if (keep == 0) suffix else blocks.subList(0, keep) + suffix
        previous = text
        return blocks
    }
}

private fun parseReplyBlocks(text: String, previousGraphics: Int, recordOffset: ((Int) -> Unit)?): List<ReplyBlock> = buildList {
    val lines = text.lines()
    var graphics = previousGraphics
    var index = 0
    var offset = 0
    var counted = 0
    while (index < lines.size) {
        val raw = lines[index++]
        val line = raw.trim()
        if (line.isBlank()) continue
        if (recordOffset != null) {
            while (counted < index - 1) {
                offset += lines[counted++].length
                if (text.getOrNull(offset) == '\r') offset++
                if (text.getOrNull(offset) == '\n') offset++
            }
            recordOffset(offset)
        }
        if (line.startsWith("```")) {
            val start = index
            while (index < lines.size && !lines[index].trim().startsWith("```")) index++
            val language = line.drop(3).trim().lowercase()
            if (language == "chart" || language == "sketch") {
                val closed = lines.getOrNull(index)?.trim() == "```"
                val pending = recordOffset != null && index == lines.size
                val visual = if (++graphics <= 2 && closed) {
                    parseAtomVisual(language, lines.subList(start, index).joinToString("\n"))
                } else null
                add(ReplyBlock.Graphic(visual, pending))
            } else {
                add(ReplyBlock.Code(lines.subList(start, index).joinToString("\n")))
            }
            if (index < lines.size) index++
            continue
        }
        if ('|' in line && index < lines.size) {
            val header = cells(line)
            val rule = cells(lines[index])
            if (header.size >= 2 && rule.size == header.size && rule.all(tableRule::matches)) {
                index++
                val rows = mutableListOf(header)
                while (index < lines.size && '|' in lines[index]) {
                    val row = cells(lines[index])
                    if (row.size != header.size) break // Do not swallow a partial streaming row.
                    rows.add(row)
                    index++
                }
                add(ReplyBlock.Table(rows))
                continue
            }
        }
        val first = line.first()
        val heading = if (first == '#') headingLine.matchEntire(line) else null
        val item = if (first in "-*+•" || first.isDigit()) listLine.matchEntire(line) else null
        when {
            heading != null -> add(ReplyBlock.Line(heading.groupValues[2], heading = heading.groupValues[1].length))
            first in "-*_" && divider.matches(line) -> add(ReplyBlock.Divider)
            item != null -> {
                val marker = item.groupValues[1].takeIf { it.first().isDigit() } ?: "•"
                add(ReplyBlock.Line(item.groupValues[2], marker = marker, nested = raw.startsWith("  ") || raw.startsWith('\t')))
            }
            line.startsWith("> ") -> add(ReplyBlock.Line(line.drop(2), quote = true))
            else -> add(ReplyBlock.Line(line))
        }
    }
}

internal fun copyReply(text: String): String {
    fun plain(value: String) = replyRuns(value).joinToString("") { it.text }
    return replyBlocks(text).joinToString("\n") { block ->
        when (block) {
            is ReplyBlock.Line -> (if (block.nested) "  " else "") +
                (if (block.marker.isEmpty()) "" else "${block.marker} ") + plain(block.text)
            is ReplyBlock.Table -> block.rows.joinToString("\n") { row -> row.joinToString("\t") { plain(it) } }
            is ReplyBlock.Graphic -> block.visual?.plain ?: "Visual unavailable"
            is ReplyBlock.Code -> block.text
            ReplyBlock.Divider -> ""
        }
    }
}
