package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.components.LoadingRow
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.AiException
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.RECIPE_TEXT_LIMIT
import dev.watchtracker.data.food.RecipeEstimate
import dev.watchtracker.ui.components.rememberCameraAction
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun RecipeEstimate.draft() = Recipe(title, servings, ingredients.map {
    Ingredient(it.name, it.amount, it.nutrients, grams = it.grams.takeIf { n -> n > 0 })
})

internal data class RecipePreview(val step: String?, val example: Recipe, val text: String)

@Composable
internal fun RecipeImportScreen(
    ai: FoodAi?, foods: List<FoodEntry>, onBack: () -> Unit, onManual: () -> Unit, onSave: (Recipe) -> Unit,
    preview: RecipePreview? = null,
    barcodes: IngredientBarcodes? = remember(preview) { if (preview == null) IngredientBarcodes() else null },
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(if (preview?.step == "INPUT") "" else preview?.text.orEmpty()) }
    var busyPreview by remember { mutableStateOf(preview?.step == "BUSY") }
    var photo by remember { mutableStateOf<Capture.Photo?>(null) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var draftJson by rememberSaveable {
        mutableStateOf(preview?.takeIf { it.step == "REVIEW" || it.step == "INGREDIENTS" }?.example?.serialize())
    }
    val draft = remember(draftJson) { draftJson?.let { Recipe.parse(it) } }
    var error by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var readingPhoto by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf<Job?>(null) }

    fun discard(uri: Uri) { runCatching { context.contentResolver.delete(uri, null, null) } }
    fun read(uri: Uri, temporary: Boolean) {
        error = null
        readingPhoto = true
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val image = loadPhoto(context, uri)
                if (image == null) error = "Couldn’t read that photo. Choose another one."
                else photo = image
            } finally {
                if (temporary) withContext(NonCancellable + Dispatchers.IO) { discard(uri) }
                readingPhoto = false
            }
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) read(uri, false)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pending?.let(Uri::parse)
        pending = null
        if (uri != null) {
            if (ok) read(uri, true) else discard(uri)
        }
    }
    val thumbnail = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) {
            photo = Capture.Photo(bitmap.asImageBitmap(), jpeg(bitmap))
            error = null
        }
    }
    val snap = rememberCameraAction(
        enabled = preview == null && !readingPhoto && pending == null && draft == null && task == null,
        onDenied = { error = it },
    ) {
        val uri = if (Build.VERSION.SDK_INT >= 29) newPhotoUri(context) else null
        try {
            if (uri == null) thumbnail.launch(null) else {
                pending = uri.toString()
                camera.launch(uri)
            }
        } catch (_: RuntimeException) {
            uri?.let(::discard)
            pending = null
            error = "Couldn’t open the camera. Choose a photo or paste the recipe."
        }
    }

    draft?.let { recipe ->
        RecipeEditor(recipe, foods, onSave, onRemove = {}, onBack = { draftJson = null }, imported = true,
            barcodes = barcodes, startIngredients = preview?.step == "INGREDIENTS")
        return
    }
    fun back() {
        if (busyPreview) busyPreview = false else if (task == null) onBack() else {
            task?.cancel()
            task = null
        }
    }
    BackHandler { back() }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(if (preview == null) "Send this recipe to Atom?" else "Review a sample import?") },
        text = {
            Text(if (preview != null) "Offline preview. Nothing will be sent or saved." else "Atom will send the recipe text and any attached photo to the AI service once to estimate ingredients and nutrition. You can review everything before saving.")
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
        confirmButton = {
            TextButton({
                confirm = false
                error = null
                val recipeText = text.trim()
                val image = photo?.jpeg
                task = scope.launch {
                    try {
                        val result = if (preview != null) {
                            delay(650)
                            preview.example
                        } else requireNotNull(ai).importRecipe(recipeText, image).draft()
                        ensureActive()
                        draftJson = result.serialize()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AiException) {
                        error = e.message
                    } catch (_: java.io.IOException) {
                        error = "Couldn’t reach Atom. Check your connection and try again."
                    } catch (_: Exception) {
                        error = "Couldn’t read a complete recipe. Include ingredients and amounts, or add them manually."
                    } finally {
                        if (isActive) task = null
                    }
                }
            }) { Text(if (preview == null) "Send recipe" else "Preview") }
        })
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.93f).navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        if (task != null || busyPreview) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                ScanningRecipe()
                Spacer(Modifier.height(20.dp))
                Text("Importing recipe", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                Spacer(Modifier.height(6.dp))
                ThinkingDots(label = "Checking ingredients and portions")
            }
            GlassTextButton({ back() }, Modifier.ownRow()) { Text("Cancel import") }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Import your recipe", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary, modifier = Modifier.weight(1f))
            GlassIconButton(onClick = onBack) { Icon(Icons.Outlined.Close, "Close import", tint = Palette.textPrimary) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val available = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = available),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextField(text, {
                    if (it.length <= RECIPE_TEXT_LIMIT) {
                        text = it
                        error = null
                    } else error = "Recipe too long. Paste up to $RECIPE_TEXT_LIMIT characters."
                },
                    Modifier.fillMaxWidth(), placeholder = { Text("Paste ingredients and amounts") },
                    minLines = 6, maxLines = 14,
                    supportingText = if (text.length < RECIPE_TEXT_LIMIT * 0.8) null else {
                        { Text("${text.length} / $RECIPE_TEXT_LIMIT") }
                    }, container = Palette.surface)
                if (readingPhoto) LoadingRow("Reading photo…")
                photo?.let { image ->
                    Row(Modifier.fillMaxWidth().softCard().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(image.image, "Recipe photo", Modifier.weight(1f).height(146.dp).clip(RoundedCornerShape(12.dp)))
                        IconButton({ photo = null; error = null }) {
                            Icon(Icons.Outlined.Close, "Remove photo", tint = Palette.textPrimary)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(snap, enabled = !readingPhoto && preview == null) {
                    Icon(Icons.Outlined.CameraAlt, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Take a photo", color = Palette.textPrimary)
                }
                TextButton({
                    runCatching { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .onFailure { error = "Couldn’t open your photos. Try the camera or paste the recipe." }
                }, enabled = !readingPhoto && preview == null) {
                    Icon(Icons.Outlined.PhotoLibrary, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Choose a photo", color = Palette.textPrimary)
                }
                if (preview != null) Text("Offline preview · sample data", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                else if (ai?.available != true) Text("Sign in to import with Atom.", color = Palette.textSecondary)
            }
        }
        error?.let { Text(it, color = Palette.critical, style = MaterialTheme.typography.bodyMedium) }
        TextButton(onManual, Modifier.fillMaxWidth()) { Text("Enter ingredients manually", color = Palette.textSecondary) }
        PrimaryButton("Continue", Modifier.padding(bottom = 12.dp),
            enabled = (ai?.available == true || preview != null) && !readingPhoto && (text.isNotBlank() || photo != null)) {
            focus.clearFocus()
            confirm = true
        }
    }
}

@Composable
private fun ScanningRecipe() {
    val scanner = rememberInfiniteTransition(label = "Recipe scan")
    val position = scanner.animateFloat(0.15f, 0.85f,
        infiniteRepeatable(tween(1050, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "Scan line")
    val color = Palette.textPrimary
    Box(Modifier.size(76.dp).clip(RoundedCornerShape(24.dp)).background(Palette.surface),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Restaurant, null, Modifier.size(36.dp), tint = color)
        Canvas(Modifier.matchParentSize()) {
            val y = size.height * position.value
            val glow = Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent))
            drawLine(glow, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}
