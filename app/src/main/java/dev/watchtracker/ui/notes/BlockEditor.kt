package dev.watchtracker.ui.notes

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Sick
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.notes.Block
import dev.watchtracker.domain.notes.BlockGroup
import dev.watchtracker.domain.notes.BlockOps
import dev.watchtracker.domain.notes.BlockScales
import dev.watchtracker.domain.notes.BlockType
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette

/**
 * Invisible first character in every block's field. Soft keyboards don't report Backspace on an
 * empty field, so deleting this sentinel is how "backspace at the start of a block" is detected.
 */
private const val SENTINEL = "​"

/** Callbacks from the editor back to the view model. */
class EditorActions(
    val onText: (Int, String) -> Unit,
    val onSplit: (Int, Int) -> Unit,
    val onBackspaceAtStart: (Int) -> Unit,
    val onSlash: (Int, BlockType) -> Unit,
    val onToggle: (Int) -> Unit,
    val onDelete: (Int) -> Unit,
    val onRate: (Int, Int) -> Unit,
)

/** Icon for a block type, shared by the block menu and the toolbar. */
internal fun BlockType.icon(): ImageVector = when (this) {
    BlockType.PARAGRAPH -> Icons.Outlined.TextFields
    BlockType.HEADING1, BlockType.HEADING2 -> Icons.Outlined.Title
    BlockType.BULLET -> Icons.AutoMirrored.Outlined.FormatListBulleted
    BlockType.NUMBERED -> Icons.Outlined.FormatListNumbered
    BlockType.CHECKLIST -> Icons.Outlined.CheckBox
    BlockType.QUOTE -> Icons.Outlined.FormatQuote
    BlockType.CALLOUT -> Icons.Outlined.Lightbulb
    BlockType.DIVIDER -> Icons.Outlined.HorizontalRule
    BlockType.MOOD -> Icons.Outlined.Mood
    BlockType.SYMPTOM -> Icons.Outlined.Sick
}

/** Calm selection colours: the default handle is a large black drop. */
@Composable
internal fun NoteSelectionColors(content: @Composable () -> Unit) {
    val colors = TextSelectionColors(handleColor = Palette.accent, backgroundColor = Palette.accent.copy(alpha = 0.22f))
    CompositionLocalProvider(LocalTextSelectionColors provides colors, content = content)
}

/**
 * Notion-style block editor: one text field per block, "/" for the block menu, markdown
 * shortcuts as you type, Enter to split and Backspace at the start to merge. [onFocused] reports
 * which block holds the cursor so the toolbar can act on it.
 */
@Composable
fun BlockEditor(
    blocks: List<Block>,
    focus: FocusRequest?,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    onFocused: (Int?) -> Unit = {},
) {
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    var focusedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focus) {
        val f = focus ?: return@LaunchedEffect
        // The field may not be attached yet (new block, or a page that just opened): retry briefly.
        repeat(20) {
            if (runCatching { requesters[f.blockId]?.requestFocus() }.isSuccess && requesters[f.blockId] != null) return@LaunchedEffect
            kotlinx.coroutines.delay(32)
        }
    }
    LaunchedEffect(focusedId, blocks) { onFocused(blocks.indexOfFirst { it.id == focusedId }.takeIf { it >= 0 }) }

    NoteSelectionColors {
        Column(modifier.fillMaxWidth()) {
            var number = 0
            blocks.forEachIndexed { index, block ->
                number = if (block.type == BlockType.NUMBERED) number + 1 else 0
                val requester = requesters.getOrPut(block.id) { FocusRequester() }
                Column(Modifier.fillMaxWidth()) {
                    BlockRow(
                        alone = blocks.size == 1,
                        block = block,
                        number = number,
                        requester = requester,
                        focus = focus?.takeIf { it.blockId == block.id },
                        onFocus = { if (it) focusedId = block.id else if (focusedId == block.id) focusedId = null },
                        onText = { actions.onText(index, it) },
                        onSplit = { actions.onSplit(index, it) },
                        onBackspaceAtStart = { actions.onBackspaceAtStart(index) },
                        onToggle = { actions.onToggle(index) },
                        onDeleteDivider = { actions.onDelete(index) },
                        onRate = { actions.onRate(index, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val query = if (focusedId == block.id) BlockOps.slashQuery(block) else null
                    AnimatedVisibility(query != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        SlashMenu(query.orEmpty()) { type -> actions.onSlash(index, type) }
                    }
                }
            }
        }
    }
}

/** Text style per block type: the Heading face for headings, the body face for everything else. */
@Composable
private fun styleFor(type: BlockType): TextStyle {
    val body = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 25.sp, color = Palette.textPrimary)
    return when (type) {
        BlockType.HEADING1 -> TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp, color = Palette.textPrimary)
        BlockType.HEADING2 -> TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.3).sp, color = Palette.textPrimary)
        BlockType.QUOTE -> body.copy(fontStyle = FontStyle.Italic, color = Palette.textPrimary.copy(alpha = 0.85f))
        else -> body
    }
}

private fun placeholderFor(type: BlockType): String = when (type) {
    BlockType.HEADING1 -> "Heading 1"
    BlockType.HEADING2 -> "Heading 2"
    BlockType.BULLET, BlockType.NUMBERED -> "List"
    BlockType.CHECKLIST -> "To-do"
    BlockType.QUOTE -> "Quote"
    BlockType.CALLOUT -> "Callout"
    BlockType.MOOD -> "What's behind it?"
    BlockType.SYMPTOM -> "Symptom, e.g. headache"
    else -> "Start writing, or type / for blocks"
}

@Composable
private fun BlockRow(
    block: Block,
    number: Int,
    requester: FocusRequester,
    focus: FocusRequest?,
    onFocus: (Boolean) -> Unit,
    onText: (String) -> Unit,
    onSplit: (Int) -> Unit,
    onBackspaceAtStart: () -> Unit,
    onToggle: () -> Unit,
    onDeleteDivider: () -> Unit,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** The only block on the page: show its hint even before it's focused. */
    alone: Boolean = false,
) {
    if (block.type == BlockType.DIVIDER) {
        Box(
            modifier
                .padding(vertical = 4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button, onClickLabel = "Remove divider", onClick = onDeleteDivider),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
        }
        return
    }

    var value by remember(block.id) { mutableStateOf(TextFieldValue(SENTINEL + block.text, TextRange(1 + block.text.length))) }
    var focused by remember { mutableStateOf(false) }
    // Keep the field in step with edits made elsewhere (merge, convert, slash, markdown).
    if (value.text != SENTINEL + block.text) {
        val cursor = (value.selection.start - 1).coerceIn(0, block.text.length)
        value = TextFieldValue(SENTINEL + block.text, TextRange(1 + cursor))
    }
    LaunchedEffect(focus) {
        val f = focus ?: return@LaunchedEffect
        val c = f.cursor.coerceIn(0, block.text.length)
        value = value.copy(selection = TextRange(1 + c))
    }

    val style = styleFor(block.type)
    val checked = block.type == BlockType.CHECKLIST && block.checked
    val field: @Composable (Modifier) -> Unit = { m ->
        BasicTextField(
            value = value,
            onValueChange = { next ->
                when {
                    !next.text.startsWith(SENTINEL) -> onBackspaceAtStart()
                    next.text.contains('\n') -> {
                        val raw = next.text.removePrefix(SENTINEL)
                        val at = raw.indexOf('\n')
                        val joined = raw.removeRange(at, at + 1)
                        if (joined != block.text) onText(joined)
                        onSplit(at)
                    }
                    else -> {
                        val sel = if (next.selection.start < 1) TextRange(1) else next.selection
                        value = next.copy(selection = sel)
                        val raw = next.text.removePrefix(SENTINEL)
                        if (raw != block.text) onText(raw)
                    }
                }
            },
            modifier = m
                .focusRequester(requester)
                .onFocusChanged {
                    focused = it.isFocused
                    onFocus(it.isFocused)
                }
                .onPreviewKeyEvent { e ->
                    // Hardware keyboards: Backspace with the cursor right after the sentinel.
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Backspace && value.selection.collapsed && value.selection.start <= 1) {
                        onBackspaceAtStart()
                        true
                    } else {
                        false
                    }
                },
            textStyle = style.copy(
                color = if (checked) Palette.textMuted else style.color,
                textDecoration = if (checked) TextDecoration.LineThrough else null,
            ),
            cursorBrush = SolidColor(Palette.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            decorationBox = { inner ->
                Box {
                    if (block.text.isEmpty() && (focused || alone || block.type != BlockType.PARAGRAPH)) {
                        Text(placeholderFor(block.type), style = style.copy(color = Palette.textMuted, fontStyle = FontStyle.Normal), maxLines = 1)
                    }
                    inner()
                }
            },
        )
    }

    val vertical = when (block.type) {
        BlockType.HEADING1 -> 10.dp
        BlockType.HEADING2 -> 8.dp
        else -> 3.dp
    }
    when (block.type) {
        BlockType.BULLET -> Row(modifier.padding(vertical = vertical)) {
            Box(Modifier.width(22.dp).height(25.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Palette.textPrimary.copy(alpha = 0.75f)))
            }
            field(Modifier.weight(1f))
        }
        BlockType.NUMBERED -> Row(modifier.padding(vertical = vertical)) {
            Text("$number.", Modifier.width(24.dp), style = style.copy(color = Palette.textSecondary))
            field(Modifier.weight(1f))
        }
        BlockType.CHECKLIST -> Row(modifier.padding(vertical = vertical), verticalAlignment = Alignment.Top) {
            CheckBox(block.checked, onToggle)
            Spacer(Modifier.width(10.dp))
            field(Modifier.weight(1f))
        }
        BlockType.QUOTE -> Row(
            modifier
                .padding(vertical = vertical)
                .drawBehind { drawLine(Palette.textPrimary.copy(alpha = 0.6f), Offset(1.5.dp.toPx(), 2.dp.toPx()), Offset(1.5.dp.toPx(), size.height - 2.dp.toPx()), 3.dp.toPx()) }
                .padding(start = 14.dp),
        ) { field(Modifier.weight(1f)) }
        BlockType.CALLOUT -> {
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier
                    .padding(vertical = 6.dp)
                    .clip(shape)
                    .background(Palette.surfaceHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Outlined.Lightbulb, null, Modifier.padding(top = 3.dp).size(18.dp), tint = Palette.textSecondary)
                Spacer(Modifier.width(10.dp))
                field(Modifier.weight(1f))
            }
        }
        BlockType.MOOD -> RatedCard(
            modifier = modifier.padding(vertical = 6.dp),
            icon = Icons.Outlined.Mood,
            label = "Mood",
            scale = BlockScales.mood,
            value = block.value,
            onRate = onRate,
            field = field,
        )
        BlockType.SYMPTOM -> RatedCard(
            modifier = modifier.padding(vertical = 6.dp),
            icon = Icons.Outlined.Sick,
            label = "Symptom",
            scale = BlockScales.severity,
            value = block.value,
            onRate = onRate,
            field = field,
            fieldFirst = true,
        )
        else -> field(modifier.padding(vertical = vertical).heightIn(min = 25.dp))
    }
}

/**
 * Mood and symptom blocks: a quiet card with a label, a segmented scale (tap again to clear) and
 * a line of text. Symptoms put the text first (what it is), then how bad.
 */
@Composable
private fun RatedCard(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    scale: List<String>,
    value: Int,
    onRate: (Int) -> Unit,
    field: @Composable (Modifier) -> Unit,
    fieldFirst: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .cardSurface(shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp), tint = Palette.textSecondary)
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            if (fieldFirst) {
                Spacer(Modifier.width(10.dp))
                field(Modifier.weight(1f))
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.chip).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            scale.forEachIndexed { i, word ->
                val active = value == i + 1
                Text(
                    word,
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) Palette.surface else Color.Transparent)
                        .then(if (active) Modifier.hairline(RoundedCornerShape(8.dp)) else Modifier)
                        .clickable(role = Role.RadioButton, onClickLabel = "$label $word") { onRate(i + 1) }
                        .padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) Palette.textPrimary else Palette.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }
        }
        if (!fieldFirst) field(Modifier.fillMaxWidth())
    }
}

@Composable
private fun CheckBox(checked: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        Modifier
            .padding(top = 3.dp)
            .size(19.dp)
            .clip(shape)
            .background(if (checked) Palette.textPrimary else Color.Transparent)
            .border(1.5.dp, if (checked) Palette.textPrimary else Palette.textMuted, shape)
            .clickable(role = Role.Checkbox, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(Icons.Filled.Check, "Done", tint = Palette.background, modifier = Modifier.size(14.dp))
    }
}

/** Block menu shown while a block holds "/query": grouped, each with an icon and a one-line description. */
@Composable
private fun SlashMenu(query: String, onPick: (BlockType) -> Unit) {
    val matches = BlockOps.slashMatches(query)
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .padding(top = 4.dp, bottom = 8.dp)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(6.dp),
    ) {
        if (matches.isEmpty()) {
            Text(
                "No matching blocks",
                Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.textMuted,
            )
        }
        var first = true
        BlockGroup.entries.forEach { group ->
            val items = matches.filter { it.group == group }
            if (items.isEmpty()) return@forEach
            Text(
                group.label,
                Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Palette.textMuted,
            )
            items.forEach { type ->
                val highlighted = first && query.isNotEmpty()
                first = false
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (highlighted) Palette.ink.copy(alpha = 0.05f) else Color.Transparent)
                        .clickable(role = Role.Button) { onPick(type) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BlockIcon(type)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type.label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
                        Text(type.description, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (type.hint.isNotEmpty()) {
                        Text(type.hint, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
                    }
                }
            }
        }
    }
}

/** Small square tile showing a block's icon; headings show their level. */
@Composable
internal fun BlockIcon(type: BlockType, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .size(size)
            .cardSurface(shape),
        contentAlignment = Alignment.Center,
    ) {
        when (type) {
            BlockType.HEADING1, BlockType.HEADING2 -> Text(
                if (type == BlockType.HEADING1) "H1" else "H2",
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 14.sp),
                color = Palette.textPrimary,
            )
            else -> Icon(type.icon(), null, Modifier.size(18.dp), tint = Palette.textPrimary)
        }
    }
}

/** A round icon button for the editor's chrome. */
@Composable
internal fun NoteIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    Box(
        modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) Palette.chip else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .pressSquish(),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (active) Palette.textPrimary else Palette.textSecondary, modifier = Modifier.size(20.dp))
    }
}
