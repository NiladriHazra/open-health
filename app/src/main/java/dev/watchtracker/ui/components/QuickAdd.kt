package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.social.rememberFriendsWaiting
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.LocalManualActivityPreview

enum class QuickAction(val label: String, val hint: String) {
    JOURNAL("Journal", "Check off today"),
    WORKOUT("Fitness", "Plan or log a session"),
    GENERATE("Generate templates", "Build a workout with Atom"),
    TEMPLATES("View templates", "Start or edit saved routines"),
    ACTIVITY("Log activity", "Add a past activity"),
    RECORDS("Lab reports", "Add or view a report"),
    BREATHE("Box breathing", "Start a breathing session"),
    ASK("Ask Atom", "Anything about your data"),
    FRIENDS("Friends", "Compete, nudge and cheer"),
    PERIOD("Log period", "Flow, symptoms, mood"),
    SLEEP("Sleep schedule", "Your bedtime and wake"),
}

enum class QuickFoodAction { DESCRIBE, IMPORT, CAPTURE, SCAN, SEARCH }

private data class QuickTile(val id: String, val label: String, val icon: ImageVector?, val badge: Int = 0, val open: () -> Unit)

/** Ignore obsolete slots without hiding new actions when the app is updated. */
internal fun quickOrder(available: List<String>, saved: String): List<String> =
    (saved.split(',').filter { it in available } + available).distinct()

internal fun swapShortcuts(order: List<String>, from: String, to: String): List<String> {
    if (from == to || from !in order || to !in order) return order
    return order.map { when (it) { from -> to; to -> from; else -> it } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    cycle: Boolean,
    onDismiss: () -> Unit,
    onFood: (() -> Unit)? = null,
    workout: (@Composable () -> Unit)? = null,
    onQuickFood: ((QuickFoodAction) -> Unit)? = null,
    onPick: (QuickAction) -> Unit,
) {
    val friendsWaiting = if (LocalManualActivityPreview.current) 0 else rememberFriendsWaiting()
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            workout?.invoke()
            if (cycle) {
                val period = QuickAction.PERIOD
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(period) }
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Filled.WaterDrop, null, tint = Palette.textPrimary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(period.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text(period.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted)
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Palette.hairline.copy(alpha = 0.55f)))
            }
            val tiles = buildList<QuickTile> {
                fun food(action: QuickFoodAction, label: String, icon: ImageVector) {
                    if (onQuickFood != null) add(QuickTile("food_" + action.name, label, icon) { onQuickFood(action) })
                }
                fun action(item: QuickAction, icon: ImageVector?, label: String = item.label, badge: Int = 0) {
                    add(QuickTile(item.name, label, icon, badge) { onPick(item) })
                }
                food(QuickFoodAction.DESCRIBE, "Describe food", Icons.Outlined.Edit)
                food(QuickFoodAction.IMPORT, "Import food", Icons.Outlined.PhotoLibrary)
                food(QuickFoodAction.CAPTURE, "Capture food", Icons.Outlined.CameraAlt)
                food(QuickFoodAction.SCAN, "Scan food", Icons.Outlined.QrCodeScanner)
                action(QuickAction.ASK, null)
                food(QuickFoodAction.SEARCH, "Search food", Icons.Outlined.Search)
                action(QuickAction.GENERATE, Icons.Filled.AutoAwesome, "Generate")
                action(QuickAction.TEMPLATES, Icons.Filled.ViewList, "Templates")
                action(QuickAction.ACTIVITY, Icons.Filled.DirectionsRun)
                if (onFood != null) add(QuickTile("food", "Log food", Icons.Filled.Restaurant, open = onFood))
                action(QuickAction.SLEEP, Icons.Filled.Bedtime, "Sleep plan")
                action(QuickAction.JOURNAL, Icons.Filled.MenuBook)
                action(QuickAction.BREATHE, Icons.Filled.Air)
                action(QuickAction.FRIENDS, Icons.Filled.Group, badge = friendsWaiting)
                action(QuickAction.RECORDS, Icons.Filled.Description)
                action(QuickAction.WORKOUT, Icons.Filled.FitnessCenter)
            }
            ShortcutGrid(tiles, onDismiss)
        }
    }
}

@Composable
private fun ShortcutGrid(tiles: List<QuickTile>, close: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    val store = remember(context, preview) {
        if (preview) null else context.getSharedPreferences("quick_add", android.content.Context.MODE_PRIVATE)
    }
    val options = tiles.associateBy { it.id }
    var saved by rememberSaveable { mutableStateOf(store?.getString("order", null).orEmpty()) }
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val editing = draft != null
    val order = quickOrder(options.keys.toList(), draft ?: saved)
    val visible = if (editing || expanded || tiles.size <= 12) order else order.take(9)
    fun edit(id: String?) {
        draft = order.joinToString(",")
        moving = id
    }
    androidx.activity.compose.BackHandler(enabled = editing) { draft = null; moving = null }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassTextButton({ if (editing) { draft = null; moving = null } else close() }) {
            Text(if (editing) "Cancel" else "Close")
        }
        Text(when {
            moving != null -> "Choose a position"
            editing -> "Choose a shortcut"
            else -> "Hold to edit"
        }, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        GlassTextButton({
            if (editing) {
                saved = order.joinToString(",")
                store?.edit()?.putString("order", saved)?.apply()
                draft = null
                moving = null
            } else edit(null)
        }, prominent = true) { Text(if (editing) "Done" else "Edit") }
    }
    visible.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { id ->
                val tile = options.getValue(id)
                Shortcut(tile.label, tile.icon, Modifier.weight(1f), tile.badge, moving == id, { edit(id) }) {
                    val origin = moving
                    when {
                        !editing -> tile.open()
                        origin == null -> moving = id
                        else -> { draft = swapShortcuts(order, origin, id).joinToString(","); moving = null }
                    }
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (editing) GlassTextButton({ draft = ""; moving = null }) { Text("Reset order") }
    else if (tiles.size > 12) TextButton({ expanded = !expanded }) {
        Text(if (expanded) "Show fewer" else "More shortcuts", color = Palette.accent)
    }
}

private fun Modifier.shortcutSurface() = shadow(
    6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.20f),
).clip(CircleShape).background(if (Palette.isDark) Palette.surfaceHigh else Palette.surface).hairline(CircleShape, 0.45f)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Shortcut(
    label: String, icon: ImageVector?, modifier: Modifier, badge: Int,
    moving: Boolean, move: () -> Unit, onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(if (moving) Palette.accent.copy(.14f) else Color.Transparent)
            .semantics { selected = moving }
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClickLabel = "Move $label", onLongClick = move)
            .pressSquish(0.91f).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box {
            Box(Modifier.size(60.dp).shortcutSurface(), contentAlignment = Alignment.Center) {
                if (icon == null) Atom(size = 60.dp, color = AtomColor.SAND, appear = false)
                else Icon(icon, null, Modifier.size(29.dp), tint = Palette.textPrimary)
            }
            if (badge > 0) {
                Text(
                    if (badge > 99) "99+" else badge.toString(),
                    Modifier.align(Alignment.TopEnd).background(Palette.textPrimary, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall, color = Palette.surface,
                )
            }
        }
        Text(
            label, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
