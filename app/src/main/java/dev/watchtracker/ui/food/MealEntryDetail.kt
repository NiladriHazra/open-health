package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodSource
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.data.food.amountText
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.components.ResourceImage
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Never infer a recipe's ingredients from other foods logged nearby. */
internal fun FoodEntry.loggedTogether(items: List<FoodEntry>) =
    items.filter { it.id != id && it.meal == meal && it.time == time }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealEntryDetail(
    entry: FoodEntry, items: List<FoodEntry>, photos: MealPhotos?, zone: ZoneId,
    close: () -> Unit, view: (FoodEntry) -> Unit,
    remove: (() -> Unit)? = null, initialMenu: Boolean = false,
    sampleImage: ImageBitmap? = null, samplePhoto: ((Boolean) -> Unit)? = null,
    readings: List<dev.watchtracker.domain.TimedValue> = emptyList(),
    history: List<FoodEntry> = emptyList(),
    displayMg: MutableState<Boolean> = rememberSaveable { mutableStateOf(false) },
    startComparison: Boolean = false,
    sampleTargets: FoodTargets? = null, startHelp: Boolean = false, startCopy: Boolean = false, edit: () -> Unit,
) {
    var label by rememberSaveable(entry.id) { mutableStateOf(false) }
    val related = remember(entry, items) { entry.loggedTogether(items) }
    val display by rememberNutritionDisplay(preview = photos == null)
    val targets = sampleTargets ?: foodTargets(live = photos != null && display.goals)
    val score = remember(entry, targets) { nutritionScore(listOf(entry), targets) }
    var showHelp by rememberSaveable(entry.id) { mutableStateOf(startHelp) }
    var copyFood by remember(entry) { mutableStateOf(photos == null && startCopy) }
    var fullPhoto by rememberSaveable(entry.id, entry.photo) { mutableStateOf(false) }
    val points = remember(entry.time, readings) { mealReadings(entry.time, readings) }
    var inspect by rememberSaveable(entry.id, entry.time) { mutableStateOf<Int?>(null) }
    val clock = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val time = entry.time.atZone(zone).format(DateTimeFormatter.ofPattern("MMM d, yyyy · $clock"))
    var status by remember(entry.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(status) {
        if (status != null) {
            kotlinx.coroutines.delay(3200)
            status = null
        }
    }
    val config = LocalConfiguration.current
    val detailMaxPx = with(LocalDensity.current) {
        maxOf(config.screenWidthDp, config.screenHeightDp).dp.roundToPx()
    }
    val image = entry.photo?.let { name ->
        val revision by MealPhotos.revision.collectAsState()
        val cached = photos?.cached(name, detailMaxPx) ?: sampleImage
        key(name) {
            produceState(cached, photos, detailMaxPx, revision) {
                val hit = photos?.cached(name, detailMaxPx)
                value = hit ?: photos?.load(name, detailMaxPx) ?: sampleImage
            }.value
        }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.95f).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val scroll = key(entry.id) { rememberScrollState() }
            val threshold = with(LocalDensity.current) { (if (image == null) 96.dp else 174.dp).roundToPx() }
            val pinned by remember(scroll, threshold) { derivedStateOf { scroll.value > threshold } }
            val inlineInsight = LocalConfiguration.current.screenHeightDp < 560 || LocalDensity.current.fontScale > 1.3f
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(close) {
                    Icon(Icons.Outlined.Close, "Close food details", tint = Palette.textPrimary)
                }
                if (pinned && status == null) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium,
                        color = Palette.textPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(time, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                } else Spacer(Modifier.weight(1f))
                status?.let { message ->
                    Text(message, Modifier.weight(5f).semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
                Box(Modifier.softCard(CircleShape, 2.dp)) {
                    MealActions(entry, items, photos, initialMenu, samplePhoto, edit, remove, close) { status = it }
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f).fadingEdges(scroll, 12.dp).verticalScroll(scroll).padding(bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (image != null) {
                    Box(Modifier.fillMaxWidth()) {
                        Image(image, "Photo of ${entry.name}", Modifier.fillMaxWidth().padding(bottom = 18.dp)
                            .aspectRatio(2.35f).clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button, onClickLabel = "View full photo") { fullPhoto = true },
                            contentScale = ContentScale.Crop)
                        Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp)
                            .background(Palette.background, RoundedCornerShape(15.dp)).padding(4.dp)) {
                            FoodThumb(entry.copy(photo = null), null, compact = true)
                        }
                    }
                } else {
                    val artwork = remember(entry.name, entry.iconKey) { FoodSymbols.illustration(entry.copy(photo = null)) }
                    Box(Modifier.size(60.dp).softCard(dev.watchtracker.ui.components.CardShape, 3.dp), contentAlignment = Alignment.Center) {
                        if (artwork != null) ResourceImage(artwork, Modifier.size(52.dp))
                        else FoodThumb(entry.copy(photo = null), null)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.name, color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold)
                    Text("${entry.meal.label} · $time", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
                if (score != null) {
                    Row(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp)
                        .clickable(role = Role.Button, onClickLabel = "View score details") { showHelp = true }
                        .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Nutrition score", Modifier.weight(1f), color = Palette.textPrimary,
                            style = MaterialTheme.typography.titleMedium)
                        Text("${score.value}/100", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        val track = Palette.track
                        Canvas(Modifier.size(28.dp)) {
                            val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(track, -90f, 360f, false, style = stroke)
                            drawArc(Brush.linearGradient(listOf(Color(0xFFEC9DCF), Color(0xFF7E7CFE))),
                                -90f, 3.6f * score.value, false, style = stroke)
                        }
                    }
                }
                val facts = listOf(
                    Triple("Calories", kcalText(entry.kcal), Icons.Outlined.LocalFireDepartment),
                    Triple("Fat", amountText(entry.fat), Icons.Outlined.WaterDrop),
                    Triple("Carbs", amountText(entry.carbs), Icons.Outlined.BakeryDining),
                    Triple("Protein", amountText(entry.protein), Icons.Outlined.Egg),
                )
                val compact = LocalDensity.current.fontScale > 1.15f ||
                    LocalConfiguration.current.screenWidthDp < 352 || facts.any { it.second.length > 5 }
                facts.chunked(if (compact) 1 else 2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (title, value, icon) ->
                            val color = when (title) {
                                "Protein" -> ProteinInk
                                "Carbs" -> CarbInk
                                "Fat" -> FatInk
                                else -> Palette.textSecondary
                            }
                            Row(Modifier.weight(1f).softCard(RoundedCornerShape(15.dp), 2.dp)
                                .semantics(mergeDescendants = true) {}.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(icon, null, Modifier.size(38.dp).background(color.copy(alpha = .09f),
                                    RoundedCornerShape(11.dp)).padding(8.dp), tint = color)
                                Column(Modifier.weight(1f)) {
                                    Text(buildAnnotatedString {
                                        append(value)
                                        withStyle(SpanStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium)) {
                                            append(if (title == "Calories") " kcal" else " g")
                                        }
                                    }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                                        color = Palette.textPrimary)
                                    Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(15.dp), 2.dp)
                    .clickable(role = Role.Button, onClickLabel = "Edit serving", onClick = edit)
                    .padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.PieChart, null, Modifier.size(38.dp)
                        .background(Palette.surfaceHigh, RoundedCornerShape(11.dp)).padding(8.dp), tint = Palette.textSecondary)
                    Column(Modifier.weight(1f)) {
                        Text(entry.portion.ifBlank { "1 portion" }, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
                        Text("Serving size", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    }
                    Chevron()
                }
                if (inlineInsight) MealInsight(entry, pinned = false)
                Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(15.dp), 2.dp).clickable(role = Role.Button) { label = true }
                    .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(22.dp), tint = Palette.textSecondary)
                    Text("Nutrition facts", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Chevron()
                }
                Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(15.dp), 2.dp)
                    .clickable(role = Role.Button, onClickLabel = "Review Health Connect copy") { copyFood = true }
                    .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.MonitorHeart, null, Modifier.size(22.dp), tint = Palette.accent)
                    Text("Health Connect copy", Modifier.weight(1f), color = Palette.textPrimary,
                        style = MaterialTheme.typography.titleSmall)
                    Chevron()
                }
                if (readings.isNotEmpty()) ReadingCoverage(points, entry.time) {
                    if (points.isEmpty()) edit() else inspect = points.indexOf(points.maxBy { it.value })
                }
                FoodContributions(entry, targets, score, showHelp) { showHelp = it }
                MealReadings(entry, readings, history, zone, displayMg, startComparison, points) { inspect = points.indexOf(it) }
                if (entry.ingredients.isNotEmpty()) LoggedIngredients(entry)
                val origin = when (entry.source) {
                    FoodSource.BARCODE -> if (entry.barcode != null) "Barcode · ${entry.barcode}" else "Food log"
                    FoodSource.PHOTO -> "Meal photo"
                    FoodSource.TEXT -> "Food log"
                }
                HorizontalDivider(color = Palette.divider)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Food data source", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Text(origin, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
                if (related.isNotEmpty()) {
                    Text("Logged at the same time", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    related.forEach { item ->
                        Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button) { view(item) }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FoodThumb(item, photos, compact = true)
                            Column(Modifier.weight(1f)) {
                                Text(item.name, color = Palette.textPrimary)
                                Text(item.portion.ifBlank { "1 portion" }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            }
                            Chevron()
                        }
                    }
                }
            }
            if (!inlineInsight) MealInsight(entry, pinned)
        }
        if (copyFood) FoodCopySheet(entry, zone, preview = photos == null) { copyFood = false }
        if (label) NutritionLabel(entry.name, listOf(entry)) { label = false }
    inspect?.let { index ->
        if (points.isNotEmpty()) MealReadingDetail(entry.time, points, index, zone, displayMg) { inspect = null }
    }
        if (fullPhoto && image != null) androidx.compose.ui.window.Dialog(
            onDismissRequest = { fullPhoto = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                Image(image, "Full photo of ${entry.name}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    DarkGlass { GlassIconButton({ fullPhoto = false }) { Icon(Icons.Outlined.Close, "Close photo") } }
                }
            }
        }
    }
}

/** Energy percentages use just this entry's logged macros, independent of its label calories. */
@Composable
private fun MealInsight(entry: FoodEntry, pinned: Boolean) {
    val shares = remember(entry) {
        // Keep fractional grams in the calculation and round shares together to total 100%.
        val energy = Macro.entries.map { it.amount(entry) * it.calories * 100 }
        if (energy.any { !it.isFinite() || it < 0 }) emptyList()
        else balanceMacros(100, energy.map { it.roundToInt() }, percent = true)
            ?.let { Macro.entries.zip(it).filter { share -> share.second > 0 }.sortedByDescending { share -> share.second } }
            .orEmpty()
    }
    if (shares.size < 2) return
    val (main, percent) = shares.first()
    val headline = if (percent == shares[1].second) "Macro calorie split"
        else "$percent% of macro calories from ${main.label.lowercase()}"
    var expanded by rememberSaveable(entry.id, pinned) { mutableStateOf(!pinned) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(Modifier.softCard(dev.watchtracker.ui.components.CardShape, 5.dp)
            .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse meal summary" else "Expand meal summary") {
                expanded = !expanded
            }
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .easeHeight().padding(horizontal = 14.dp)) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Atom(size = 28.dp, animated = false)
                Text(headline, Modifier.weight(1f, fill = expanded), style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary)
                Icon(if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                    null, Modifier.size(21.dp), tint = Palette.textSecondary)
            }
            if (expanded) {
                Row(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
                    shares.forEach { (macro, share) ->
                        Box(Modifier.fillMaxHeight().weight(share.toFloat()).background(macro.color))
                    }
                }
                Text(buildAnnotatedString {
                    shares.forEachIndexed { index, (macro, share) ->
                        if (index > 0) append("   ")
                        withStyle(SpanStyle(color = macro.ink, fontWeight = FontWeight.SemiBold)) {
                            append(macro.label)
                        }
                        append(" $share%")
                    }
                }, Modifier.padding(top = 8.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            }
        }
    }
}

@Composable
internal fun LoggedIngredients(entry: FoodEntry, compact: Boolean = false) {
    if (!compact) {
        Text("Ingredients", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        entry.ingredients.forEach { part ->
            Row(Modifier.fillMaxWidth().softCard(RoundedCornerShape(16.dp), 1.dp).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val artwork = remember(part.name) {
                    FoodSymbols.illustration(entry.copy(name = part.name, photo = null, iconKey = null))
                }
                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                    if (artwork != null) ResourceImage(artwork, Modifier.fillMaxSize())
                    else Text(foodSymbol(part.name, "🥣"), fontSize = with(LocalDensity.current) { 25.dp.toSp() })
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(part.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    val size = part.portion.ifBlank { "1 portion" }
                    Text(if (part.quantity == 1.0) size else "${amountText(part.quantity)} × $size",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
        }
        return
    }
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = if (!expanded) 4.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ingredients · ${entry.ingredients.size}", Modifier.weight(1f),
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = Palette.accent)
        }
        if (expanded) entry.ingredients.forEach { part ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(part.name, Modifier.weight(1f), color = Palette.textPrimary)
                val size = part.portion.ifBlank { "1 portion" }
                Text(if (part.quantity == 1.0) size else "${amountText(part.quantity)} × $size",
                    Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, color = Palette.textSecondary)
            }
        }
    }
}
