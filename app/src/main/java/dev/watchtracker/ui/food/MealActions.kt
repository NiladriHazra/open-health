package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

/** A detail opened without a store is an isolated preview. Never launch a picker or read the library there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealActions(
    entry: FoodEntry, items: List<FoodEntry>, photos: MealPhotos?, initialMenu: Boolean,
    samplePhoto: ((Boolean) -> Unit)?, edit: () -> Unit, remove: (() -> Unit)?, close: () -> Unit,
    status: (String) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context, photos) { if (photos == null) null else context.getSharedPreferences("food_library", 0) }
    var favorite by remember(entry.id) { mutableStateOf(entry.id in prefs?.getStringSet("saved", null).orEmpty()) }
    var open by rememberSaveable(entry.id) { mutableStateOf(initialMenu) }
    var recipe by rememberSaveable(entry.id) { mutableStateOf(false) }
    var deleting by rememberSaveable(entry.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var expected by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pending
        pending = null
        if (uri != null && photos != null && target == entry.id) {
            if (expected != entry.photo) {
                status("This photo changed. Choose it again.")
            } else {
                busy = true
                scope.launch {
                    try {
                        val image = loadPhoto(context, uri)
                        status(if (image != null && photos.change(entry, image.jpeg)) "Photo saved on this phone"
                            else "Couldn’t save this photo. Try another image.")
                    } finally { busy = false }
                }
            }
        }
    }
    Box {
        GlassIconButton({ open = true }, enabled = !busy) {
            if (busy) ActivityIndicator(Modifier.size(20.dp))
            else Icon(Icons.Outlined.MoreHoriz, "Food actions", tint = Palette.textPrimary)
        }
        GlassMenu(expanded = open, onDismissRequest = { open = false }) {
            MealOption("Save as recipe", Icons.Outlined.BookmarkBorder) { open = false; recipe = true }
            MealOption(if (favorite) "Remove from favorites" else "Add to favorites", Icons.Outlined.StarBorder) {
                open = false
                val saved = prefs?.getStringSet("saved", null).orEmpty()
                prefs?.edit()?.putStringSet("saved", changeFavorite(saved, entry.id, !favorite))?.apply()
                favorite = !favorite
                status(if (favorite) "Added to favorites" else "Removed from favorites")
            }
            HorizontalDivider(color = Palette.textMuted.copy(alpha = .2f))
            MealOption("Edit log details", Icons.Outlined.Edit) { open = false; edit() }
            if (photos != null || samplePhoto != null) {
                MealOption(if (entry.photo == null) "Add photo" else "Replace photo", Icons.Outlined.AddPhotoAlternate) {
                    open = false
                    if (photos == null) samplePhoto?.invoke(true)
                    else {
                        pending = entry.id
                        expected = entry.photo
                        try { picker.launch("image/*") } catch (_: android.content.ActivityNotFoundException) {
                            pending = null
                            status("No photo picker available")
                        }
                    }
                }
                if (entry.photo != null) MealOption("Remove photo", Icons.Outlined.HideImage) {
                    open = false
                    if (photos == null) samplePhoto?.invoke(false)
                    else {
                        busy = true
                        scope.launch {
                            try { status(if (photos.change(entry, null)) "Photo removed" else "Couldn’t remove this photo") }
                            finally { busy = false }
                        }
                    }
                }
            }
            if (remove != null) MealOption("Delete", Icons.Outlined.DeleteOutline, destructive = true) {
                open = false
                deleting = true
            }
        }
    }
    if (deleting && remove != null) AlertDialog(
        onDismissRequest = { deleting = false }, title = { Text("Delete ${entry.name}?") },
        text = { Text("This removes the food from your log and favorites. Any Health Connect copy stays there.") },
        confirmButton = { TextButton({ remove(); close() }, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
    if (recipe) {
        val initial = remember(entry.id) { Recipe(entry.name, 1, listOf(recipeIngredient(entry))) }
        OpenHealthBottomSheet(onDismissRequest = { recipe = false }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            RecipeEditor(initial, items, onSave = { result ->
                val saved = prefs?.getStringSet("recipes", null).orEmpty()
                prefs?.edit()?.putStringSet("recipes", saved + result.serialize())?.apply()
                recipe = false
                status(if (prefs == null) "Sample recipe • Nothing saved" else "Saved to My foods")
            }, onRemove = { recipe = false }, onBack = { recipe = false },
                barcodes = if (photos == null) null else remember { IngredientBarcodes() }, fromMeal = true)
        }
    }
}

@Composable
private fun MealOption(title: String, icon: ImageVector, destructive: Boolean = false, action: () -> Unit) {
    val tint = if (destructive) Palette.critical else Palette.textPrimary
    GlassMenuItem(title, action, icon = icon, iconTint = tint)
}
