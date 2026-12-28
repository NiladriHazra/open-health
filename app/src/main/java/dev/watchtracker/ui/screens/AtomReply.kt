package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.ThinkingDots
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Palette

private val replyBody = TextStyle(
    fontFamily = Body, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp, fontFeatureSettings = "tnum",
)

@Composable
private fun styledReply(text: String): AnnotatedString {
    val codeBackground = Palette.surfaceHigh
    return remember(text, codeBackground) {
        if (text.none { it == '*' || it == '_' || it == '`' }) AnnotatedString(text)
        else formatReply(text, codeBackground)
    }
}

private fun formatReply(text: String, codeBackground: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
    for (run in replyRuns(text)) when (run.style) {
        ReplyStyle.BODY -> append(run.text)
        ReplyStyle.STRONG -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(run.text) }
        ReplyStyle.EMPHASIS -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(run.text) }
        ReplyStyle.CODE -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, background = codeBackground)) { append(run.text) }
    }
}

@Composable
internal fun AgentMarkdown(text: String, caret: Boolean, tint: Color = Palette.accent) {
    val stream = if (caret) remember { StreamingReply() } else null
    val blocks = remember(text, stream) { stream?.parse(text) ?: replyBlocks(text) }
    SelectionContainer {
        Column(Modifier.fillMaxWidth()) {
            blocks.forEachIndexed { i, block ->
                val previous = blocks.getOrNull(i - 1) as? ReplyBlock.Line
                if (i > 0) {
                    val gap = when {
                        block is ReplyBlock.Line && block.heading > 0 -> 16.dp
                        previous != null && previous.heading > 0 -> 5.dp
                        block is ReplyBlock.Line && block.marker.isNotEmpty() && previous?.marker?.isNotEmpty() == true -> 5.dp
                        else -> 12.dp
                    }
                    Spacer(Modifier.height(gap))
                }
                when (block) {
                    is ReplyBlock.Line -> ReplyLine(block, caret && i == blocks.lastIndex, tint)
                    is ReplyBlock.Table -> ReplyTable(block)
                    is ReplyBlock.Graphic -> DisableSelection {
                        when {
                            block.visual != null -> AtomGraphic(block.visual, tint)
                            block.pending -> ThinkingDots(label = "Drawing")
                            else -> Text("Visual unavailable", style = replyBody, color = Palette.textSecondary)
                        }
                    }
                    is ReplyBlock.Code -> Text(
                        block.text, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface)
                            .horizontalScroll(rememberScrollState()).padding(12.dp),
                        style = replyBody.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                        color = Palette.textPrimary,
                    )
                    ReplyBlock.Divider -> Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
                }
            }
        }
    }
}

@Composable
private fun ReplyLine(line: ReplyBlock.Line, caret: Boolean, tint: Color) {
    Row(
        Modifier.padding(start = if (line.nested) 18.dp else 0.dp).then(
            if (line.quote) Modifier.clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = .11f)).padding(12.dp)
            else Modifier
        ),
        verticalAlignment = Alignment.Top,
    ) {
        if (line.marker.isNotEmpty()) {
            Text(line.marker, Modifier.widthIn(min = 15.dp).padding(end = 5.dp),
                style = replyBody.copy(fontWeight = FontWeight.Medium), color = Palette.textPrimary)
        }
        val style = if (line.heading == 0) replyBody else replyBody.copy(
            fontSize = if (line.heading <= 2) 20.sp else 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
        )
        Text(styledReply(line.text), Modifier.weight(1f, fill = false), style = style, color = Palette.textPrimary)
        if (caret && dev.watchtracker.ui.buddies.LocalBuddyMotion.current) {
            val cursorAlpha = if (rememberReduceMotion()) null else {
                val blink = rememberInfiniteTransition(label = "typing")
                blink.animateFloat(1f, 0.15f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "cursor")
            }
            Box(Modifier.align(Alignment.Bottom).padding(start = 2.dp, bottom = 4.dp).size(3.dp, 15.dp)
                .graphicsLayer { alpha = cursorAlpha?.value ?: 1f }.background(tint, RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun ReplyTable(table: ReplyBlock.Table) {
    val shape = RoundedCornerShape(14.dp)
    val wide = table.rows.first().size > 3
    Box(Modifier.fillMaxWidth().cardSurface(shape)) {
        Column(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) {
            table.rows.forEachIndexed { index, row ->
                val header = index == 0
                Row(if (header) Modifier.background(Palette.surfaceHigh) else Modifier) {
                    row.forEachIndexed { column, value ->
                        val width = if (wide) Modifier.width(132.dp) else Modifier.weight(if (column == 0) 1.2f else 1f)
                        Text(styledReply(value), width.padding(horizontal = 10.dp, vertical = 9.dp),
                            color = Palette.textPrimary, style = replyBody.copy(fontSize = 14.sp, lineHeight = 19.sp,
                                fontWeight = if (header) FontWeight.Bold else FontWeight.Medium))
                    }
                }
                if (index < table.rows.lastIndex) {
                    val width = if (wide) Modifier.width(132.dp * row.size.toFloat()) else Modifier.fillMaxWidth()
                    Box(width.height(1.dp).background(Palette.divider))
                }
            }
        }
    }
}
