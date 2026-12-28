package dev.watchtracker.ui.notes

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Sick
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.shapes.Capsule
import dev.watchtracker.data.notes.PendingFacts
import dev.watchtracker.data.notes.ReaderBlock
import dev.watchtracker.domain.notes.BlockType
import dev.watchtracker.domain.notes.ChipKind
import dev.watchtracker.domain.notes.FactChip
import dev.watchtracker.domain.notes.NoteDoc
import dev.watchtracker.domain.notes.NoteParsing
import dev.watchtracker.domain.notes.NoteTemplate
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.ScreenTitle
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.glass.GlassSurface
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val metaDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.US)

/**
 * Notes, Notion style: one list of pages. Today's page sits on top and is created the first
 * time you write in it; every other page is pinned or recent. Atom reads each page into facts.
 */
@Composable
fun NotesScreen(bottomInset: Dp) {
    val vm: NotesViewModel = viewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.onShown() }

    ui.current?.let { doc -> PageEditor(doc, ui, vm) }

    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 12.dp,
                bottom = bottomInset + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The Journal / Notes switch sits over the top right of this title.
            item { ScreenTitle("Notes", "Atom reads these to explain your sleep and recovery.") }
            item { SearchRow(ui.query, vm::setQuery) { vm.newPage() } }
            if (ui.showToday) {
                item(key = "today") { TodayCard(ui.today, ui.todayPage, vm::openToday) }
            }
            val searching = ui.query.isNotBlank()
            when {
                ui.loaded && ui.notes.docs.isEmpty() && !searching -> {
                    item(key = "why") { WhyNotes() }
                    item(key = "templates") { TemplateSection(onPick = { vm.newPage(it) }) }
                }
                searching && ui.pinned.isEmpty() && ui.recent.isEmpty() && !ui.showToday -> item(key = "none") { NoMatches() }
                else -> {
                    if (ui.pinned.isNotEmpty()) {
                        item(key = "pinned") { PageSection("Pinned", ui.pinned, ui.today, vm) }
                    }
                    if (ui.recent.isNotEmpty()) {
                        item(key = "recent") { PageSection("Recent", ui.recent, ui.today, vm) }
                    }
                    if (!searching) item(key = "templates") { TemplateSection(onPick = { vm.newPage(it) }) }
                }
            }
        }
        StatusBarScrim()
    }
}

// ---- List --------------------------------------------------------------------------------

@Composable
private fun SearchRow(query: String, onQuery: (String) -> Unit, onNew: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(query, onQuery, Modifier.weight(1f), singleLine = true, placeholder = { Text("Search notes", maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
            trailingIcon = if (query.isEmpty()) null else ({
                IconButton({ onQuery("") }) { Icon(Icons.Filled.Close, "Clear search", Modifier.size(18.dp)) }
            }))
        GlassIconButton(onNew, prominent = true) { Icon(Icons.Filled.Add, "New page", Modifier.size(22.dp)) }
    }
}

/** Today's page, always first: a small calendar tile, then its first line or an invitation. */
@Composable
private fun TodayCard(today: LocalDate, page: NoteDoc?, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val preview = page?.preview.orEmpty()
    Row(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Open today's page", onClick = onOpen)
            .pressSquish(0.98f)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DateTile(today)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Today", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
            Text(
                preview.ifEmpty { "How did you sleep, eat and feel?" },
                style = MaterialTheme.typography.bodyMedium,
                color = if (preview.isEmpty()) Palette.textMuted else Palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DateTile(date: LocalDate) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .size(46.dp)
            .clip(shape)
            .background(Palette.chip)
            .hairline(shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(weekday.format(date).uppercase(Locale.US), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.6.sp), color = Palette.textSecondary)
        Text("${date.dayOfMonth}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 20.sp), color = Palette.textPrimary)
    }
}

/** A titled group of page rows on one card, separated by hairlines. */
@Composable
private fun PageSection(title: String, pages: List<NoteDoc>, today: LocalDate, vm: NotesViewModel) {
    Column {
        SectionLabel(title)
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .cardSurface(shape),
        ) {
            pages.forEachIndexed { i, page ->
                if (i > 0) Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(1.dp).background(Palette.divider))
                PageRow(page, today, onOpen = { vm.openPage(page.id) }, onPin = { vm.togglePin(page.id) }, onDelete = { vm.deletePage(page.id) })
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        Modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = Palette.textSecondary,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageRow(page: NoteDoc, today: LocalDate, onOpen: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Page options")
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PageIcon(page)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(page.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = if (page.title.isBlank()) Palette.textSecondary else Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    page.preview.ifEmpty { "Empty page" },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (page.preview.isEmpty()) Palette.textMuted else Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(edited(page.updatedAt, today), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
        }
        GlassMenu(menu, { menu = false }) {
            GlassMenuItem(if (page.pinned) "Unpin" else "Pin to top", { menu = false; onPin() }, icon = if (page.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin)
            GlassMenuItem("Delete", { menu = false; onDelete() }, icon = Icons.Outlined.DeleteOutline, destructive = true)
        }
    }
}

@Composable
private fun PageIcon(page: NoteDoc) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.size(36.dp).clip(shape).background(Palette.chip).hairline(shape),
        contentAlignment = Alignment.Center,
    ) {
        if (page.isDaily) {
            Text("${page.date.dayOfMonth}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp), color = Palette.textPrimary)
        } else {
            Icon(templateIcon(page.title) ?: Icons.Outlined.Description, null, Modifier.size(18.dp), tint = Palette.textSecondary)
        }
    }
}

private fun templateIcon(title: String): ImageVector? = NoteTemplate.entries.firstOrNull { it.label == title }?.icon()

internal fun NoteTemplate.icon(): ImageVector = when (this) {
    NoteTemplate.DAILY_REFLECTION -> Icons.Outlined.SelfImprovement
    NoteTemplate.SYMPTOM_LOG -> Icons.Outlined.Sick
    NoteTemplate.WORKOUT -> Icons.Outlined.FitnessCenter
    NoteTemplate.MEALS -> Icons.Outlined.Restaurant
    NoteTemplate.DOCTOR_VISIT -> Icons.Outlined.MedicalServices
}

private fun edited(millis: Long, today: LocalDate): String {
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        day == today -> DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
        day == today.minusDays(1) -> "Yesterday"
        day.year == today.year -> shortDate.format(day)
        else -> longDate.format(day)
    }
}

/** Why bother writing: what Atom does with notes, in three short lines. */
@Composable
private fun WhyNotes() {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Atom(size = 40.dp, color = AtomColor.LAVENDER, expression = AtomExpression.HAPPY, motion = AtomMotion.BOB, appear = false)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Write it down, Atom connects it", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("A few lines a day is enough.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
        }
        WhyLine(Icons.Outlined.Bedtime, "Explains dips in sleep, stress and recovery")
        WhyLine(Icons.Outlined.Sick, "Remembers your mood and symptoms")
        WhyLine(Icons.Outlined.MedicalServices, "Ready pages for doctor visits")
    }
}

@Composable
private fun WhyLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Palette.chip), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = Palette.textSecondary)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Template chips: each starts a new page with structured blocks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateSection(onPick: (NoteTemplate) -> Unit) {
    Column {
        SectionLabel("Start from a template")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NoteTemplate.entries.forEach { t -> TemplateChip(t) { onPick(t) } }
        }
    }
}

@Composable
private fun TemplateChip(template: NoteTemplate, onClick: () -> Unit) =
    GlassCapsule(onClick, minHeight = 40.dp, padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        Icon(template.icon(), null, Modifier.size(16.dp), tint = Palette.textSecondary)
        Text(template.label, maxLines = 1)
    }

@Composable
private fun NoMatches() {
    Column(
        Modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Atom(size = 64.dp, color = AtomColor.LAVENDER, expression = AtomExpression.CONFUSED, motion = AtomMotion.BOB)
        Text("No notes match", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    }
}

// ---- Page editor ---------------------------------------------------------------------------

/**
 * A page over everything (tab bar hidden), like Notion on mobile: a slim top bar, a large title,
 * a meta row with the date and what Atom found, the block editor, templates while the page is
 * empty, Atom's read underneath, and a block toolbar above the keyboard.
 */
@Composable
private fun PageEditor(doc: NoteDoc, ui: NotesUi, vm: NotesViewModel) {
    Dialog(
        onDismissRequest = vm::closePage,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Dark status bar icons on a light page (the dialog has its own window).
        val view = LocalView.current
        val dark = Palette.isDark
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        var focusedIndex by remember(doc.id) { mutableStateOf<Int?>(null) }
        var menu by remember { mutableStateOf(false) }
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val actions = remember(vm) {
            EditorActions(
                onText = vm::setText,
                onSplit = vm::split,
                onBackspaceAtStart = vm::backspaceAtStart,
                onSlash = vm::applySlash,
                onToggle = vm::toggleChecked,
                onDelete = vm::deleteBlock,
                onRate = vm::rate,
            )
        }
        val reading = ui.read == ReadStatus.Reading
        Column(
            Modifier
                .fillMaxSize()
                .background(Palette.background)
                .systemBarsPadding()
                .imePadding(),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(vm::closePage) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to notes", Modifier.size(20.dp)) }
                Spacer(Modifier.weight(1f))
                if (reading) {
                    Text("Atom is reading", Modifier.padding(end = 6.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
                }
                Atom(
                    size = 28.dp,
                    color = AtomColor.LAVENDER,
                    expression = if (reading) AtomExpression.THINKING else AtomExpression.HAPPY,
                    motion = if (reading) AtomMotion.TYPING else AtomMotion.IDLE,
                    appear = false,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                GlassIconButton({ vm.togglePin(doc.id) }) {
                    Icon(if (doc.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (doc.pinned) "Unpin" else "Pin to top", Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    GlassIconButton({ menu = true }) { Icon(Icons.Filled.MoreHoriz, "More", Modifier.size(20.dp)) }
                    GlassMenu(menu, { menu = false }) {
                        GlassMenuItem("Delete page", { menu = false; vm.deletePage(doc.id) }, icon = Icons.Outlined.DeleteOutline, destructive = true)
                    }
                }
            }
            NoteSelectionColors {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp),
                ) {
                    TitleField(doc, onTitle = vm::setTitle, onEnter = vm::focusStart)
                    MetaRow(doc, ui)
                    Spacer(Modifier.height(14.dp))
                    BlockEditor(doc.blocks, ui.focus, actions, onFocused = { focusedIndex = it })
                    if (doc.hasNoContent) {
                        Spacer(Modifier.height(20.dp))
                        TemplatePicker(vm::applyTemplate)
                    }
                    // Tapping the empty space below continues writing, like a page.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(if (doc.hasNoContent) 120.dp else 160.dp)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = vm::focusEnd),
                    )
                    if (ui.pending != null || ui.read != ReadStatus.Idle) {
                        FactsPanel(ui.pending, ui.read, onToggle = vm::toggleChip, onRate = vm::setRating, onConfirm = vm::confirm, onRead = vm::readCurrent)
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
            AnimatedVisibility(
                focusedIndex != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
            ) {
                val index = focusedIndex ?: 0
                BlockToolbar(
                    current = doc.blocks.getOrNull(index)?.type,
                    canMoveUp = index > 0,
                    canMoveDown = index < doc.blocks.lastIndex,
                    onAdd = { vm.openSlash(index) },
                    onType = { vm.convert(index, it) },
                    onMove = { vm.moveBy(index, it) },
                    onDelete = { vm.deleteBlock(index) },
                    onHide = {
                        focusManager.clearFocus()
                        keyboard?.hide()
                    },
                )
            }
        }
    }
}

@Composable
private fun TitleField(doc: NoteDoc, onTitle: (String) -> Unit, onEnter: () -> Unit) {
    var title by remember(doc.id) { mutableStateOf(doc.title) }
    // A brand new page starts with the cursor in its title, like Notion.
    val requester = remember(doc.id) { FocusRequester() }
    val fresh = remember(doc.id) { !doc.isDaily && doc.title.isEmpty() && doc.hasNoContent }
    LaunchedEffect(doc.id) {
        if (fresh) {
            kotlinx.coroutines.delay(150)
            runCatching { requester.requestFocus() }
        }
    }
    // A template fills in the title of an untitled page.
    LaunchedEffect(doc.title) { if (title.isEmpty() && doc.title.isNotEmpty()) title = doc.title }
    val style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.7).sp, color = Palette.textPrimary)
    BasicTextField(
        title,
        { next ->
            if (next.contains('\n')) {
                onEnter()
            } else {
                title = next
                onTitle(next)
            }
        },
        Modifier.fillMaxWidth().padding(top = 18.dp).focusRequester(requester),
        textStyle = style,
        cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box {
                if (title.isEmpty()) Text("Untitled", style = style.copy(color = Palette.textMuted), maxLines = 1)
                inner()
            }
        },
    )
}

/** Date, then the topics Atom found in the page, on one quiet line. */
@Composable
private fun MetaRow(doc: NoteDoc, ui: NotesUi) {
    val tags = ui.pending?.let { p -> NoteParsing.tags(NoteParsing.without(p.facts, p.dismissed)) }.orEmpty()
    val dateLabel = when (doc.date) {
        ui.today -> "Today"
        ui.today.minusDays(1) -> "Yesterday"
        else -> metaDate.format(doc.date)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(dateLabel, style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
        if (doc.pinned) {
            MetaSeparator()
            Text("Pinned", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
        }
        if (tags.isNotEmpty()) {
            MetaSeparator()
            tags.forEach { tag ->
                val shape = RoundedCornerShape(6.dp)
                Text(
                    tag,
                    Modifier.padding(end = 6.dp).clip(shape).background(Palette.chip).padding(horizontal = 7.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MetaSeparator() {
    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(12.dp).background(Palette.hairline))
}

/** Shown while the page is empty: templates as chips, and why it's worth writing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplatePicker(onPick: (NoteTemplate) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Start with a template", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NoteTemplate.entries.forEach { t -> TemplateChip(t) { onPick(t) } }
        }
        Text(
            "Atom reads what you write to explain your sleep and stress.",
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Block tools above the keyboard: add a block, turn the current one into another, move it, hide the keyboard. */
@Composable
private fun BlockToolbar(
    current: BlockType?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onAdd: () -> Unit,
    onType: (BlockType) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
) {
    GlassSurface(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), shape = Capsule()) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NoteIconButton(Icons.Filled.Add, "Add a block", onAdd)
                ToolbarDivider()
                listOf(
                    BlockType.PARAGRAPH, BlockType.HEADING1, BlockType.HEADING2, BlockType.CHECKLIST, BlockType.BULLET,
                    BlockType.NUMBERED, BlockType.QUOTE, BlockType.MOOD, BlockType.SYMPTOM, BlockType.DIVIDER,
                ).forEach { type ->
                    ToolbarTypeButton(type, active = current == type) { onType(type) }
                }
                ToolbarDivider()
                NoteIconButton(Icons.Outlined.KeyboardArrowUp, "Move block up", { if (canMoveUp) onMove(-1) }, Modifier.alpha(if (canMoveUp) 1f else 0.35f))
                NoteIconButton(Icons.Outlined.KeyboardArrowDown, "Move block down", { if (canMoveDown) onMove(1) }, Modifier.alpha(if (canMoveDown) 1f else 0.35f))
                NoteIconButton(Icons.Outlined.DeleteOutline, "Delete block", onDelete)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(Palette.divider))
            NoteIconButton(Icons.Outlined.KeyboardHide, "Hide keyboard", onHide, Modifier.padding(horizontal = 6.dp))
        }
    }
}

@Composable
private fun ToolbarDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(20.dp).background(Palette.divider))
}

@Composable
private fun ToolbarTypeButton(type: BlockType, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Palette.chip else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = "Turn into ${type.label}", onClick = onClick)
            .pressSquish(),
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (active) Palette.textPrimary else Palette.textSecondary
        when (type) {
            BlockType.HEADING1, BlockType.HEADING2 -> Text(
                if (type == BlockType.HEADING1) "H1" else "H2",
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp),
                color = tint,
            )
            else -> Icon(type.icon(), type.label, Modifier.size(20.dp), tint = tint)
        }
    }
}

// ---- Atom's read ---------------------------------------------------------------------------

private fun themeFor(kind: ChipKind): CardTheme = when (kind) {
    ChipKind.MOOD -> CardThemes.goals
    ChipKind.ENERGY -> CardThemes.strain.copy(glyph = dev.watchtracker.ui.components.Glyph.BOLT)
    ChipKind.STRESS -> CardThemes.stress
    ChipKind.HABIT -> CardThemes.recovery
    ChipKind.WORKOUT -> CardThemes.strain
    ChipKind.INTAKE -> CardThemes.stress.copy(glyph = dev.watchtracker.ui.components.Glyph.CROSS)
    ChipKind.SYMPTOM -> CardThemes.health
    ChipKind.SLEEP -> CardThemes.sleep
}

/** Atom's read of the note: facts as chips you keep or drop, then confirm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactsPanel(
    pending: PendingFacts?,
    read: ReadStatus,
    onToggle: (String) -> Unit,
    onRate: (String, Int) -> Unit,
    onConfirm: () -> Unit,
    onRead: () -> Unit,
) {
    val reading = read == ReadStatus.Reading
    val chips = pending?.let { NoteParsing.chips(it.facts) }.orEmpty()
    var editing by remember { mutableStateOf<String?>(null) }

    Panel(
        title = when {
            reading -> "Atom is reading your note"
            chips.isNotEmpty() -> "What Atom picked up"
            else -> "Atom reads your note"
        },
        trailing = {
            Atom(
                size = 30.dp,
                color = AtomColor.LAVENDER,
                expression = when {
                    reading -> AtomExpression.THINKING
                    read is ReadStatus.Failed -> AtomExpression.CONFUSED
                    pending?.confirmed == true -> AtomExpression.LOVE
                    chips.isNotEmpty() -> AtomExpression.HAPPY
                    else -> AtomExpression.CURIOUS
                },
                motion = if (reading) AtomMotion.TYPING else AtomMotion.IDLE,
                appear = false,
            )
        },
    ) {
        when {
            read is ReadStatus.Blocked -> Text(
                if (read.reason == ReaderBlock.NO_CONSENT) "Turn on Atom to track what you write." else "Add an API key in Profile.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary,
                maxLines = 1,
            )
            read is ReadStatus.Failed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(NoteParsing.clean(read.message), style = MaterialTheme.typography.bodySmall, color = Palette.critical, maxLines = 2, overflow = TextOverflow.Ellipsis)
                PillButton("Try again", onRead, primary = false)
            }
            chips.isEmpty() && !reading -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Nothing to log yet. Mention mood, sleep or workouts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pending == null) PillButton("Read note", onRead, primary = false)
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                pending?.facts?.summary?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary.copy(alpha = 0.9f))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chips.forEach { chip ->
                        val dropped = pending != null && chip.id in pending.dismissed
                        FactChipView(chip, dropped) {
                            if (chip.kind in RATED && !dropped) editing = if (editing == chip.id) null else chip.id else onToggle(chip.id)
                        }
                    }
                }
                val ratedChip = chips.firstOrNull { it.id == editing }
                AnimatedVisibility(ratedChip != null) {
                    if (ratedChip != null) {
                        RatingEditor(
                            chip = ratedChip,
                            current = when (ratedChip.id) {
                                "mood" -> pending?.facts?.mood
                                "energy" -> pending?.facts?.energy
                                else -> pending?.facts?.stress
                            },
                            onRate = { v -> onRate(ratedChip.id, v); editing = null },
                            onRemove = { onToggle(ratedChip.id); editing = null },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (pending?.confirmed == true) "Saved, Atom will remember this" else "Tap a chip to drop it",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (pending?.confirmed != true) PillButton("Save to log", onConfirm)
                }
            }
        }
    }
}

private val RATED = setOf(ChipKind.MOOD, ChipKind.ENERGY, ChipKind.STRESS)

@Composable
private fun FactChipView(chip: FactChip, dropped: Boolean, onClick: () -> Unit) {
    val theme = themeFor(chip.kind)
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .alpha(if (dropped) 0.45f else 1f)
            .clip(shape)
            .background(theme.fill.copy(alpha = if (Palette.isDark) 0.12f else 0.2f))
            .grain(0.08f)
            .hairline(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 9.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PixelGlyph(theme.glyph, theme.fill, size = 13.dp)
        Spacer(Modifier.width(7.dp))
        Text(
            NoteParsing.clean(chip.label),
            style = MaterialTheme.typography.labelLarge.copy(textDecoration = if (dropped) TextDecoration.LineThrough else null),
            color = Palette.textPrimary,
        )
    }
}

/** 1 to 5 picker for mood, energy or stress, with a remove option. */
@Composable
private fun RatingEditor(chip: FactChip, current: Int?, onRate: (Int) -> Unit, onRemove: () -> Unit) {
    val theme = themeFor(chip.kind)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlyphChip(theme, size = 30.dp)
        Spacer(Modifier.width(2.dp))
        (1..5).forEach { v ->
            val active = v == current
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) theme.fill else Palette.ink.copy(alpha = 0.05f))
                    .clickable(role = Role.Button) { onRate(v) },
                contentAlignment = Alignment.Center,
            ) {
                Text("$v", style = MaterialTheme.typography.labelLarge, color = if (active) theme.ink else Palette.textPrimary)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            "Remove",
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onRemove).padding(6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = Palette.textSecondary,
        )
    }
}
