package dev.watchtracker.ui.food

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.material.icons.outlined.FreeBreakfast
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodDays
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodSource
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.components.SwipeRow
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.components.ResourceImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.ZoneId

internal fun Meal.icon(): ImageVector = when (this) {
    Meal.BREAKFAST -> Icons.Outlined.FreeBreakfast
    Meal.LUNCH -> Icons.Outlined.LunchDining
    Meal.DINNER -> Icons.Outlined.DinnerDining
    Meal.SNACK -> Icons.Outlined.Cookie
}

internal fun Meal.tint(): Color = when (this) {
    Meal.BREAKFAST -> Color(0xFFF2A33A)
    Meal.LUNCH -> Color(0xFF3FAE7E)
    Meal.DINNER -> Color(0xFF8B73E0)
    Meal.SNACK -> Color(0xFFE07AA6)
}

/** The meal colour deep enough for words: deeper on light, brighter on dark. */
private fun Meal.ink(): Color = when (this) {
    Meal.BREAKFAST -> if (Palette.isDark) Color(0xFFFFC067) else Color(0xFFB06A00)
    Meal.LUNCH -> if (Palette.isDark) Color(0xFF6FD6A6) else Color(0xFF1F8559)
    Meal.DINNER -> if (Palette.isDark) Color(0xFFB2A1FF) else Color(0xFF5F45C2)
    Meal.SNACK -> if (Palette.isDark) Color(0xFFFF9BC6) else Color(0xFFB8457A)
}

private fun FoodSource.icon(): ImageVector = when (this) {
    FoodSource.BARCODE -> Icons.Outlined.QrCodeScanner
    FoodSource.PHOTO -> Icons.Outlined.CameraAlt
    FoodSource.TEXT -> Icons.AutoMirrored.Outlined.Notes
}

/**
 * One meal: its tile, when it was eaten, the calories and macro split up top, each item as a row
 * (the photo it came from, or how it was logged), and a quick way to add more to it.
 */
@Composable
internal fun MealCard(
    meal: Meal,
    items: List<FoodEntry>,
    photos: MealPhotos?,
    zone: ZoneId,
    fresh: Set<String>,
    pulse: Int,
    onOpen: ((FoodEntry) -> Unit)?,
    onRemove: ((FoodEntry) -> Unit)?,
    onAdd: (() -> Unit)?,
    showMacros: Boolean = true,
    modifier: Modifier = Modifier,
    readings: List<dev.watchtracker.domain.TimedValue> = emptyList(),
    history: List<FoodEntry> = emptyList(),
    displayMg: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
) {
    var detail by rememberSaveable(meal) { mutableStateOf<String?>(null) }
    items.firstOrNull { it.id == detail }?.let { entry ->
        MealEntryDetail(entry, items, photos, zone, close = { detail = null }, view = { detail = it.id },
            readings = readings, history = history, displayMg = displayMg, remove = onRemove?.let { action -> { action(entry) } }) {
            detail = null
            onOpen?.invoke(entry)
        }
    }
    val scale = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(pulse) {
        if (pulse == 0) {
            if (scale.value != 1f) scale.snapTo(1f)
            if (ring.value != 0f) ring.snapTo(0f)
            return@LaunchedEffect
        }
        launch { scale.animateTo(1.025f, tween(140)); scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f)) }
        ring.snapTo(1f)
        ring.animateTo(0f, tween(1200))
    }
    val tint = meal.tint()
    val shape = RoundedCornerShape(24.dp)
    val kcal = items.sumOf { it.kcal }
    val time = remember(items, zone) { FoodDays.timeRange(items.map { it.time }, zone) }
    val count = "${items.size} ${if (items.size == 1) "item" else "items"}"
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .softCard(shape)
            .drawBehind {
                if (ring.value > 0f) drawRoundRect(tint.copy(alpha = 0.9f * ring.value), cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(2.dp.toPx()))
            },
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(tint.copy(alpha = if (Palette.isDark) 0.2f else 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(meal.icon(), null, Modifier.size(24.dp), tint = meal.ink())
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(meal.label, style = HeadingNumber.copy(fontSize = 20.sp), color = Palette.textPrimary, maxLines = 1)
                    Text(listOfNotNull(time, count).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    MealCalories(kcal)
                    Spacer(Modifier.width(3.dp))
                    Text("kcal", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                }
            }
            if (showMacros) {
                Spacer(Modifier.height(12.dp))
                MacroChips(items.sumOf { it.protein }, items.sumOf { it.carbs }, items.sumOf { it.fat })
            }
        }
        Divider()
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            items.forEachIndexed { i, e ->
                if (i > 0) Box(Modifier.padding(start = 64.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(Palette.divider))
                key(e.id) { MealRow(e, photos, e.id in fresh, if (onOpen != null) ({ detail = it.id }) else null, onRemove) }
            }
        }
        if (onAdd == null) return@Column
        Divider()
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "Add to ${meal.label.lowercase()}", onClick = onAdd)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = Palette.accent)
            Spacer(Modifier.width(6.dp))
            Text(
                buildAnnotatedString {
                    append("Add to ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(meal.label.lowercase()) }
                },
                style = MaterialTheme.typography.labelLarge,
                color = Palette.accent,
            )
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))

@Composable
private fun MealRow(e: FoodEntry, photos: MealPhotos?, fresh: Boolean, onOpen: ((FoodEntry) -> Unit)?, onRemove: ((FoodEntry) -> Unit)?) {
    val glow = remember(e.id) { Animatable(if (fresh) 1f else 0f) }
    val appear = remember(e.id) { Animatable(if (fresh) 0f else 1f) }
    LaunchedEffect(e.id, fresh) {
        if (!fresh) {
            if (appear.value != 1f) appear.snapTo(1f)
            if (glow.value != 0f) glow.snapTo(0f)
            return@LaunchedEffect
        }
        delay(450)
        launch { appear.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 400f)) }
        glow.animateTo(0f, tween(1800))
    }
    val accent = Palette.accent
    val row: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = 0.3f + 0.7f * appear.value; translationY = (1f - appear.value) * -24f }
                .drawBehind { if (glow.value > 0f) drawRoundRect(accent.copy(alpha = 0.14f * glow.value), cornerRadius = CornerRadius(14.dp.toPx())) }
                .clip(RoundedCornerShape(14.dp))
                .background(Palette.surface)
                .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "View ${e.name}") { onOpen(e) } else Modifier)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FoodThumb(e, photos)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    e.portion.ifBlank { "1 portion" },
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(kcalText(e.kcal), style = HeadingNumber.copy(fontSize = 17.sp), color = Palette.textPrimary)
                Spacer(Modifier.width(2.dp))
                Text("kcal", Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            }
        }
    }
    if (onRemove == null) row() else SwipeRow(onDelete = { onRemove(e) }) { row() }
}

@Composable
private fun MealCalories(kcal: Double) {
    val shown by animateFloatAsState(kcal.toFloat(), tween(700), label = "mealKcal")
    Text(kcalText(shown.toDouble()), style = HeadingNumber.copy(fontSize = 28.sp), color = Palette.textPrimary)
}

private const val FOOD_THUMB_MAX_PX = 256

private fun decodeSampled(path: String, maxPx: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    var sample = 1
    if (maxPx > 0) {
        val longest = maxOf(width, height)
        while (longest / (sample * 2) >= maxPx) sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(path, options)?.apply { prepareToDraw() }?.asImageBitmap()
}

/** One photo may back several items. Decoded copies are shared across screens and evicted on replacement. */
internal class MealPhotos(private val store: FoodStore) {
    fun cached(name: String, maxPx: Int = 0): ImageBitmap? = images.get(cacheKey(name, maxPx))

    suspend fun change(entry: FoodEntry, jpeg: ByteArray?): Boolean = withContext(Dispatchers.IO) {
        val changed = store.replacePhoto(entry.id, entry.photo, jpeg)
        if (changed) {
            val next = store.all().firstOrNull { it.id == entry.id }?.photo
            lock.withLock {
                entry.photo?.let(::evictLocked)
                if (next != null && next != entry.photo) evictLocked(next)
                revisions.value += 1
            }
        }
        changed
    }

    suspend fun load(name: String, maxPx: Int = 0): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = cacheKey(name, maxPx)
        repeat(2) {
            val generation = lock.withLock {
                images.get(key)?.let { return@withContext it }
                revisions.value
            }
            val decoded = runCatching {
                store.photoFile(name)?.let { decodeSampled(it.path, maxPx) }
            }.getOrNull() ?: return@withContext null
            val committed = lock.withLock {
                if (revisions.value == generation) {
                    images.get(key) ?: decoded.also { images.put(key, it) }
                } else null
            }
            if (committed != null) return@withContext committed
        }
        null
    }

    companion object {
        private val lock = Mutex()
        private val revisions = MutableStateFlow(0L)
        internal val revision: StateFlow<Long> = revisions.asStateFlow()

        private val images = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
        }

        private fun cacheKey(name: String, maxPx: Int) = "$name:$maxPx"

        private fun evictLocked(name: String) {
            val prefix = "$name:"
            images.snapshot().keys.forEach { key ->
                if (key.startsWith(prefix)) images.remove(key)
            }
        }
    }
}

/** The meal photo an item was read from, or a tile showing how it was logged. */
@Composable
internal fun FoodThumb(e: FoodEntry, photos: MealPhotos?, compact: Boolean = false, fallbackMacro: Macro? = null) {
    val edge = if (compact) 36.dp else 44.dp
    val shape = RoundedCornerShape(13.dp)
    val custom = FoodSymbols.find(e.iconKey)
    val photo = e.photo?.takeIf { custom == null }?.let { name ->
        val revision by MealPhotos.revision.collectAsState()
        val cached = photos?.cached(name, FOOD_THUMB_MAX_PX)
        key(name) {
            produceState(cached, photos, revision) {
                val hit = photos?.cached(name, FOOD_THUMB_MAX_PX)
                value = hit ?: photos?.load(name, FOOD_THUMB_MAX_PX)
            }.value
        }
    }
    val artwork = remember(e.name, e.iconKey, e.photo) { FoodSymbols.illustration(e) }
    val symbol = remember(e.name, custom, e.photo, artwork) {
        custom ?: if (e.photo == null && artwork == null) FoodSymbols.suggest(e.name) else null
    }
    val backdrop = when {
        artwork != null -> Color.Transparent
        fallbackMacro != null && symbol == null -> fallbackMacro.color.copy(alpha = .12f)
        else -> Palette.surfaceHigh
    }
    Box(Modifier.size(edge).clearAndSetSemantics {}.clip(shape).background(backdrop), contentAlignment = Alignment.Center) {
        val p = photo
        if (artwork != null) {
            ResourceImage(artwork, Modifier.size(edge))
        } else if (symbol != null) {
            // A decorative icon stays proportional to the thumbnail even at 200% text size.
            val iconSize = with(LocalDensity.current) { (if (compact) 21.dp else 27.dp).toSp() }
            Text(symbol.glyph, fontSize = iconSize, lineHeight = iconSize, maxLines = 1)
        } else if (p != null) {
            Image(p, null, Modifier.size(edge), contentScale = ContentScale.Crop)
        } else if (fallbackMacro != null) {
            Icon(when (fallbackMacro) {
                Macro.FAT -> Icons.Outlined.WaterDrop
                Macro.PROTEIN -> Icons.Outlined.Egg
                Macro.CARBS -> Icons.Outlined.BakeryDining
            }, null, Modifier.size(20.dp), tint = fallbackMacro.ink)
        } else {
            Icon(e.source.icon(), null, Modifier.size(19.dp), tint = Palette.textSecondary)
        }
    }
}

/** "Protein 15 g" chips: the macro named in its ink, the grams bold, on a very soft tint of it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MacroChips(protein: Double, carbs: Double, fat: Double) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Triple("Protein", protein, ProteinColor to ProteinInk), Triple("Carbs", carbs, CarbColor to CarbInk), Triple("Fat", fat, FatColor to FatInk)).forEach { (name, g, colors) ->
            val (tint, ink) = colors
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = ink)) { append(name) }
                    append(" ")
                    withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) { append(grams(g)) }
                },
                Modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = if (Palette.isDark) 0.14f else 0.10f)).padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

/** The meal it's time for, with nothing in it yet: one tidy row to start it. */
@Composable
internal fun AddMealRow(meal: Meal, onAdd: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .pressSquish()
            .softCard(shape)
            .clickable(role = Role.Button, onClickLabel = "Add ${meal.label.lowercase()}", onClick = onAdd)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(meal.tint().copy(alpha = if (Palette.isDark) 0.2f else 0.15f)), contentAlignment = Alignment.Center) {
            Icon(meal.icon(), null, Modifier.size(24.dp), tint = meal.ink())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    append("Add ")
                    withStyle(SpanStyle(color = Palette.accent)) { append(meal.label.lowercase()) }
                },
                style = HeadingNumber.copy(fontSize = 20.sp), color = Palette.textPrimary, maxLines = 1,
            )
            Text("Nothing logged for ${meal.label.lowercase()} yet", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.textPrimary), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), tint = Palette.background)
        }
    }
}
