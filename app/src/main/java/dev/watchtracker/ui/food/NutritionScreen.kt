package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import dev.watchtracker.ui.components.QuickFoodAction
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.watchtracker.ui.liquid.GlassTextButton
import java.util.Locale
import dev.watchtracker.data.food.FoodDays
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.DayAnalysis
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.ProductBarcode
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.EnergyBudget
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.SkeletonParagraph
import dev.watchtracker.ui.components.TitleAction
import dev.watchtracker.ui.components.emphasized
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

/** Items just logged, on their way into their meal card. */
private data class Landing(val meal: Meal, val labels: List<String>, val kcal: Double, val nonce: String = UUID.randomUUID().toString())

/**
 * Nutrition: what you've eaten against what your body uses, the macro split, the day's meals,
 * and three ways to log (scan a barcode, snap a photo, describe it in words), each ending in the
 * same review sheet.
 */
@Composable
fun NutritionScreen(
    day: DayMetrics?,
    profile: UserProfile,
    ai: dev.watchtracker.data.AiGatewayClient,
    /** Null when Nutrition is a dock tab: no close button, and back belongs to the tabs. */
    onClose: (() -> Unit)?,
    activity: dev.watchtracker.domain.DailyActivity? = null,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
    /** Opens Atom's chat with this message, so the analysis continues there. */
    onAskAtom: ((String) -> Unit)? = null,
    /** Other days' metrics and activity, so what the body used shows on any day, not just [day]. */
    dayFor: (LocalDate) -> DayMetrics? = { null },
    activityFor: (LocalDate) -> dev.watchtracker.domain.DailyActivity? = { null },
    /** One-time Home destination. The calendar owns date changes after arrival. */
    homeDate: LocalDate? = null,
    bloodGlucose: List<dev.watchtracker.domain.TimedValue> = emptyList(),
    glucoseAccess: Boolean? = null,
    openGlucoseSettings: (() -> Unit)? = null,
    refreshGlucose: (() -> Unit)? = null,
    ensureGlucoseDays: ((Int) -> Unit)? = null,
    glucoseRefreshing: Boolean = false,
    glucoseSyncFailed: Boolean = false,
    quickAction: QuickFoodAction? = null,
    consumeQuickAction: () -> Unit = {},
    onQuickLog: (LocalDate) -> Boolean = { false },
) {
    if (onClose != null) BackHandler(onBack = onClose)
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val store = remember { FoodStore(context) }
    val photos = remember(store) { MealPhotos(store) }
    val foodAi = remember(ai) { FoodAi(ai) }
    val scope = rememberCoroutineScope()
    val all by store.entries.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    // The screen's own day: swipe or use the arrows and calendar to look back.
    var date by rememberSaveable { mutableStateOf(homeDate ?: day?.date ?: today) }
    var calendarOpen by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val displayMg = rememberGlucoseUnit(preview = glucoseAccess == null)
    val entries = remember(all, date, zone) { store.forDay(date, zone) }
    val displayState = rememberNutritionDisplay(preview = glucoseAccess == null)
    val display by displayState
    val overview = remember(date, zone, entries, display.glucose, glucoseAccess, bloodGlucose, glucoseSyncFailed) {
        if (!display.glucose || glucoseAccess != true) null
        else mealGlucoseOverview(date, zone, entries, bloodGlucose, Instant.now(), glucoseSyncFailed)
    }
    var customize by rememberSaveable { mutableStateOf(false) }
    if (customize) NutritionSettingsSheet(preview = glucoseAccess == null, overview = overview,
        displayState = displayState, mg = displayMg.value) { customize = false }
    val targets = foodTargets(live = true)
    val score = remember(entries, targets, display.goals) { if (display.goals) nutritionScore(entries, targets)?.value else null }
    LaunchedEffect(date, glucoseAccess, display.glucose) {
        if (display.glucose && glucoseAccess == true) {
            // Include the six preceding local dates used by the meal patterns card.
            val days = java.time.temporal.ChronoUnit.DAYS.between(date, today).toInt() + 7
            if (days > 30) ensureGlucoseDays?.invoke(days)
        }
    }
    val totals = remember(entries) { FoodTotals.of(entries) }
    // What the body used that day, from the passed-in day or the lookups; unknown days show what was eaten.
    val selectedDay = if (date == day?.date) day else dayFor(date)
    val selectedActivity = if (date == day?.date) activity else activityFor(date)
    val budget = remember(selectedDay, selectedActivity) { EnergyBudget.of(selectedActivity, selectedDay) }
    val about = remember(profile) { aboutPerson(profile) }
    var addTo by remember(date) { mutableStateOf<Meal?>(null) }
    val defaultMeal = addTo ?: Meal.now()
    var searching by rememberSaveable(date) { mutableStateOf(false) }
    var capture by remember { mutableStateOf<Capture?>(null) }
    var analysis by remember(entries) { mutableStateOf<DayAnalysis?>(null) }
    var analysing by remember { mutableStateOf(false) }
    var landing by remember { mutableStateOf<Landing?>(null) }
    var fresh by remember { mutableStateOf(emptySet<String>()) }
    var pulse by remember { mutableStateOf<Pair<Meal, Int>?>(null) }
    // Let a newly logged meal finish its entrance, then stop lazy-list re-entry
    // from replaying that same pulse on every scroll or date change.
    LaunchedEffect(pulse, fresh) {
        if (pulse != null || fresh.isNotEmpty()) {
            delay(3200)
            pulse = null
            fresh = emptySet()
        }
    }
    var toast by remember { mutableStateOf<String?>(null) }
    val mealBounds = remember { mutableStateMapOf<Meal, Rect>() }
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current

    var snapChoice by remember { mutableStateOf(false) }
    if (snapChoice) SnapSourceSheet(
        onDismiss = { snapChoice = false },
        onCamera = { snapChoice = false; capture = Capture.Words("", picker = MealPicker.CAMERA) },
        onGallery = { snapChoice = false; capture = Capture.Words("", picker = MealPicker.GALLERY) },
    )

    var barcode by rememberSaveable(date) { mutableStateOf<String?>(null) }

    fun showBarcode(value: String = "") {
        barcode = value
        capture = null
    }

    fun lookup(value: String) {
        if (!ProductBarcode.valid(value)) return showBarcode(value)
        barcode = null
        capture = Capture.Barcode(ProductBarcode.digits(value))
    }

    var quickReview by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(quickAction) {
        val action = quickAction ?: return@LaunchedEffect
        addTo = null
        calendarOpen = false
        quickReview = true
        when (action) {
            QuickFoodAction.DESCRIBE -> capture = Capture.Words("", submit = false)
            QuickFoodAction.IMPORT -> capture = Capture.Words("", picker = MealPicker.GALLERY)
            QuickFoodAction.CAPTURE -> capture = Capture.Words("", picker = MealPicker.CAMERA)
            QuickFoodAction.SCAN -> showBarcode()
            QuickFoodAction.SEARCH -> searching = true
        }
        consumeQuickAction()
    }
    // A cancelled shortcut must never redirect a later meal entered from the Nutrition tab.
    LaunchedEffect(searching, capture != null, barcode != null) {
        if (!searching && capture == null && barcode == null) quickReview = false
    }
    fun showLoggedMeal(logged: List<FoodEntry>, meal: Meal) {
        if (quickReview && logged.isNotEmpty()) {
            quickReview = false
            if (onQuickLog(logged.first().time.atZone(zone).toLocalDate())) return
        }
        fresh = logged.map { it.id }.toSet()
        landing = Landing(meal, logged.map { it.name }, logged.sumOf { it.kcal })
    }

    fun log(items: List<FoodEntry>, meal: Meal, selectedAt: Instant? = null) {
        if (items.isEmpty()) return
        val logged = mealEntries(items, meal, date, zone, selectedAt = selectedAt)
        try {
            store.addAll(logged)
        } catch (_: java.io.IOException) {
            capture = null
            toast = "Couldn’t save food. Try again."
            return
        }
        capture = null
        date = logged.first().time.atZone(zone).toLocalDate()
        showLoggedMeal(logged, meal)
    }

    // The screen's sections, keyed so a fresh log can scroll to its meal.
    val byMeal = remember(entries) { entries.groupBy { it.meal } }
    val meals = remember(byMeal) { Meal.entries.filter { it in byMeal } }
    val suggested = FoodDays.suggestedMeal(date, today, java.time.LocalTime.now(), meals.toSet())
    val sources = remember(entries) { dailySources(entries) }
    val sections = buildList {
        // Today first: what you ate, then what it adds up to, then history. Empty sections stay out.
        add("dates"); add("plate"); add("log")
        if (entries.isNotEmpty()) add("summary")
        if (meals.isNotEmpty()) add("timeline")
        meals.forEach { add("meal_${it.name}") }
        if (meals.isNotEmpty() && suggested != null) add("add_meal")
        if (display.goals) { add("macros"); add("nutrients") }
        if (budget.total != null) add("energy")
        if (sources.isNotEmpty()) add("contributors")
        if (display.glucose && glucoseAccess != null) add("glucose")
        if (display.glucose && glucoseAccess == true) add("patterns")
        add("trends"); add("library")
        if (entries.isNotEmpty()) add("atom")
    }
    // Start at existing meals without replaying a scroll after rotation or a food sync.
    val initialSection = if (homeDate != null && homeDate < today && date == homeDate && meals.isNotEmpty()) {
        sections.indexOf("timeline")
    } else 0
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialSection)
    var openReadings by remember { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(date, openReadings) {
        val requested = openReadings ?: return@LaunchedEffect
        if (date == requested) {
            try {
                val index = sections.indexOf("glucose")
                if (index >= 0) listState.animateScrollToItem(index)
            } finally {
                if (openReadings == requested) openReadings = null
            }
        }
    }
    fun reviewReadings(selected: LocalDate) {
        date = selected
        openReadings = selected
    }
    fun logFromGlucose(action: GlucoseMealAction) {
        addTo = null
        when (action) {
            GlucoseMealAction.CAMERA -> capture = Capture.Words("", picker = MealPicker.CAMERA)
            GlucoseMealAction.GALLERY -> capture = Capture.Words("", picker = MealPicker.GALLERY)
            GlucoseMealAction.SCAN -> showBarcode()
            GlucoseMealAction.DESCRIBE -> capture = Capture.Words("", submit = false)
            GlucoseMealAction.SEARCH -> searching = true
            GlucoseMealAction.LIBRARY -> scope.launch { listState.animateScrollToItem(sections.indexOf("library")) }
        }
    }
    var logPattern by rememberSaveable(date) { mutableStateOf(false) }
    if (logPattern && display.glucose && glucoseAccess == true) GlucoseMealSheet(date, close = { logPattern = false }) {
        logPattern = false
        logFromGlucose(it)
    }
    // A launcher tap can arrive while the tab still shows an earlier day.
    LaunchedEffect(homeDate) {
        if (homeDate == today) {
            calendarOpen = false
            date = today
            listState.scrollToItem(0)
        }
    }
    if (calendarOpen) FoodCalendarSheet(date, today, remember(all, zone) { FoodDays.kcalByDay(all.orEmpty(), zone) }, onPick = { date = it; calendarOpen = false }) { calendarOpen = false }

    LaunchedEffect(landing?.nonce) {
        val l = landing ?: return@LaunchedEffect
        val index = sections.indexOf("meal_${l.meal.name}")
        if (index >= 0) listState.animateScrollToItem(index, scrollOffset = -with(density) { 140.dp.toPx() }.roundToInt())
    }

    Box(
        Modifier.fillMaxSize().background(Palette.background).onGloballyPositioned { rootBounds = it.boundsInRoot() }
            // Swipe left for the day before, right to come back toward today (sideways rows keep theirs).
            .pointerInput(date) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        val target = when {
                            dx < -140f -> FoodDays.shift(date, -1, today)
                            dx > 140f -> FoodDays.shift(date, 1, today)
                            else -> null
                        }
                        if (target != null) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); date = target }
                    },
                ) { change, drag -> dx += drag; change.consume() }
            },
    ) {
        NutritionMist(Modifier.graphicsLayer {
            alpha = if (listState.firstVisibleItemIndex > 1) 0f else {
                val offset = listState.firstVisibleItemScrollOffset + if (listState.firstVisibleItemIndex == 1) 90.dp.toPx() else 0f
                (1f - offset / 140.dp.toPx()).coerceIn(0f, 1f)
            }
        })
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 12.dp,
                bottom = bottomInset + 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                sections,
                key = { it },
                contentType = { if (it.startsWith("meal_")) "meal" else it },
            ) { key ->
                when {
                    key == "dates" -> DaySwitcher(date, today, onClose, onCustomize = { customize = true },
                        onPrev = { FoodDays.shift(date, -1, today)?.let { date = it } },
                        onNext = { FoodDays.shift(date, 1, today)?.let { date = it } },
                        onCalendar = { calendarOpen = true })
                    key == "plate" -> NutritionPlate(totals.kcal, budget.total, score)
                    key == "summary" -> if (display.glucose && glucoseAccess != null) {
                        NutritionHighlights(entries, score, totals.kcal, overview, display.mealReading, displayMg.value,
                            openFoods = {
                                val destination = when {
                                    entries.isEmpty() -> "log"
                                    sources.isEmpty() -> "timeline"
                                    else -> "contributors"
                                }
                                scope.launch { listState.animateScrollToItem(sections.indexOf(destination)) }
                            },
                            openGlucose = { scope.launch { listState.animateScrollToItem(sections.indexOf("glucose")) } })
                    } else NutritionSummary(totals.kcal, entries.size, meals.size, budget.total)
                    key == "contributors" -> DailyFoodSources(sources, entries.size, date)
                    key == "patterns" -> MealPatternsCard(date, zone, all.orEmpty(), bloodGlucose,
                        onDay = ::reviewReadings, onLog = { logPattern = true }, displayMg = displayMg.value)
                    key == "add_meal" -> suggested?.let { m -> AddMealRow(m) { addTo = m; capture = Capture.Words("", submit = false) } }
                    key == "log" -> NutritionLoggingActions(
                        describe = { addTo = null; capture = Capture.Words("", submit = false) },
                        snap = { addTo = null; snapChoice = true },
                        search = { searching = true },
                        barcode = { addTo = null; showBarcode() },
                    )
                    key == "energy" -> EnergyCard(totals.kcal, budget)
                    key == "library" -> MyFoods(all.orEmpty(), date, foodAi, store::updateIcon) { food, meal -> log(listOf(food), meal) }
                    key == "macros" -> MacroCard(totals, entries, date, all.orEmpty(), observed = {
                        recordedEnergy(today) { prior ->
                            (if (prior == day?.date) activity else activityFor(prior))?.totalKcal
                        }
                    }) { item ->
                        withContext(Dispatchers.IO) { store.add(item) }
                    }
                    key == "atom" -> AtomTakeCard(analysis, analysing) {
                        // With Atom's chat available the analysis happens there, so you can keep asking.
                        if (onAskAtom != null) {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                            onAskAtom(analysisPrompt(date == today, entries, totals, budget.total))
                            return@AtomTakeCard
                        }
                        analysing = true
                        scope.launch {
                            analysis = runCatching { foodAi.analyseDay(entries, about, budget.total) }.getOrNull()
                            analysing = false
                        }
                    }
                    key == "timeline" -> FoodTimelineHeading(date, today) {
                        addTo = suggested
                        capture = Capture.Words("", submit = false)
                    }
                    key == "trends" -> FoodTrends(all.orEmpty(), date, zone, liveGoals = true, showGoals = display.goals, burn = { at ->
                        if (at == date) budget.total else EnergyBudget.of(activityFor(at), dayFor(at)).total
                    }, glucoseTrends = {
                        if (display.glucose && glucoseAccess == true) {
                            GlucoseTrends(date, zone, bloodGlucose, displayMg, ensureGlucoseDays, ::reviewReadings)
                        }
                    }) { selected ->
                        date = selected
                        scope.launch { listState.animateScrollToItem(0) }
                    }
                    key.startsWith("meal_") -> {
                        val m = Meal.valueOf(key.removePrefix("meal_"))
                        MealCard(
                            meal = m,
                            items = byMeal[m].orEmpty(),
                            readings = if (display.glucose && glucoseAccess == true) bloodGlucose else emptyList(),
                            history = if (display.glucose && glucoseAccess == true) all.orEmpty() else emptyList(),
                            displayMg = displayMg,
                            photos = photos,
                            zone = zone,
                            onAdd = { addTo = m; capture = Capture.Words("", submit = false) },
                            fresh = fresh,
                            pulse = pulse?.takeIf { it.first == m }?.second ?: 0,
                            onOpen = { capture = Capture.Existing(it) },
                            onRemove = { store.remove(it.id) },
                            modifier = Modifier.onGloballyPositioned { mealBounds[m] = it.boundsInRoot() },
                        )
                    }
                    key == "nutrients" -> NutrientProgress(entries, date, add = { item ->
                        withContext(Dispatchers.IO) { store.add(item) }
                    })
                    key == "glucose" -> GlucoseTimeline(
                        date, zone, bloodGlucose, entries, glucoseAccess == true, glucoseRefreshing, glucoseSyncFailed,
                        openGlucoseSettings, refreshGlucose, displayMg = displayMg, persistPrompt = true,
                        onLog = ::logFromGlucose,
                    )
                }
            }
        }

        dev.watchtracker.ui.components.StatusBarScrim(Modifier.graphicsLayer {
            alpha = if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / 20.dp.toPx()).coerceIn(0f, 1f)
        })

        // Logged items fly from where the button was into their meal card.
        landing?.let { l ->
            FlyingItems(
                landing = l,
                from = Offset(rootBounds.width / 2f, rootBounds.height - with(density) { 90.dp.toPx() }),
                target = { mealBounds[l.meal]?.let { it.translate(-rootBounds.left, -rootBounds.top) } },
                onLand = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    pulse = l.meal to ((pulse?.second ?: 0) + 1)
                },
                onDone = {
                    toast = "Added to ${l.meal.label.lowercase()}, ${kcalText(l.kcal)} kcal"
                    landing = null
                },
            )
        }

        Toast(toast) { toast = null }
    }

    barcode?.let { number ->
        val source = remember { IngredientBarcodes() }
        if (number.isEmpty()) BarcodeBatchSheet(source, emptyList(), close = { barcode = null },
            onSingleCode = ::lookup) { products ->
            barcode = null
            capture = Capture.Scanned(products)
        } else BarcodeEntrySheet(number, onClose = { barcode = null }, onLookup = { lookup(it) })
    }
    if (searching) FoodSearchSheet(all.orEmpty(), date, onClose = { searching = false },
        writeMeal = store::addAll) { logged, meal ->
        searching = false
        showLoggedMeal(logged, meal)
    }
    capture?.let { c ->
        FoodReviewSheet(
            capture = c,
            foodAi = foodAi,
            about = about,
            logDate = date,
            totals = { selected -> if (selected == date) totals else FoodTotals.of(store.forDay(selected, zone)) },
            defaultMeal = defaultMeal,
            recent = remember(all, entries) { FoodDays.recentToOffer(store.recent(), entries) },
            onCapture = { if (it is Capture.Barcode) lookup(it.code) else capture = it },
            onSnap = { capture = Capture.Words("", picker = MealPicker.CAMERA) },
            onScan = { showBarcode((c as? Capture.Barcode)?.code.orEmpty()) },
            onDismiss = { capture = null },
            onLog = { list, meal, time -> log(list, meal, time) },
            onSave = { e ->
                capture = null
                store.update(e)
                date = e.time.atZone(zone).toLocalDate()
                fresh = setOf(e.id)
                pulse = e.meal to ((pulse?.second ?: 0) + 1)
            },
            onDelete = { e -> capture = null; store.remove(e.id) },
        )
    }
}

internal fun mealEntries(
    items: List<FoodEntry>, meal: Meal, date: LocalDate, zone: ZoneId, now: Instant = Instant.now(),
    selectedAt: Instant? = null,
): List<FoodEntry> {
    val time = selectedAt ?: mealLogTime(meal, date, zone, now)
    return items.map { it.copy(id = UUID.randomUUID().toString(), time = time, meal = meal) }
}

internal fun mealLogTime(meal: Meal, date: LocalDate, zone: ZoneId, now: Instant): Instant =
    if (date == now.atZone(zone).toLocalDate()) now else date.atTime(meal.typicalTime()).atZone(zone).toInstant()

private fun Meal.typicalTime(): LocalTime = when (this) {
    Meal.BREAKFAST -> LocalTime.of(8, 30)
    Meal.LUNCH -> LocalTime.of(13, 0)
    Meal.DINNER -> LocalTime.of(19, 30)
    Meal.SNACK -> LocalTime.of(16, 30)
}

internal fun newPhotoUri(context: Context): Uri? = runCatching {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "meal_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OpenWatch")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
}.getOrNull()

/** A photo at a size Atom reads well (up to 1280 px), upright, as a capture. */
internal suspend fun loadPhoto(context: Context, uri: Uri): Capture.Photo? = withContext(Dispatchers.IO) {
    runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1280) {
                val scale = 1280f / longest
                decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bytes = jpeg(bitmap)
        bitmap.prepareToDraw()
        Capture.Photo(bitmap.asImageBitmap(), bytes)
    }.getOrNull()
}

internal fun jpeg(bitmap: Bitmap): ByteArray {
    val scale = 1024f / maxOf(bitmap.width, bitmap.height)
    val sized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
    return try {
        ByteArrayOutputStream().use { out -> sized.compress(Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray() }
    } finally {
        // Only the original is retained by Capture.Photo for the preview.
        if (sized !== bitmap) sized.recycle()
    }
}

// ---------------------------------------------------------------------------------------------
// Ways in.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun NutritionLoggingActions(describe: () -> Unit, snap: () -> Unit, search: () -> Unit, barcode: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val actions = listOf(Triple(Icons.Outlined.Edit, "Describe", describe),
            Triple(Icons.Outlined.CameraAlt, "Capture", snap), Triple(Icons.Outlined.Search, "Search", search),
            Triple(Icons.Outlined.QrCodeScanner, "Barcode", barcode))
        val count = if (maxWidth < 308.dp * LocalDensity.current.fontScale) 2 else 4
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(count).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (icon, title, action) -> LogTile(icon, title, Modifier.weight(1f), action) }
                }
            }
        }
    }
}

@Composable
internal fun LogTile(icon: ImageVector, title: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressSquish().softCard(dev.watchtracker.ui.components.CardShape, 5.dp).grain(0.025f)
        .clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, tint = Palette.textPrimary, modifier = Modifier.size(22.dp))
        Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
    }
}

/** Snap's two ways in: take a photo now, or pick one you already have. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SnapSourceSheet(onDismiss: () -> Unit, onCamera: () -> Unit, onGallery: () -> Unit) {
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text("Snap your meal", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text("Atom reads the photo and lists what's on the plate.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SnapSource(Icons.Outlined.CameraAlt, "Camera", "Take a photo now", Modifier.weight(1f), onCamera)
                SnapSource(Icons.Outlined.PhotoLibrary, "Gallery", "Choose photos", Modifier.weight(1f), onGallery)
            }
        }
    }
}

@Composable
private fun SnapSource(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, hint: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.pressSquish().softCard(shape).clickable(role = Role.Button, onClick = onClick).padding(16.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Palette.textPrimary)
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// The day.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun NutritionSummary(eaten: Double, items: Int, meals: Int, used: Double?) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EnergyPart("Eaten", eaten, "$items ${if (items == 1) "item" else "items"} · $meals ${if (meals == 1) "meal" else "meals"}", Modifier.weight(1f))
        EnergyPart("Energy used", used, if (used == null) "Waiting for data" else "From activity data", Modifier.weight(1f))
    }
}

@Composable
internal fun EnergyCard(eaten: Double, budget: EnergyBudget) {
    val total = budget.total ?: return
    val net = eaten - total
    val active = budget.active
    val resting = budget.resting
    val hasBreakdown = active != null && resting != null
    var expanded by rememberSaveable { mutableStateOf(false) }
    val toggle = if (hasBreakdown) Modifier.clickable(role = Role.Button,
        onClickLabel = if (expanded) "Hide energy breakdown" else "Show energy breakdown") { expanded = !expanded }
    else Modifier
    Column(Modifier.fillMaxWidth().softCard().then(toggle).padding(16.dp)) {
        val balance: @Composable () -> Unit = {
            Column {
                Text("${if (net.roundToInt() > 0) "+" else ""}${kcalText(net)} kcal",
                    style = HeadingNumber.copy(fontSize = 20.sp), color = Palette.textPrimary)
                Text("Net energy", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
        }
        val amounts: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.LocalFireDepartment, "Energy used in kcal", Modifier.size(17.dp), CarbInk)
                Text(kcalText(total), style = MaterialTheme.typography.labelLarge, color = CarbInk)
                Spacer(Modifier.width(3.dp))
                Icon(Icons.Outlined.Restaurant, "Food logged in kcal", Modifier.size(16.dp), FatInk)
                Text(kcalText(eaten), style = MaterialTheme.typography.labelLarge, color = FatInk)
                if (hasBreakdown) Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    null, Modifier.size(18.dp), Palette.textSecondary)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 290.dp * LocalDensity.current.fontScale) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { balance(); amounts() }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) { balance(); amounts() }
        }
        Spacer(Modifier.height(10.dp))
        NetEnergyBar(net)
        if (active != null && resting != null) AnimatedVisibility(expanded) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EnergyPart("At rest", resting, "Resting energy", Modifier.weight(1f))
                EnergyPart("Moving", active, "Steps and workouts", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun EnergyPart(label: String, kcal: Double?, note: String, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.softCard(shape).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(kcal?.let(::kcalText) ?: "—", style = HeadingNumber.copy(fontSize = 20.sp), color = Palette.textPrimary)
            Spacer(Modifier.width(4.dp))
            Text("kcal", Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
        }
        Text(note, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
    }
}

@Composable
internal fun FoodTimelineHeading(date: LocalDate, today: LocalDate, add: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (date == today) "Timeline" else "Timeline · " + date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())),
            Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        IconButton(onClick = add) {
            Box(Modifier.size(34.dp).background(Palette.textPrimary.copy(alpha = .06f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Add, "Log food", Modifier.size(20.dp), tint = Palette.textPrimary)
            }
        }
    }
}

@Composable
internal fun EmptyDay(isToday: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (isToday) "No foods yet" else "No foods logged", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text("Use + to log a meal.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun DaySwitcher(date: LocalDate, today: LocalDate, onClose: (() -> Unit)?, onCustomize: () -> Unit,
    onPrev: () -> Unit, onNext: () -> Unit, onCalendar: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onClose != null) TitleAction(Icons.Outlined.Close, "Close", onClose)
            else Spacer(Modifier.size(38.dp))
            Text("Nutrition", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
            TitleAction(Icons.Outlined.MoreHoriz, "Customize nutrition", onCustomize)
        }
        Row(Modifier.widthIn(max = 300.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day", Modifier.size(20.dp), Palette.textSecondary)
            }
            Row(Modifier.weight(1f, fill = false).heightIn(min = 48.dp).clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClickLabel = "Pick a day", onClick = onCalendar).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val prefix = if (date == today) "Today, " else if (date == today.minusDays(1)) "Yesterday, " else ""
                Text(prefix + date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", Locale.US)),
                    Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary,
                    textAlign = TextAlign.Center)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            }
            IconButton(onClick = onNext, enabled = date < today) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day", Modifier.size(20.dp),
                    if (date < today) Palette.textSecondary else Palette.textMuted.copy(alpha = .4f))
            }
        }
    }
}

/** Who the verdicts are for, in one line Atom can read. */
private fun aboutPerson(p: UserProfile): String = listOfNotNull(
    p.sex.takeIf { it != Sex.UNSPECIFIED }?.label,
    p.age()?.let { "$it years" },
    p.weightKg?.let { "${it.roundToInt()} kg" },
    p.heightCm?.let { "${it.roundToInt()} cm" },
    p.goals.takeIf { it.isNotEmpty() }?.joinToString(prefix = "goals: ") { it.name.lowercase().replace('_', ' ') },
).joinToString(", ").ifBlank { "adult, no profile details" }

/** Atom's read of today's eating, asked for with one tap so it never runs on its own. */
@Composable
private fun AtomTakeCard(analysis: DayAnalysis?, loading: Boolean, onAnalyse: () -> Unit) {
    Column(Modifier.fillMaxWidth().softCard().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Atom(
                size = 30.dp,
                expression = if (loading) AtomExpression.THINKING else AtomExpression.HAPPY,
                motion = if (loading) AtomMotion.TYPING else AtomMotion.IDLE,
                appear = false,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Atom's take", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (analysis == null) Text(if (loading) "Reading your day" else "How today's eating fits your goals", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
            if (analysis == null && !loading) {
                GlassTextButton(onAnalyse, prominent = true) { Text("Analyse") }
            }
        }
        AnimatedVisibility(loading && analysis == null) { SkeletonParagraph(3, Modifier.padding(top = 14.dp)) }
        AnimatedVisibility(analysis != null) {
            analysis?.let { a ->
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(emphasized(a.headline.plain()), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    a.points.forEach { (label, value) ->
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) { append("${label.replace("*", "")}: ") }
                                append(emphasized(value.plain()))
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textSecondary,
                        )
                    }
                    if (a.tip.isNotBlank()) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(GoodInk.copy(alpha = 0.12f)).padding(12.dp)) {
                            Text("Next meal: ", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = GoodInk)
                            Text(emphasized(a.tip.plain()), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// After logging: the items fly into their meal, then a short confirmation.
// ---------------------------------------------------------------------------------------------

@Composable
private fun FlyingItems(landing: Landing, from: Offset, target: () -> Rect?, onLand: () -> Unit, onDone: () -> Unit) {
    val labels = remember(landing.nonce) {
        val shown = landing.labels.take(3)
        if (landing.labels.size > 3) shown + "+${landing.labels.size - 3}" else shown
    }
    val progress = remember(landing.nonce) { labels.map { Animatable(0f) } }
    var end by remember(landing.nonce) { mutableStateOf<Offset?>(null) }
    val density = LocalDensity.current
    LaunchedEffect(landing.nonce) {
        // Give the list a moment to scroll the meal card into place.
        delay(420)
        val rect = target()
        end = rect?.let { Offset(it.center.x, it.top + with(density) { 30.dp.toPx() }) } ?: Offset(from.x, from.y - 600f)
        val jobs = progress.mapIndexed { i, a ->
            launch {
                delay(i * 80L)
                a.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                if (i == 0) onLand()
            }
        }
        jobs.forEach { it.join() }
        onDone()
    }
    val to = end ?: return
    Box(Modifier.fillMaxSize()) {
        labels.forEachIndexed { i, label ->
            val control = Offset(from.x + (to.x - from.x) * 0.3f + (i - 1) * 40f, minOf(from.y, to.y) - 120f)
            Row(
                Modifier
                    .graphicsLayer {
                        // Animate the layer only. Text measurement and layout stay unchanged.
                        val t = progress[i].value
                        val u = 1f - t
                        translationX = u * u * from.x + 2 * u * t * control.x + t * t * to.x - size.width / 2
                        translationY = u * u * from.y + 2 * u * t * control.y + t * t * to.y - size.height / 2
                        scaleX = 1f - 0.45f * t
                        scaleY = scaleX
                        alpha = if (t < 0.8f) 1f else (1f - (t - 0.8f) / 0.2f).coerceIn(0f, 1f)
                    }
                    .shadow(6.dp, RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .background(Palette.textPrimary)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.labelLarge, color = Palette.background, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Toast(text: String?, onGone: () -> Unit) {
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text) {
        if (text != null) { shown = text; delay(2400); onGone() }
    }
    Box(Modifier.fillMaxSize().padding(top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(text != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Row(
                Modifier.shadow(8.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(Palette.textPrimary).padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pop = remember { Animatable(0.4f) }
                LaunchedEffect(shown) { pop.snapTo(0.4f); pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 400f)) }
                Box(Modifier.size(24.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape).background(GoodInk), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(15.dp), tint = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Text(shown.orEmpty(), style = MaterialTheme.typography.labelLarge, color = Palette.background, maxLines = 1)
            }
        }
    }
}

/** What Atom is asked when you tap Analyse: the day's numbers, so the reply starts from them. */
private fun analysisPrompt(today: Boolean, entries: List<FoodEntry>, t: FoodTotals, burn: Double?): String = buildString {
    append("Analyse my eating ${if (today) "today" else "that day"}: how does it fit my goals, and what should I eat next? ")
    append("I've had ${t.kcal.roundToInt()} kcal")
    burn?.let { append(" of the ${it.roundToInt()} my body uses") }
    append(", protein ${t.protein.roundToInt()} g, carbs ${t.carbs.roundToInt()} g, fat ${t.fat.roundToInt()} g, fiber ${t.fiber.roundToInt()} g, sugar ${t.sugar.roundToInt()} g, sodium ${t.sodiumMg.roundToInt()} mg. ")
    if (entries.isNotEmpty()) append("Logged: " + entries.joinToString(", ") { "${it.name} (${it.kcal.roundToInt()} kcal)" } + ".")
}
