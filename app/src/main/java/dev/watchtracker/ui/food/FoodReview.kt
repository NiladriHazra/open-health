package dev.watchtracker.ui.food

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.inProgress
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.components.StatusText
import android.graphics.ImageDecoder
import androidx.compose.foundation.layout.PaddingValues
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.food.IncompletePhotoReview
import dev.watchtracker.data.food.MEAL_DESCRIPTION_LIMIT
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.screens.CoachDraft
import androidx.compose.ui.platform.LocalFocusManager
import java.nio.ByteBuffer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.BarcodeResult
import dev.watchtracker.data.food.Confidence
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodSource
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.FoodVerdict
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.MealEstimate
import dev.watchtracker.data.food.OpenFoodFacts
import dev.watchtracker.data.food.Portion
import dev.watchtracker.data.food.withNutrient
import dev.watchtracker.data.food.amountText
import dev.watchtracker.data.food.Product
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.SkeletonBlock
import dev.watchtracker.ui.components.SkeletonLine
import dev.watchtracker.ui.components.emphasized
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.rememberShimmer
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Shared look for the food screens.
// ---------------------------------------------------------------------------------------------

internal val FatColor = Color(0xFF7FA6FF)
internal val CarbColor = Color(0xFFFFA62B)
internal val ProteinColor = Color(0xFFFF5E9E)
/** The macro colours deep enough to set words in: the deep shade on light, the bright one on dark. */
internal val ProteinInk: Color get() = if (Palette.isDark) Color(0xFFFF7FB2) else Color(0xFFC93A76)
internal val CarbInk: Color get() = if (Palette.isDark) Color(0xFFFFB54F) else Color(0xFFB66A00)
internal val FatInk: Color get() = if (Palette.isDark) Color(0xFF9DBBFF) else Color(0xFF3D68D1)
internal val GoodInk = Color(0xFF2FB872)
internal val CautionInk = Color(0xFFF08A3A)

/** The app's card. */
internal fun Modifier.softCard(shape: Shape = dev.watchtracker.ui.components.CardShape, elevation: Dp = 6.dp): Modifier = cardSurface(shape, elevation)

internal val HeadingNumber = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, letterSpacing = (-0.4).sp)

internal fun kcalText(v: Double): String = "%,d".format(Locale.US, v.roundToInt())

internal fun grams(v: Double): String = if (v in 0.05..9.95) String.format(Locale.US, "%.1f g", v).replace(".0 g", " g") else "${v.roundToInt()} g"

/** Model text in the UI never carries em or en dashes. */
internal fun String.plain(): String = replace(" — ", ", ").replace("—", ", ").replace(" – ", ", ").replace("–", "-").trim()

@Composable
internal fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier.ownRow(), enabled, tint = Palette.textPrimary, minHeight = 42.dp, busy = label.inProgress) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp))
        StatusText(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }

@Composable
internal fun SecondaryButton(label: String, icon: ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier, minHeight = 40.dp, padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), gap = 6.dp) {
        if (icon != null) Icon(icon, null, Modifier.size(17.dp))
        Text(label, maxLines = 1)
    }

/** Protein, carbs and fat as one split bar with grams beneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MacroSplit(protein: Double, carbs: Double, fat: Double, modifier: Modifier = Modifier, barHeight: Dp = 8.dp, legend: Boolean = true) {
    val p by animateFloatAsState((protein * 4).toFloat(), tween(500), label = "p")
    val c by animateFloatAsState((carbs * 4).toFloat(), tween(500), label = "c")
    val f by animateFloatAsState((fat * 9).toFloat(), tween(500), label = "f")
    Column(modifier) {
        val track = Palette.track
        Canvas(Modifier.fillMaxWidth().height(barHeight)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = r)
            val total = p + c + f
            if (total <= 0f) return@Canvas
            val gap = 2.dp.toPx()
            val parts = listOf(ProteinColor to p, CarbColor to c, FatColor to f).filter { it.second > 0.5f }
            // Tiny parts still show as a dot; the others give up that room so the bar never overflows.
            val usable = size.width - gap * (parts.size - 1).coerceAtLeast(0)
            val minW = size.height
            val small = parts.count { usable * it.second / total < minW }
            val bigTotal = parts.filter { usable * it.second / total >= minW }.sumOf { it.second.toDouble() }.toFloat()
            val room = (usable - small * minW).coerceAtLeast(0f)
            var x = 0f
            parts.forEach { (color, v) ->
                val w = if (usable * v / total < minW || bigTotal <= 0f) minW else room * v / bigTotal
                drawRoundRect(color, Offset(x, 0f), Size(w.coerceAtMost(size.width - x), size.height), r)
                x += w + gap
            }
        }
        if (legend) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MacroLegend("Protein", protein, ProteinInk)
                MacroLegend("Carbs", carbs, CarbInk)
                MacroLegend("Fat", fat, FatInk)
            }
        }
    }
}

/** "15 g Protein": the grams bold, the macro named in its own ink, so no legend is needed. */
@Composable
private fun MacroLegend(label: String, g: Double, color: Color) {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) { append(grams(g)) }
            append(" ")
            withStyle(androidx.compose.ui.text.SpanStyle(color = color)) { append(label) }
        },
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
    )
}

// ---------------------------------------------------------------------------------------------
// The review sheet: one sheet for every way in, from typing or loading through to logging.
// ---------------------------------------------------------------------------------------------

/** Where a review starts: a photo, words, a barcode, an entry already logged, or a problem before any of those. */
internal sealed interface Capture {
    class Photo(val image: ImageBitmap, val jpeg: ByteArray) : Capture

    /** Words to estimate; with [submit] false the sheet asks for them first, starting from [text]. */
    data class Words(
        val text: String,
        val submit: Boolean = text.isNotBlank(),
        val photos: CoachAttachment? = null,
        val picker: MealPicker? = null,
    ) : Capture

    data class Barcode(val code: String) : Capture

    /** Confirmed multi-scan items already have their labels. Never send them through estimation. */
    data class Scanned(val items: List<FoodEntry>) : Capture

    data class Existing(val entry: FoodEntry) : Capture

    data class Problem(val title: String, val detail: String) : Capture
}

internal sealed interface Stage {
    data object Input : Stage
    data object Loading : Stage
    data class PhotoEstimate(val summary: String) : Stage
    data class Ready(val summary: String?, val product: Product?) : Stage
    data class Missing(val code: String, val listed: BarcodeResult.NoNutrition?) : Stage
    data class Failed(val title: String, val detail: String, val canRetry: Boolean) : Stage
}

internal data class ReviewRow(val key: String, val portion: Portion, val removed: Boolean = false)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun FoodReviewSheet(
    capture: Capture,
    foodAi: FoodAi,
    about: String,
    logDate: LocalDate,
    totals: (LocalDate) -> FoodTotals,
    defaultMeal: Meal,
    onCapture: (Capture) -> Unit,
    onSnap: () -> Unit,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
    onLog: (List<FoodEntry>, Meal, Instant?) -> Unit,
    onSave: (FoodEntry) -> Unit,
    onDelete: (FoodEntry) -> Unit,
    /** Foods logged before, offered as one-tap chips while describing. */
    recent: List<FoodEntry> = emptyList(),
) {
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var selectedAt by remember(capture) { mutableStateOf<Instant?>(null) }
    var meal by remember(capture) { mutableStateOf((capture as? Capture.Existing)?.entry?.meal ?: defaultMeal) }
    var rows by remember(capture) {
        mutableStateOf(when (capture) {
            is Capture.Existing -> listOf(ReviewRow(capture.entry.id, Portion.of(capture.entry)))
            is Capture.Scanned -> capture.items.map { ReviewRow(it.id, Portion.of(it)) }
            else -> emptyList()
        })
    }
    var attempt by remember(capture) { mutableIntStateOf(0) }
    var stage by remember(capture) {
        mutableStateOf(
            when {
                capture is Capture.Words && !capture.submit -> Stage.Input
                capture is Capture.Existing || capture is Capture.Scanned -> Stage.Ready(null, null)
                else -> Stage.Loading
            },
        )
    }

    fun estimated(e: MealEstimate) = e.items.map { ReviewRow(UUID.randomUUID().toString(), Portion.of(it)) }

    LaunchedEffect(capture, attempt) {
        stage = when (val c = capture) {
            is Capture.Words -> if (!c.submit) Stage.Input else {
                Stage.Loading.also { stage = it }
                try {
                    val estimate = if (c.photos == null) foodAi.estimateText(c.text, meal)
                        else foodAi.estimatePhotos(c.photos.pages, c.text, meal)
                    if (estimate.items.isEmpty()) Stage.Failed("No food found", "Edit the meal and try again.", canRetry = false)
                    else {
                        rows = estimated(estimate)
                        if (c.photos != null) Stage.PhotoEstimate(estimate.summary.plain())
                        else Stage.Ready(estimate.summary.plain(), null)
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    when {
                        e is IncompletePhotoReview -> Stage.Failed("Couldn’t review every photo", "Check the photos or describe the meal.", true)
                        c.photos != null && e !is java.io.IOException -> Stage.Failed("Photo review unavailable", "Try again or enter the meal in words.", true)
                        else -> failure(e)
                    }
                }
            }
            is Capture.Photo -> {
                stage = Stage.Loading
                try {
                    val e = foodAi.estimatePhoto(c.jpeg, null, meal)
                    if (e.items.isEmpty()) {
                        Stage.Failed("No food spotted", "Try another photo or describe the meal.", canRetry = false)
                    } else {
                        rows = estimated(e)
                        Stage.PhotoEstimate(e.summary.plain())
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    failure(e)
                }
            }
            is Capture.Barcode -> {
                stage = Stage.Loading
                when (val r = OpenFoodFacts.find(c.code)) {
                    is BarcodeResult.Invalid -> Stage.Failed("Check the barcode", "Enter the number printed below the bars", canRetry = false)
                    is BarcodeResult.Found -> { rows = listOf(ReviewRow(r.product.barcode, Portion.of(r.product, meal))); Stage.Ready(null, r.product) }
                    is BarcodeResult.NoNutrition -> Stage.Missing(r.barcode, r)
                    is BarcodeResult.NotFound -> Stage.Missing(r.barcode, null)
                    is BarcodeResult.Offline -> Stage.Failed("Couldn't reach the food database", "Check your connection and try again", canRetry = true)
                }
            }
            is Capture.Existing, is Capture.Scanned -> return@LaunchedEffect
            is Capture.Problem -> Stage.Failed(c.title, c.detail, canRetry = false)
        }
        when (stage) {
            is Stage.Ready, is Stage.PhotoEstimate -> haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            is Stage.Failed, is Stage.Missing -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            else -> Unit
        }
    }

    var closing by remember { mutableStateOf(false) }
    fun close(after: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            try {
                sheetState.hide()
                after()
            } finally {
                closing = false
            }
        }
    }

    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Palette.background) {
        AnimatedContent(
            targetState = stage,
            contentKey = { it::class },
            transitionSpec = { (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(260)) { it / 14 }) togetherWith fadeOut(tween(120)) },
            label = "stage",
        ) { s ->
            when (s) {
                // A typed barcode (the digits under the bars) is looked up like a scanned one.
                Stage.Input -> DescribeInput(
                    initial = capture as? Capture.Words ?: Capture.Words(""),
                    recent = recent,
                    meal = meal,
                    onRecent = { r -> haptics.performHapticFeedback(HapticFeedbackType.Confirm); close { onLog(listOf(r), meal, null) } },
                ) { text, photos ->
                    onCapture(if (photos == null && BARCODE.matches(text)) Capture.Barcode(text)
                        else Capture.Words(text, submit = true, photos = photos))
                }
                Stage.Loading -> LoadingBody(capture) {
                    if (capture is Capture.Words) onCapture(capture.copy(submit = false, picker = null))
                }
                is Stage.PhotoEstimate -> PhotoEstimateReady(
                    rows = rows,
                    review = { stage = Stage.Ready(s.summary, null) },
                    dismiss = { close(onDismiss) },
                )
                is Stage.Failed -> ProblemBody(
                    expression = AtomExpression.CONFUSED,
                    title = s.title,
                    detail = s.detail,
                    dismiss = { close(onDismiss) },
                    retry = if (s.canRetry) ({ attempt++ }) else null,
                    capture = capture,
                    onSnap = onSnap,
                    onScan = { close(onScan) },
                    onDescribe = { onCapture((capture as? Capture.Words)?.copy(submit = false, picker = null) ?: Capture.Words("")) },
                )
                is Stage.Missing -> ProblemBody(
                    expression = AtomExpression.CURIOUS,
                    title = if (s.listed != null) "Found it, but no nutrition facts" else "Not in the food database yet",
                    detail = s.listed?.let { listOfNotNull(it.brand, it.name).joinToString(" ").ifBlank { null } } ?: "Barcode ${s.code}",
                    retry = null,
                    capture = capture,
                    onSnap = onSnap,
                    onScan = { close(onScan) },
                    onDescribe = {
                        val name = s.listed?.let { listOfNotNull(it.brand, it.name).joinToString(" ") }.orEmpty()
                        onCapture(Capture.Words(name, submit = false))
                    },
                )
                is Stage.Ready -> ReadyBody(
                    capture = capture,
                    ready = s,
                    ingredientHistory = recent,
                    rows = rows,
                    onRows = { rows = it },
                    meal = meal,
                    onMeal = { meal = it },
                    foodAi = foodAi,
                    about = about,
                    today = totals(selectedAt?.atZone(ZoneId.systemDefault())?.toLocalDate() ?: logDate),
                    logDate = logDate,
                    selectedAt = selectedAt,
                    chooseTime = { selectedAt = it },
                    onLog = { list ->
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        val existing = (capture as? Capture.Existing)?.entry
                        if (existing != null) {
                            val updated = editedMeal(existing, list.first(), selectedAt)
                            close { onSave(updated) }
                        } else close { onLog(list, meal, selectedAt) }
                    },
                    onDelete = { e -> haptics.performHapticFeedback(HapticFeedbackType.Confirm); close { onDelete(e) } },
                )
            }
        }
    }
}

private val BARCODE = Regex("""[0-9][0-9\s-]{6,}""")

private fun failure(t: Throwable): Stage.Failed {
    val offline = generateSequence(t) { it.cause }.any { it is java.io.IOException }
    return if (offline) {
        Stage.Failed("You look offline", "Check your connection and try again", canRetry = true)
    } else {
        Stage.Failed("Atom couldn't finish that", "Atom is busy right now, try again in a moment", canRetry = true)
    }
}

// ---------------------------------------------------------------------------------------------
// Input.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun DescribeInput(
    initial: Capture.Words, recent: List<FoodEntry>, meal: Meal, onRecent: (FoodEntry) -> Unit,
    allowPicker: Boolean = true,
    submitLabel: String? = null,
    onSubmit: (String, CoachAttachment?) -> Unit,
) {
    val draft = remember { CoachDraft().apply { file = initial.photos } }
    var text by rememberSaveable(initial.text) { mutableStateOf(initial.text) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    val input = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var describePhoto by remember { mutableStateOf(false) }
    LaunchedEffect(describePhoto) {
        if (describePhoto) {
            focus.requestFocus()
            input?.show()
            describePhoto = false
        }
    }
    val canSubmit = !draft.loading && draft.issue == null && text.length <= MEAL_DESCRIPTION_LIMIT &&
        (text.isNotBlank() || draft.file != null)
    LaunchedEffect(Unit) {
        if (allowPicker && initial.picker == null && initial.photos == null) {
            delay(250)
            runCatching { focus.requestFocus() }
        }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).navigationBarsPadding().imePadding()
        .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 14.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("What are you eating?", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                    color = Palette.textPrimary)
                Atom(size = 30.dp, expression = AtomExpression.CURIOUS, motion = AtomMotion.IDLE, appear = false)
            }
            Spacer(Modifier.height(16.dp))
            val shape = RoundedCornerShape(20.dp)
            Box(Modifier.fillMaxWidth().softCard(shape).padding(16.dp)) {
                if (text.isEmpty()) Text("2 rotis, dal and a bowl of rice", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                BasicTextField(
                    text, { text = it },
                    Modifier.fillMaxWidth().focusRequester(focus),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                    cursorBrush = SolidColor(Palette.textPrimary),
                    minLines = 2, maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard.clearFocus() }),
                )
            }
            if (text.length > MEAL_DESCRIPTION_LIMIT) Text("Use $MEAL_DESCRIPTION_LIMIT characters or fewer.",
                color = Palette.critical, style = MaterialTheme.typography.bodySmall)
            MealPhotoPicker(draft, initial.picker, enabled = allowPicker) { describePhoto = true }
            if (recent.isNotEmpty() && text.isBlank() && draft.file == null && !draft.loading && draft.issue == null) {
                Spacer(Modifier.height(16.dp))
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append("Quick add to ")
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.accent, fontWeight = FontWeight.SemiBold)) { append(meal.label.lowercase()) }
                    },
                    style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.lazy.LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                ) {
                    items(recent.size, key = { recent[it].id }) { i -> RecentChip(recent[i]) { onRecent(recent[i]) } }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val label = submitLabel ?: when {
            !allowPicker -> "Continue"
        draft.file != null -> "Send to Atom"
            BARCODE.matches(text.trim()) -> "Look up barcode"
            else -> "Estimate meal"
        }
        PrimaryButton(label, enabled = canSubmit) {
            keyboard.clearFocus()
            onSubmit(text.trim(), draft.file)
        }
    }
}

/** A food logged before: its name and calories, added again with one tap. */
@Composable
private fun RecentChip(r: FoodEntry, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.pressSquish().softCard(shape, elevation = 2.dp).clickable(role = Role.Button, onClickLabel = "Add ${r.name}", onClick = onClick)
            .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            val custom = FoodSymbols.find(r.iconKey)
            if (custom != null) Text(custom.glyph, fontSize = 16.sp)
            else Icon(Icons.Outlined.Add, null, Modifier.size(14.dp), tint = Palette.textPrimary)
        }
        Spacer(Modifier.width(8.dp))
        Text(r.name, Modifier.widthIn(max = 170.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(6.dp))
        Text(kcalText(r.kcal), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Loading: Atom at work over the photo, the words or the barcode, with the result's shape below.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun LoadingBody(capture: Capture, cancel: () -> Unit) {
    if (capture is Capture.Words) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (capture.photos != null) MealPhotoStrip(capture.photos)
            else Atom(size = 74.dp, motion = AtomMotion.THINK, appear = false)
            Text("Processing your foods", style = MaterialTheme.typography.titleLarge,
                color = Palette.textPrimary, textAlign = TextAlign.Center)
            ThinkingDots(label = "Estimating portions and nutrition", face = false)
            Text("Keep this sheet open to review your meal.", style = MaterialTheme.typography.bodyMedium,
                color = Palette.textSecondary, textAlign = TextAlign.Center)
            SecondaryButton("Cancel", null, Modifier.fillMaxWidth(), cancel)
        }
        return
    }
    val (lines, motion) = when {
        capture is Capture.Photo ->
            listOf("Looking at your plate", "Spotting each food", "Sizing up portions", "Working out the nutrition") to AtomMotion.READING
        capture is Capture.Barcode -> listOf("Looking up ${capture.code}", "Checking the food database", "Reading the label") to AtomMotion.LOOK_AROUND
        else -> listOf("Reading what you ate", "Picking typical portions", "Adding up the nutrition") to AtomMotion.TYPING
    }
    var index by remember(lines) { mutableIntStateOf(0) }
    LaunchedEffect(lines) {
        while (index < lines.lastIndex) { delay(1700); index++ }
    }
    val shimmer = rememberShimmer()
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.93f).navigationBarsPadding().padding(horizontal = 20.dp).padding(top = 6.dp)) {
        when (capture) {
            is Capture.Photo -> PhotoHeader(capture.image, emptyList(), scanning = true, onChip = {})
            is Capture.Barcode -> Row(verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(shimmer, Modifier.size(76.dp), RoundedCornerShape(18.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonLine(shimmer, 0.85f, 18.dp)
                    SkeletonLine(shimmer, 0.5f, 12.dp)
                    SkeletonLine(shimmer, 0.65f, 22.dp)
                }
            }
            else -> Unit
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Atom(size = 36.dp, expression = AtomExpression.FOCUSED, motion = motion, appear = false)
            Spacer(Modifier.width(12.dp))
            Column {
                AnimatedContent(
                    lines[index],
                    transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                    label = "status",
                ) { Text(it, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1) }
                Text("Usually a few seconds", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
        }
        Spacer(Modifier.height(20.dp))
        SkeletonLine(shimmer, 0.42f, 34.dp)
        Spacer(Modifier.height(12.dp))
        SkeletonBlock(shimmer, Modifier.fillMaxWidth().height(8.dp), RoundedCornerShape(50))
        Spacer(Modifier.height(18.dp))
        repeat(if (capture is Capture.Barcode) 1 else 2) {
            SkeletonItem(shimmer)
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SkeletonItem(shimmer: androidx.compose.runtime.State<Float>) {
    Column(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonLine(shimmer, 0.6f, 16.dp)
                SkeletonLine(shimmer, 0.8f, 11.dp)
            }
            Spacer(Modifier.width(16.dp))
            SkeletonBlock(shimmer, Modifier.size(width = 52.dp, height = 28.dp), RoundedCornerShape(8.dp))
        }
        SkeletonBlock(shimmer, Modifier.fillMaxWidth().height(6.dp), RoundedCornerShape(50))
        SkeletonBlock(shimmer, Modifier.fillMaxWidth(0.62f).height(44.dp), RoundedCornerShape(50))
    }
}

@Composable
private fun PhotoHeader(photos: CoachAttachment, rows: List<ReviewRow>, scanning: Boolean, onChip: (ReviewRow) -> Unit) {
    val page = photos.pages.singleOrNull()
    if (page == null) {
        MealPhotoStrip(photos)
        return
    }
    val image by produceState<ImageBitmap?>(null, page) {
        value = withContext(Dispatchers.Default) {
            android.graphics.BitmapFactory.decodeByteArray(page, 0, page.size)?.asImageBitmap()
        }
    }
    val preview = image
    if (preview == null) Spacer(Modifier.height(230.dp))
    else PhotoHeader(preview, rows, scanning, onChip)
}

/** The photo itself; while Atom reads it a scan line sweeps over and the corners frame it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoHeader(image: ImageBitmap, rows: List<ReviewRow>, scanning: Boolean, onChip: (ReviewRow) -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().height(230.dp).shadow(4.dp, shape, ambientColor = Color.Black.copy(alpha = 0.08f)).clip(shape).background(Palette.surfaceHigh)) {
        Image(image, "Your meal photo", Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        if (scanning) {
            val t by rememberInfiniteTransition(label = "scan").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse), label = "line")
            Canvas(Modifier.matchParentSize()) {
                drawRect(Color.Black.copy(alpha = 0.22f))
                val y = size.height * (0.08f + 0.84f * t)
                drawRect(
                    Brush.verticalGradient(0f to Color.Transparent, 1f to Color.White.copy(alpha = 0.28f), startY = y - 70.dp.toPx(), endY = y),
                    topLeft = Offset(0f, y - 70.dp.toPx()), size = Size(size.width, 70.dp.toPx()),
                )
                drawLine(Color.White.copy(alpha = 0.95f), Offset(16.dp.toPx(), y), Offset(size.width - 16.dp.toPx(), y), 2.dp.toPx(), cap = StrokeCap.Round)
                // Viewfinder corners.
                val m = 16.dp.toPx()
                val l = 22.dp.toPx()
                val w = 3.dp.toPx()
                val c = Color.White.copy(alpha = 0.9f)
                listOf(Offset(m, m) to Offset(1f, 1f), Offset(size.width - m, m) to Offset(-1f, 1f), Offset(m, size.height - m) to Offset(1f, -1f), Offset(size.width - m, size.height - m) to Offset(-1f, -1f)).forEach { (p, d) ->
                    drawLine(c, p, Offset(p.x + l * d.x, p.y), w, cap = StrokeCap.Round)
                    drawLine(c, p, Offset(p.x, p.y + l * d.y), w, cap = StrokeCap.Round)
                }
            }
        } else if (rows.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                    .padding(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 10.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows.forEach { r ->
                        val e = r.portion.entry(Meal.SNACK)
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = if (r.removed) 0.45f else 0.94f))
                                .clickable(role = Role.Button) { onChip(r) }.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                e.name, Modifier.widthIn(max = 150.dp),
                                style = MaterialTheme.typography.labelLarge.copy(textDecoration = if (r.removed) TextDecoration.LineThrough else null),
                                color = Color(0xFF14161A), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(kcalText(e.kcal), style = MaterialTheme.typography.labelMedium, color = Color(0xFF5D6470))
                        }
                    }
                }
            }
        }
    }
}

/** What the person typed, and what Atom took it to mean once it has. */
@Composable
private fun YouSaid(text: String, summary: String?) {
    Column(Modifier.fillMaxWidth().softCard().padding(16.dp)) {
        Text("You said", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Text("“${text.trim()}”", style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (!summary.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                Atom(size = 26.dp, expression = AtomExpression.HAPPY, motion = AtomMotion.NOD, appear = false)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Atom understood", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    Text(emphasized(summary), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Problems: friendly, with a way forward.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ProblemBody(
    expression: AtomExpression,
    title: String,
    detail: String,
    retry: (() -> Unit)?,
    capture: Capture,
    onSnap: () -> Unit,
    onScan: () -> Unit,
    onDescribe: () -> Unit,
    dismiss: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (capture is Capture.Photo) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Image(capture.image, null, Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop)
                Box(Modifier.padding(0.dp).size(34.dp).clip(CircleShape).background(Palette.background), contentAlignment = Alignment.Center) {
                    Atom(size = 28.dp, expression = expression, motion = AtomMotion.SHAKE, appear = false)
                }
            }
        } else {
            Atom(size = 64.dp, expression = expression, motion = if (expression == AtomExpression.CURIOUS) AtomMotion.LOOK_AROUND else AtomMotion.SHAKE, appear = false)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(detail.plain(), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        if (retry != null) {
            PrimaryButton("Try again", icon = Icons.Outlined.Refresh, onClick = retry)
            Spacer(Modifier.height(10.dp))
        }
        if (capture is Capture.Barcode) {
            SecondaryButton("Edit barcode", Icons.Outlined.QrCodeScanner, Modifier.fillMaxWidth(), onScan)
            Spacer(Modifier.height(10.dp))
        }
        if (capture is Capture.Words && retry == null) {
            PrimaryButton("Edit meal", icon = Icons.Outlined.Edit, onClick = onDescribe)
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when (capture) {
                is Capture.Barcode -> {
                    SecondaryButton("Snap it", Icons.Outlined.CameraAlt, Modifier.weight(1f), onSnap)
                    SecondaryButton("Describe", Icons.Outlined.Edit, Modifier.weight(1f), onDescribe)
                }
                is Capture.Words -> SecondaryButton("Edit meal", Icons.Outlined.Edit, Modifier.fillMaxWidth(), onDescribe)
                is Capture.Photo -> {
                    SecondaryButton("Retake", Icons.Outlined.CameraAlt, Modifier.weight(1f), onSnap)
                    SecondaryButton("Describe in words", Icons.Outlined.Edit, Modifier.weight(1.4f), onDescribe)
                }
                else -> {
                    SecondaryButton("Snap a photo", Icons.Outlined.CameraAlt, Modifier.weight(1f), onSnap)
                    SecondaryButton("Describe", Icons.Outlined.Edit, Modifier.weight(1f), onDescribe)
                }
            }
        }
        if (dismiss != null) TextButton(dismiss, Modifier.fillMaxWidth()) {
            Text("Dismiss", color = Palette.textSecondary)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ready: the result to check, adjust and log.
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReadyBody(
    capture: Capture,
    ready: Stage.Ready,
    rows: List<ReviewRow>,
    onRows: (List<ReviewRow>) -> Unit,
    meal: Meal,
    onMeal: (Meal) -> Unit,
    foodAi: FoodAi?,
    about: String,
    today: FoodTotals,
    onLog: (List<FoodEntry>) -> Unit,
    onDelete: (FoodEntry) -> Unit,
    barcodes: IngredientBarcodes = remember { IngredientBarcodes() },
    logDate: LocalDate = LocalDate.now(),
    selectedAt: Instant? = null,
    startPicker: Instant? = null,
    startSummary: Boolean = false,
    initialFavorite: Boolean = false,
    chooseTime: (Instant) -> Unit = {},
    ingredientHistory: List<FoodEntry> = emptyList(),
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val scroll = rememberScrollState()
    val requesters = remember { mutableStateMapOf<String, BringIntoViewRequester>() }
    var flash by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val existing = (capture as? Capture.Existing)?.entry
    val included = rows.filterNot { it.removed }.map { it.portion.entry(meal) }
    val kcal = included.sumOf { it.kcal }
    var summary by rememberSaveable { mutableStateOf(startSummary) }
    if (summary && included.isNotEmpty()) NutritionLabel("Log summary · ${meal.label}", included) { summary = false }
    val defaultTime = remember(logDate, existing?.time, meal) {
        existing?.time ?: mealLogTime(meal, logDate, ZoneId.systemDefault(), Instant.now())
    }
    var picked by remember { mutableStateOf<Instant?>(null) }

    fun update(key: String, change: (ReviewRow) -> ReviewRow) = onRows(rows.map { if (it.key == key) change(it) else it })

    var scanMore by rememberSaveable { mutableStateOf(false) }
    if (scanMore && existing == null) BarcodeBatchSheet(barcodes, rows.filterNot { it.removed }.mapNotNull { it.portion.base.barcode },
        close = { scanMore = false }) { additions ->
        val codes = additions.mapNotNull { it.barcode?.let(::barcodeKey) }.toSet()
        val retained = rows.filterNot { it.removed && it.portion.base.barcode?.let { code -> barcodeKey(code) in codes } == true }
        onRows(retained + additions.map { ReviewRow(UUID.randomUUID().toString(), Portion.of(it)) })
        scanMore = false
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.93f).imePadding()) {
        if (existing == null) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text("Log food", Modifier.padding(horizontal = 52.dp), style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center, color = Palette.textPrimary)
            IconButton({ scanMore = true }, Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Outlined.QrCodeScanner, "Scan barcode", tint = Palette.textPrimary)
            }
        }
        Column(
            Modifier.weight(1f).fadingEdges(scroll).verticalScroll(scroll).padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 12.dp),
        ) {
            when {
                capture is Capture.Photo -> {
                    PhotoHeader(capture.image, rows, scanning = false) { r ->
                        scope.launch { requesters[r.key]?.bringIntoView() }
                        flash = r.key to ((flash?.second ?: 0) + 1)
                    }
                    if (!ready.summary.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Atom(size = 26.dp, expression = AtomExpression.HAPPY, motion = AtomMotion.NOD, appear = false)
                            Spacer(Modifier.width(10.dp))
                            Text(emphasized(ready.summary), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                        }
                    }
                }
                capture is Capture.Words -> {
                    if (capture.photos != null) {
                        PhotoHeader(capture.photos, rows, scanning = false) { row ->
                            scope.launch { requesters[row.key]?.bringIntoView() }
                            flash = row.key to ((flash?.second ?: 0) + 1)
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (capture.text.isNotBlank()) YouSaid(capture.text, ready.summary)
                    else ready.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary) }
                }
                ready.product != null -> ProductHeader(ready.product)
                existing != null -> {
                    EditFoodHeader(existing, preview = foodAi == null, initial = initialFavorite)
                }
            }
            Spacer(Modifier.height(18.dp))

            // Multi-item drafts already have a pinned summary, including when scrolled.
            if (existing != null) {
                val shown by animateFloatAsState(kcal.toFloat(), tween(450), label = "total")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(kcalText(shown.toDouble()), style = HeadingNumber.copy(fontSize = 32.sp), color = Palette.textPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("kcal", Modifier.padding(bottom = 7.dp), style = HeadingNumber.copy(fontSize = 18.sp), color = Palette.textSecondary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${included.size} ${if (included.size == 1) "item" else "items"}",
                        Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                MacroSplit(included.sumOf { it.protein }, included.sumOf { it.carbs }, included.sumOf { it.fat }, barHeight = 10.dp)
                Spacer(Modifier.height(18.dp))
            }
            RubberSegment(Meal.entries.map { it.label }, meal.ordinal, { onMeal(Meal.entries[it]) }, height = 42.dp)
            Spacer(Modifier.height(18.dp))

            Text(if (existing != null) "Portion" else "Items", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { r ->
                    val req = requesters.getOrPut(r.key) { BringIntoViewRequester() }
                    ItemCard(
                        row = r,
                        flash = flash?.takeIf { it.first == r.key }?.second ?: 0,
                        removable = existing == null,
                        source = r.portion.base.source,
                        barcodes = barcodes, ingredientHistory = ingredientHistory,
                        onChange = { p -> update(r.key) { it.copy(portion = p) } },
                        onRemove = { haptics.performHapticFeedback(HapticFeedbackType.ToggleOff); update(r.key) { it.copy(removed = true) } },
                        onRestore = { haptics.performHapticFeedback(HapticFeedbackType.ToggleOn); update(r.key) { it.copy(removed = false) } },
                        modifier = Modifier.bringIntoViewRequester(req),
                    )
                }
                if (existing != null) {
                    included.singleOrNull()?.takeIf { it.ingredients.isNotEmpty() }?.let { LoggedIngredients(it, compact = true) }
                }
                if (existing == null && foodAi != null) {
                    val latestRows by androidx.compose.runtime.rememberUpdatedState(rows)
                    AddItem(foodAi, meal) { added ->
                        onRows(latestRows + added.items.map { ReviewRow(UUID.randomUUID().toString(), Portion.of(it)) })
                    }
                }
            }
            if (foodAi != null && existing == null && included.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Meal insights", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Spacer(Modifier.height(10.dp))
                val key = "${selectedAt ?: logDate}|" + included.joinToString("|") { "${it.name}:${(it.kcal / 10).roundToInt()}" }
                // Barcode lookup does not grant permission to send product names or meal context to Atom.
                val hasScan = capture is Capture.Scanned || capture is Capture.Barcode ||
                    included.any { it.source == FoodSource.BARCODE }
                var ask by remember(included, selectedAt) { mutableStateOf(false) }
                if (hasScan && !ask) {
                    SecondaryButton("Ask Atom about this meal", null, Modifier.fillMaxWidth()) { ask = true }
                } else VerdictCard(key) { foodAi.verdict(included, about, today) }
            }
        }
        if (existing == null && included.isNotEmpty()) {
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val wide = config.screenWidthDp / LocalDensity.current.fontScale >= 356
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "View log summary") { summary = true }
                .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${kcalText(kcal)} kcal", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = Palette.textPrimary)
                if (wide) {
                    Text("F ${grams(included.sumOf { it.fat })}", color = FatInk, style = MaterialTheme.typography.labelMedium)
                    Text("C ${grams(included.sumOf { it.carbs })}", color = CarbInk, style = MaterialTheme.typography.labelMedium)
                    Text("P ${grams(included.sumOf { it.protein })}", color = ProteinInk, style = MaterialTheme.typography.labelMedium)
                } else Text("Summary", color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                dev.watchtracker.ui.components.Chevron()
            }
        }
        MealTimeRow(selectedAt ?: picked ?: defaultTime, startPicker) {
            picked = it
            chooseTime(it)
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (existing != null) {
                GlassIconButton({ onDelete(existing) }, size = 54.dp) { Icon(Icons.Outlined.DeleteOutline, "Delete entry", Modifier.size(22.dp), tint = Palette.critical) }
                Spacer(Modifier.width(10.dp))
            }
            val label = when {
                existing != null -> "Save changes"
                included.isEmpty() -> "Nothing to log"
                else -> "Add to log"
            }
            PrimaryButton(label, Modifier.weight(1f), enabled = included.isNotEmpty(), icon = Icons.Outlined.Check) { onLog(included) }
        }
    }
}

private fun confidenceText(c: Confidence?, source: FoodSource, note: String): Pair<Color, String>? {
    val n = note.plain().replaceFirstChar { it.lowercase() }
    return when {
        source == FoodSource.BARCODE -> GoodInk to "From the label"
        c == null -> null
        c == Confidence.HIGH -> GoodInk to if (n.isBlank()) "Confident" else "Confident, $n"
        c == Confidence.MEDIUM -> Color(0xFFC9951A) to if (n.isBlank()) "Fair guess" else "Fair guess, $n"
        else -> CautionInk to if (n.isBlank()) "Rough guess, check the portion" else "Rough guess, $n"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemCard(
    row: ReviewRow,
    flash: Int,
    removable: Boolean,
    source: FoodSource,
    onChange: (Portion) -> Unit,
    onRemove: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
    barcodes: IngredientBarcodes? = null,
    ingredientHistory: List<FoodEntry> = emptyList(),
) {
    val p = row.portion
    val e = p.entry(Meal.SNACK)
    val shape = RoundedCornerShape(20.dp)
    if (row.removed) {
        Row(
            modifier.fillMaxWidth().clip(shape).background(Palette.surface.copy(alpha = 0.5f)).hairline(shape).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.LineThrough), color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onRestore, ink = Palette.accent) { Text("Undo") }
        }
        return
    }
    var nutrition by remember(row.key) { mutableStateOf(false) }
    if (nutrition) NutritionLabel("${e.name} · ${e.portion}", listOf(e),
        onChange = { n, amount -> onChange(p.withNutrient(n, amount)) }) { nutrition = false }
    var editing by remember(row.key) { mutableStateOf(false) }
    var selectingIcon by remember(row.key) { mutableStateOf(false) }
    if (selectingIcon) FoodIconPicker(e, dismiss = { selectingIcon = false }) { key ->
        onChange(p.copy(base = p.base.copy(iconKey = key)))
        true
    }
    val glow = remember { Animatable(0f) }
    LaunchedEffect(flash) { if (flash > 0) { glow.snapTo(1f); glow.animateTo(0f, tween(1400)) } }
    val accent = Palette.accent
    Column(
        modifier
            .fillMaxWidth()
            .softCard(shape)
            .drawBehind { if (glow.value > 0f) drawRect(accent.copy(alpha = 0.16f * glow.value)) }
            .easeHeight(spring(dampingRatio = 0.85f, stiffness = 500f))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            FoodIconButton(e) { selectingIcon = true }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                confidenceText(p.confidence, source, p.note)?.let { (color, text) ->
                    Spacer(Modifier.height(3.dp))
                    // The verdict word ("Confident", "Fair guess") in its colour, the reason after it.
                    val lead = text.substringBefore(", ")
                    val rest = text.substringAfter(", ", "")
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            withStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(lead) }
                            if (rest.isNotBlank()) append(", $rest")
                        },
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                val k by animateFloatAsState(e.kcal.toFloat(), tween(350), label = "kcal")
                Text(kcalText(k.toDouble()), style = HeadingNumber.copy(fontSize = 26.sp), color = Palette.textPrimary)
                Text("kcal", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        MacroSplit(e.protein, e.carbs, e.fat, barHeight = 6.dp)
        Spacer(Modifier.height(12.dp))
        var keypad by rememberSaveable(row.key) { mutableStateOf(false) }
        PortionStepper(p, onChange, { keypad = true }, Modifier.fillMaxWidth())
        if (keypad) ServingKeypad(p, { keypad = false }) { onChange(it); keypad = false }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ nutrition = true }, Modifier.weight(1f), enabled = !editing) {
                Text("Nutrients", style = MaterialTheme.typography.labelLarge,
                    color = if (editing) Palette.textMuted else Palette.accent)
            }
            GlassTextButton({ editing = true }, Modifier.weight(1f)) {
                Text("Edit", style = MaterialTheme.typography.labelLarge)
            }
            if (removable) TextButton(onRemove, Modifier.weight(1f), enabled = !editing, destructive = true) {
                Text("Remove", style = MaterialTheme.typography.labelLarge)
            }
        }
        if (editing) FoodItemEditor(
            original = p, history = ingredientHistory, barcodes = barcodes, close = { editing = false },
            remove = if (removable) ({ editing = false; onRemove() }) else null,
        ) { updated ->
            onChange(updated)
            editing = false
        }
    }
}

/** Tap the quantity for precise entry. Keep the unit switch independent when both units are known. */
@Composable
internal fun PortionStepper(p: Portion, onChange: (Portion) -> Unit, enter: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val swappable = p.canWeigh && p.canCount
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(Palette.surfaceHigh).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(Icons.Outlined.Remove, "Less") { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onChange(p.stepped(up = false)) }
        Row(
            Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Enter serving amount", onClick = enter),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(p.amountLabel, style = HeadingNumber.copy(fontSize = 15.sp), color = Palette.textPrimary,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (swappable) {
                    val alt = if (p.byWeight) "About ${p.countLabel(p.servings!! * p.factor)}" else "${(p.grams!! * p.factor).roundToInt()} g"
                    Text(alt, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
                }
            }
        }
        if (swappable) StepButton(Icons.Outlined.SwapHoriz, if (p.byWeight) "Count in servings" else "Count in grams") {
            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
            onChange(p.toggled())
        }
        StepButton(Icons.Outlined.Add, "More") { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onChange(p.stepped(up = true)) }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) =
    GlassIconButton(onClick, size = 44.dp) { Icon(icon, label, Modifier.size(18.dp)) }

internal fun reviewAmount(value: Double): String =
    String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

/** Preserve source precision when changing just the name or an unrelated nutrient. */
internal fun editedAmount(text: String, original: Double): Double? {
    if (text == reviewAmount(original)) return original.takeIf { it.isFinite() && it >= 0.0 }
    if (text.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
    return text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..999999.0 }
}

@Composable
internal fun EditFields(e: FoodEntry, onDone: (String, Double, Double, Double, Double) -> Unit) {
    var name by remember { mutableStateOf(e.name) }
    var kcal by remember { mutableStateOf(reviewAmount(e.kcal)) }
    var protein by remember { mutableStateOf(reviewAmount(e.protein)) }
    var carbs by remember { mutableStateOf(reviewAmount(e.carbs)) }
    var fat by remember { mutableStateOf(reviewAmount(e.fat)) }
    val numbers = listOf(kcal to e.kcal, protein to e.protein, carbs to e.carbs, fat to e.fat).map { (text, original) ->
        editedAmount(text, original)
    }
    val valid = name.isNotBlank() && numbers.all { it != null }
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field("Name", name, { name = it }, Modifier.fillMaxWidth(), numeric = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("kcal", kcal, { kcal = it }, Modifier.weight(1f))
            Field("Protein g", protein, { protein = it }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field("Carbs g", carbs, { carbs = it }, Modifier.weight(1f))
            Field("Fat g", fat, { fat = it }, Modifier.weight(1f))
        }
        if (numbers.any { it == null }) Text("Enter a non-negative number in each field.",
            style = MaterialTheme.typography.bodySmall, color = Palette.critical)
        PrimaryButton("Done", enabled = valid) { onDone(name, numbers[0]!!, numbers[1]!!, numbers[2]!!, numbers[3]!!) }
    }
}

@Composable
private fun Field(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier, numeric: Boolean = true) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Palette.surfaceHigh).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
        BasicTextField(
            value, { v -> if (!numeric || v.length <= 10) onValue(v.take(80)) },
            Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.titleSmall.copy(color = Palette.textPrimary),
            cursorBrush = SolidColor(Palette.textPrimary),
            singleLine = true,
            keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
    }
}

/** "Add something else": a line of words Atom turns into more items, right here. */
@Composable
private fun AddItem(foodAi: FoodAi, meal: Meal, onAdded: (MealEstimate) -> Unit) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val shape = RoundedCornerShape(20.dp)
    val dash = Palette.textMuted.copy(alpha = 0.6f)
    fun submit() {
        if (text.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            runCatching { foodAi.estimateText(text.trim(), meal) }
                .onSuccess { e -> if (e.items.isEmpty()) error = "Atom couldn't place that, try naming the food" else { onAdded(e); text = ""; open = false } }
                .onFailure { error = "Couldn't add that right now, try again" }
            busy = false
        }
    }
    if (!open) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(shape)
                .drawBehind {
                    drawRoundRect(dash, cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                }
                .clickable(role = Role.Button) { open = true },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            Spacer(Modifier.width(6.dp))
            Text("Add something else", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        }
        return
    }
    LaunchedEffect(Unit) { delay(120); runCatching { focus.requestFocus() } }
    if (busy) {
        SkeletonItem(rememberShimmer())
        return
    }
    Column(Modifier.fillMaxWidth().softCard(shape).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (text.isEmpty()) Text("Like a glass of lassi", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                BasicTextField(
                    text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                    cursorBrush = SolidColor(Palette.textPrimary), singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
            }
            GlassTextButton({ submit() }, enabled = text.isNotBlank(), prominent = true) { Text("Add") }
        }
        error?.let { Text(it, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = CautionInk, maxLines = 1) }
    }
}

// ---------------------------------------------------------------------------------------------
// Barcode products.
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductHeader(product: Product) {
    val pixels = with(LocalDensity.current) { 84.dp.roundToPx() }
    val image by produceState<ImageBitmap?>(null, product.imageUrl, pixels) {
        value = null
        val bytes = product.imageUrl?.let { OpenFoodFacts.image(it) } ?: return@produceState
        // OpenFoodFacts can fall back to the original pack shot. Decode only the displayed size.
        value = withContext(Dispatchers.Default) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                    val scale = pixels.toFloat() / maxOf(info.size.width, info.size.height)
                    if (scale < 1f) decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(84.dp).softCard(), contentAlignment = Alignment.Center) {
            val img = image
            if (img != null) Image(img, product.name, Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)).background(Color.White), contentScale = ContentScale.Fit)
            else Icon(Icons.Outlined.QrCodeScanner, null, Modifier.size(28.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(product.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The pack size without the estimated-sign suffix ("400 g e"), and the brand only when it adds something.
            val size = product.quantity?.replace(Regex("""\s*(℮|\be)$"""), "")?.trim()
            val sub = listOfNotNull(product.brand?.takeUnless { product.name.contains(it, ignoreCase = true) }, size).joinToString(", ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (product.nutriScore != null || product.nova != null) {
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            product.nutriScore?.let { NutriScore(it) }
            product.nova?.let { NovaBadge(it) }
        }
    }
    Spacer(Modifier.height(12.dp))
    NutritionFacts(product)
}

private val NutriColors = listOf(Color(0xFF038141), Color(0xFF85BB2F), Color(0xFFFECB02), Color(0xFFEE8100), Color(0xFFE63E11))

@Composable
private fun NutriScore(grade: String) {
    val active = (grade.first() - 'a').coerceIn(0, 4)
    Row(
        Modifier.softCard(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Nutri-Score", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            "ABCDE".forEachIndexed { i, ch ->
                val on = i == active
                Box(
                    Modifier.size(width = if (on) 24.dp else 16.dp, height = if (on) 26.dp else 20.dp).clip(RoundedCornerShape(if (on) 7.dp else 4.dp))
                        .background(NutriColors[i].copy(alpha = if (on) 1f else 0.35f)),
                    contentAlignment = Alignment.Center,
                ) { Text("$ch", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = if (on) 14.sp else 10.sp), color = Color.White) }
            }
        }
    }
}

@Composable
private fun NovaBadge(group: Int) {
    val color = listOf(Color(0xFF2FA84F), Color(0xFFE0B23C), Color(0xFFF08A3A), Color(0xFFE5483D))[group - 1]
    val label = listOf("Unprocessed", "Culinary ingredient", "Processed", "Ultra-processed")[group - 1]
    Row(
        Modifier.softCard(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(color), contentAlignment = Alignment.Center) {
            Text("$group", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text("NOVA", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
            Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
        }
    }
}

/** The label's numbers side by side: per 100 g, and per serving when the label gives one. */
@Composable
private fun NutritionFacts(p: Product) {
    var more by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (more) 180f else 0f, label = "facts")
    val serving = p.servingGrams.takeIf { p.servingKnown }
    val rows = buildList {
        add(Triple("Energy", p.kcal100, "kcal"))
        add(Triple("Protein", p.protein100, "g"))
        add(Triple("Carbs", p.carbs100, "g"))
        add(Triple("Fat", p.fat100, "g"))
        if (more) {
            add(Triple("Sugar", p.sugar100, "g"))
            add(Triple("Fiber", p.fiber100, "g"))
            add(Triple("Sodium", p.sodiumMg100, "mg"))
            p.nutrients100.forEach { (n, amount) -> add(Triple(n.title, amount, n.unit)) }
        }
    }
    fun fmt(v: Double, unit: String) = when (unit) {
        "kcal" -> "${kcalText(v)} kcal"
        else -> "${amountText(v)} $unit"
    }
    Column(Modifier.fillMaxWidth().softCard().easeHeight().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Label", Modifier.weight(1.1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            Text("Per 100 g", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, textAlign = TextAlign.End)
            if (serving != null) {
                Text(
                    "Per serving, ${serving.roundToInt()} g", Modifier.weight(1.3f), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Palette.textPrimary, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        rows.forEach { (name, v100, unit) ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1.1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                Text(fmt(v100, unit), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.End)
                if (serving != null) Text(fmt(v100 * serving / 100, unit), Modifier.weight(1.3f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, textAlign = TextAlign.End)
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { more = !more }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (serving == null) "No serving on the label, log by weight" else if (more) "Fewer nutrients" else "More nutrients",
                Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1,
            )
            Icon(Icons.Outlined.KeyboardArrowDown, if (more) "Show fewer" else "Show more", Modifier.size(18.dp).rotate(turn), tint = Palette.textSecondary)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Verdict.
// ---------------------------------------------------------------------------------------------

internal fun verdictColor(score: Int): Color = when {
    score >= 70 -> GoodInk
    score >= 50 -> Color(0xFFE0B23C)
    score >= 30 -> CautionInk
    else -> Color(0xFFE5483D)
}

/**
 * "Is this good for me?" for exactly what's about to be logged: a ring that fills to Atom's
 * score, the label and a one-line headline, then the good and the not so good as chips. It waits
 * for the portions to settle before asking.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VerdictCard(key: String, load: suspend () -> FoodVerdict) {
    var verdict by remember { mutableStateOf<FoodVerdict?>(null) }
    var failed by remember(key) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(key, retry) {
        loading = true
        failed = false
        delay(650)
        runCatching { load() }.onSuccess { verdict = it }.onFailure { failed = verdict == null }
        loading = false
    }
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().softCard(shape).easeHeight().padding(16.dp)) {
        val v = verdict
        when {
            failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Atom(size = 28.dp, expression = AtomExpression.CONFUSED, appear = false)
                Spacer(Modifier.width(10.dp))
                Text("Atom couldn't judge this one right now", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Retry", Modifier.clip(RoundedCornerShape(50)).clickable { retry++ }.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = Palette.accent)
            }
            v == null -> {
                val shimmer = rememberShimmer()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                        SkeletonBlock(shimmer, Modifier.size(58.dp), CircleShape)
                        Atom(size = 30.dp, expression = AtomExpression.THINKING, motion = AtomMotion.TYPING, appear = false)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Checking against your goals", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
                        SkeletonLine(shimmer, 0.9f, 11.dp)
                        SkeletonLine(shimmer, 0.6f, 11.dp)
                    }
                }
            }
            else -> {
                val color = verdictColor(v.score)
                val fill = remember { Animatable(0f) }
                LaunchedEffect(v.score) { fill.animateTo(v.score / 100f, tween(900)) }
                val track = color.copy(alpha = 0.16f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(58.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.matchParentSize()) {
                            val st = 5.dp.toPx()
                            val inset = st / 2
                            val arc = Size(size.width - st, size.height - st)
                            drawArc(track, -90f, 360f, false, Offset(inset, inset), arc, style = Stroke(st))
                            drawArc(color, -90f, 360f * fill.value, false, Offset(inset, inset), arc, style = Stroke(st, cap = StrokeCap.Round))
                        }
                        Text("${v.score}", style = HeadingNumber.copy(fontSize = 20.sp), color = Palette.textPrimary)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(v.label.plain(), style = MaterialTheme.typography.titleMedium, color = color)
                            if (loading) {
                                Spacer(Modifier.width(8.dp))
                                Atom(size = 16.dp, expression = AtomExpression.THINKING, motion = AtomMotion.TYPING, appear = false)
                            }
                        }
                        Text(emphasized(v.headline.plain()), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (v.pros.isNotEmpty() || v.cons.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        v.pros.forEach { ReasonChip(it.plain(), GoodInk, Icons.Outlined.Check) }
                        v.cons.forEach { ReasonChip(it.plain(), CautionInk, Icons.Outlined.Remove) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasonChip(text: String, color: Color, icon: ImageVector) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.13f)).padding(start = 8.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(13.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (Palette.isDark) color else color.copy(red = color.red * 0.8f, green = color.green * 0.8f, blue = color.blue * 0.8f), maxLines = 1)
    }
}
