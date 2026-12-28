package dev.watchtracker.ui.onboarding

import dev.watchtracker.ui.components.cardSurface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.auth.GoogleAccount
import dev.watchtracker.data.auth.GoogleAuthError
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.GoalStore
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.data.ProfilePrefill
import dev.watchtracker.data.ProfileStore
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.Personalise
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UnitConvert
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Glyph
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.WheelColumn
import dev.watchtracker.ui.components.WheelPicker
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Month
import java.time.Period
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

private enum class Step(val priorityArea: FocusArea? = null) {
    INTRO, NAME, WELCOME, SEX, BIRTH, UNITS, BODY, FOCUS, EXTRA_FOCUS,
    WELLBEING_BARRIERS(FocusArea.WELLBEING),
    SLEEP_PRIORITIES(FocusArea.SLEEP), SLEEP_GOAL, WIND_DOWN,
    FITNESS_PRIORITIES(FocusArea.FITNESS), FITNESS_GOAL,
    STRESS_GOAL, STEPS_GOAL, CYCLE, DONE,
}

private val startingAreas = listOf(FocusArea.SLEEP, FocusArea.WELLBEING, FocusArea.FITNESS)
private val personalDetails = setOf(Step.SEX, Step.BIRTH, Step.UNITS, Step.BODY)

// ProfileStore preserves insertion order. Keep the first choice ahead of any extra goals.
internal fun setupGoals(primary: FocusArea?, extras: Set<FocusArea>, canTrackCycle: Boolean): Set<FocusArea> =
    (listOfNotNull(primary) + extras).filterTo(linkedSetOf()) { it != FocusArea.CYCLE || canTrackCycle }

// Skipping extras must not undo the answer on the preceding main-focus page.
internal fun skipExtraPriorities(
    primary: FocusArea?,
    answers: Set<FocusPriority>,
    saved: Set<FocusPriority>,
): Set<FocusPriority> = saved.filterTo(linkedSetOf()) { it.area != primary } + answers.filter { it.area == primary }

internal fun needsBirthConfirmation(saved: LocalDate?, shown: LocalDate, placeholder: LocalDate, confirmed: Boolean) =
    saved == null && shown == placeholder && !confirmed

/** Resolve the visible month before the day, so Continue always saves what the wheels show. */
internal class BirthWheelSelection(today: LocalDate, year: Int, month: Int, day: Int) {
    private val latest = today.minusYears(13)
    val minYear = today.year - 110
    val maxYear = latest.year
    private val shownYear = year.coerceIn(minYear, maxYear)
    val maxMonth = if (shownYear == maxYear) latest.monthValue else 12
    private val shownMonth = month.coerceIn(1, maxMonth)
    val maxDay = if (shownYear == maxYear && shownMonth == maxMonth) latest.dayOfMonth
        else YearMonth.of(shownYear, shownMonth).lengthOfMonth()
    val date: LocalDate = LocalDate.of(shownYear, shownMonth, day.coerceIn(1, maxDay))
}

internal fun Set<FocusArea>.withCycleTracking(enabled: Boolean): Set<FocusArea> =
    if (enabled) this + FocusArea.CYCLE else this - FocusArea.CYCLE

internal fun canSubmitPriority(
    area: FocusArea?, selected: Set<FocusPriority>, saved: Set<FocusPriority>, firstSetup: Boolean,
): Boolean = selected.any { it.area == area } || (!firstSetup && saved.any { it.area == area })

private data class TargetQuestion(
    val step: Step,
    val area: FocusArea,
    val metric: GoalMetric,
    val title: String,
    val subtitle: String,
    val options: List<Double>,
    val label: (Double) -> String,
)

private val questions = listOf(
    TargetQuestion(Step.SLEEP_GOAL, FocusArea.SLEEP, GoalMetric.SLEEP_HOURS,
        "How long would you like to sleep?", "Your sleep ring target won’t change.",
        listOf(7.0, 7.5, 8.0, 8.5, 9.0)) { "${fmt(it)} hours of sleep" },
    TargetQuestion(Step.FITNESS_GOAL, FocusArea.FITNESS, GoalMetric.WORKOUTS_PER_WEEK,
        "How often would you like to train?", "Your week starts on Monday.",
        listOf(2.0, 3.0, 4.0, 5.0)) { "${it.toInt()} workouts a week" },
    TargetQuestion(Step.STRESS_GOAL, FocusArea.STRESS, GoalMetric.STRESS,
        "What’s your daily stress target?", "Heart rate helps estimate stress from 0 to 3.",
        listOf(1.0, 1.5, 2.0)) { "Average stress of ${fmt(it)} or less" },
    TargetQuestion(Step.STEPS_GOAL, FocusArea.LONGEVITY, GoalMetric.STEPS,
        "How many steps are you aiming for?", "Set a daily walking goal.",
        listOf(5000.0, 7500.0, 10000.0, 12500.0)) { "%,d steps a day".format(Locale.getDefault(), it.toInt()) },
)

/** One source for the review and the targets saved on completion, in the user's chosen order. */
internal fun setupPlan(
    areas: Set<FocusArea>, answers: Map<String, Double>, today: LocalDate,
): Map<FocusArea, Goal> = areas.mapNotNull { area ->
    val question = questions.firstOrNull { it.area == area } ?: return@mapNotNull null
    val target = answers[question.step.name]?.takeIf { it in question.options } ?: return@mapNotNull null
    area to Goal("setup_${question.metric.name}", question.label(target), question.metric, target,
        "Your ${area.label.lowercase()} goal from setup.", today)
}.toMap()

/**
 * Onboarding: a short tour of the app, then one question per screen (name, sex, birth date,
 * height and weight prefilled from Health Connect, focus areas and, unless the user is male,
 * cycle tracking). On finish it saves to [ProfileStore], copies the age into the scoring
 * settings and calls [onDone]. Pass [initial] to edit an existing profile; the tour is skipped.
 * When [googleSignIn] is set, every tour page offers "Continue with Google". A signed-in
 * first name prefills the name question.
 */
@Composable
fun ProfileOnboarding(
    onDone: (UserProfile) -> Unit,
    initial: UserProfile? = null,
    googleSignIn: (suspend () -> Result<GoogleAccount>)? = null,
    onClose: (() -> Unit)? = null,
    preview: Boolean = false,
    previewStep: String? = null,
    previewTargets: Map<GoalMetric, Double> = emptyMap(),
    returningUser: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var touring by rememberSaveable(returningUser) { mutableStateOf(initial == null && !(preview && previewStep != null)) }
    val pages = rememberSaveableStateHolder()
    val context = LocalContext.current
    var signedInSubject by rememberSaveable { mutableStateOf<String?>(null) }
    var googleName by rememberSaveable { mutableStateOf<String?>(null) }
    var googleBusy by remember { mutableStateOf(false) }
    var googleMessage by remember { mutableStateOf<String?>(null) }
    var missingAccount by remember { mutableStateOf(false) }
    val onGoogle: (() -> Unit)? = googleSignIn?.let { signIn ->
        {
            // Resume only the account that completed sign-in in this setup flow.
            // A restored or switched account must pass the normal sign-in path.
            if (!returningUser && !googleBusy && !preview && signedInSubject != null &&
                AccountStore(context).load()?.sub == signedInSubject
            ) {
                touring = false
            } else if (!googleBusy) {
                googleBusy = true
                googleMessage = null
                missingAccount = false
                scope.launch {
                    try {
                        val account = signIn().getOrThrow()
                        // MainActivity observes the saved account and opens the existing profile.
                        if (returningUser) return@launch
                        if (signedInSubject != account.sub) pages.removeState("questions")
                        signedInSubject = account.sub
                        googleName = account.firstName
                        touring = false
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        missingAccount = error is GoogleAuthError.NoAccount
                        googleMessage = signInIssue(error)
                    } finally {
                        googleBusy = false
                    }
                }
            }
        }
    }
    Crossfade(touring, animationSpec = tween(380), label = "tour") { tour ->
        pages.SaveableStateProvider(if (tour) "tour" else "questions") {
            if (tour) {
                IntroTour(onFinish = { touring = false }, onGoogle = onGoogle, googleBusy = googleBusy,
                    returningUser = returningUser && onGoogle != null,
                    googleMessage = googleMessage, resumingAccount = signedInSubject != null && !preview,
                    addAccount = if (missingAccount && !preview) ({
                        val intent = android.content.Intent(android.provider.Settings.ACTION_ADD_ACCOUNT)
                            .putExtra(android.provider.Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
                        runCatching { context.startActivity(intent) }.onFailure {
                            googleMessage = "Open Android Settings to add a Google account, then retry."
                            missingAccount = false
                        }
                    }) else null)
            } else {
                ProfileQuestions(onDone, initial, onBack = if (initial == null) ({ touring = true }) else onClose,
                    suggestedName = googleName, preview = preview, previewStep = previewStep, previewTargets = previewTargets)
            }
        }
    }
}

@Composable
private fun ProfileQuestions(
    onDone: (UserProfile) -> Unit,
    initial: UserProfile?,
    onBack: (() -> Unit)?,
    suggestedName: String?,
    preview: Boolean,
    previewStep: String?,
    previewTargets: Map<GoalMetric, Double>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val store = remember(context, preview) { if (preview) null else ProfileStore(context) }
    val start = remember { initial ?: store?.load() ?: UserProfile() }
    val today = remember { LocalDate.now() }

    var name by rememberSaveable { mutableStateOf(start.name.ifBlank { suggestedName.orEmpty() }) }
    var sex by rememberSaveable { mutableStateOf(start.sex) }
    var birth by rememberSaveable { mutableStateOf(start.birthDate?.toString()) }
    var heightCm by rememberSaveable { mutableStateOf(start.heightCm) }
    var weightKg by rememberSaveable { mutableStateOf(start.weightKg) }
    var units by rememberSaveable { mutableStateOf(start.units) }
    val firstSetup = initial == null || (preview && previewStep != "EDIT")
    val startingFocus = start.goals.firstOrNull()?.takeIf { firstSetup && it in startingAreas }
    var primary by rememberSaveable { mutableStateOf(startingFocus) }
    var extras by rememberSaveable {
        val previewArea = if (preview) Step.entries.firstOrNull { it.name == previewStep }?.priorityArea else null
        mutableStateOf((start.goals + listOfNotNull(previewArea)) - listOfNotNull(startingFocus).toSet())
    }
    var priorities by rememberSaveable { mutableStateOf(start.priorities) }
    var trackCycle by rememberSaveable { mutableStateOf(start.trackCycle) }
    var heightEdited by rememberSaveable { mutableStateOf(false) }
    var weightEdited by rememberSaveable { mutableStateOf(false) }
    var prefilled by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var invalidFields by remember { mutableStateOf(emptySet<String>()) }
    val canTrackCycle = sex == Sex.FEMALE || sex == Sex.OTHER
    val goals = setupGoals(primary, extras, canTrackCycle)
    val guideStart = if (preview) GuidePage.entries.firstOrNull { it.name == previewStep } else null
    var guide by rememberSaveable { mutableStateOf(guideStart) }
    var privacy by rememberSaveable { mutableStateOf(preview && previewStep == "PRIVACY") }
    var guideIntro by rememberSaveable { mutableStateOf(preview && previewStep == "GUIDE_START") }
    var tour by rememberSaveable {
        mutableStateOf(if (preview) FocusPreview.entries.firstOrNull { it.name == previewStep } else null)
    }
    val answers = rememberSaveable {
        mutableStateOf(hashMapOf<String, Double>().apply {
            if (preview) questions.forEach { q -> previewTargets[q.metric]?.let { put(q.step.name, it) } }
        })
    }
    val targets = remember(goals.toList(), answers.value, today) { setupPlan(goals, answers.value, today) }
    var skipDetails by rememberSaveable { mutableStateOf(false) }
    var showMoreGoals by rememberSaveable { mutableStateOf(extras.any { it !in startingAreas }) }
    val steps = remember(canTrackCycle, goals, primary, preview, initial, skipDetails) {
        Step.entries.filter { step ->
            val question = questions.firstOrNull { it.step == step }
            when {
                skipDetails && step in personalDetails -> false
                step == Step.INTRO || step == Step.WELCOME || step == Step.FOCUS -> firstSetup
                step == Step.WIND_DOWN -> firstSetup && FocusArea.SLEEP in goals
                step == Step.CYCLE -> canTrackCycle
                step.priorityArea != null -> step.priorityArea in goals
                question == null -> true
                preview && previewStep == step.name -> true
                else -> firstSetup && question.area in goals
            }
        }.sortedBy { step ->
            // Ask about the first choice before offering more, without repeating its questions.
            if (primary != null && step.priorityArea == primary) Step.FOCUS.ordinal else step.ordinal
        }
    }
    var stepIndex by rememberSaveable {
        val route = when (previewStep) {
            "PRIVACY" -> "INTRO"
            "BASICS" -> "WELCOME"
            "EXTRA_FITNESS" -> "EXTRA_FOCUS"
            "GUIDE_START", "PREPARE" -> "DONE"
            else -> previewStep
        }
        mutableIntStateOf(if (guideStart != null) steps.lastIndex else if (preview) steps.indexOfFirst { it.name == route }.coerceAtLeast(0) else 0)
    }

    // The date wheels show a value even before the user picks one; it's saved on Continue only.
    val startBirth = remember { start.birthDate ?: today.minusYears(30).withDayOfYear(1) }
    val wheelYear = rememberSaveable { mutableIntStateOf(startBirth.year) }
    val wheelMonth = rememberSaveable { mutableIntStateOf(startBirth.monthValue) }
    val wheelDay = rememberSaveable { mutableIntStateOf(startBirth.dayOfMonth) }
    var confirmDefaultDate by rememberSaveable { mutableStateOf(false) }
    // Only a change to the confirmation gate needs to recompose the surrounding setup screen.
    val wheel by remember {
        derivedStateOf { BirthWheelSelection(today, wheelYear.intValue, wheelMonth.intValue, wheelDay.intValue) }
    }
    val needsConfirmation by remember {
        derivedStateOf { needsBirthConfirmation(start.birthDate, wheel.date, startBirth, confirmDefaultDate) }
    }
    fun selectWheel(field: MutableIntState, value: Int) {
        if (field.intValue == value) return
        confirmDefaultDate = false
        field.intValue = value
    }

    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    LaunchedEffect(step == Step.BODY) {
        if (step != Step.BODY || preview || ((heightEdited || heightCm != null) && (weightEdited || weightKg != null))) return@LaunchedEffect
        val body = ProfilePrefill.fromHealthConnect(context)
        if (!heightEdited && heightCm == null && body.heightCm != null) { heightCm = body.heightCm; prefilled = true }
        if (!weightEdited && weightKg == null && body.weightKg != null) { weightKg = body.weightKg; prefilled = true }
    }

    fun profile() = UserProfile(
        name = name.trim(),
        sex = sex,
        birthDate = birth?.let(LocalDate::parse),
        heightCm = heightCm,
        weightKg = weightKg,
        goals = goals,
        priorities = FocusPriority.forGoals(priorities, goals),
        trackCycle = trackCycle && canTrackCycle,
        units = units,
    )

    val question = questions.firstOrNull { it.step == step }
    fun answer(step: Step, target: Double?) {
        answers.value = HashMap(answers.value).apply { if (target == null) remove(step.name) else put(step.name, target) }
    }
    fun leaveField() {
        focusManager.clearFocus()
        invalidFields = emptySet()
    }
    val back: () -> Unit = {
        leaveField()
        when {
            saving -> Unit
            privacy -> privacy = false
            stepIndex > 0 -> stepIndex--
            onBack != null -> onBack()
        }
    }
    val next: () -> Unit = {
        leaveField()
        privacy = false
        if (stepIndex < steps.lastIndex) stepIndex++
    }
    fun skip() {
        if (question != null) answer(step, null)
        step.priorityArea?.let { area ->
            priorities = priorities.filterTo(linkedSetOf()) { it.area != area } + start.priorities.filter { it.area == area }
        }
        if (step == Step.WELCOME || step == Step.BIRTH) {
            birth = start.birthDate?.toString()
            wheelYear.intValue = startBirth.year
            wheelMonth.intValue = startBirth.monthValue
            wheelDay.intValue = startBirth.dayOfMonth
            confirmDefaultDate = false
        }
        if (step == Step.WELCOME || step == Step.BODY) {
            // A late Health Connect read must not repopulate skipped measurements.
            heightEdited = true
            weightEdited = true
            heightCm = start.heightCm
            weightKg = start.weightKg
            prefilled = false
        }
        when (step) {
            Step.WELCOME -> {
                skipDetails = true
                sex = start.sex
                units = start.units
                trackCycle = start.trackCycle
            }
            Step.FOCUS -> primary = null
            Step.EXTRA_FOCUS -> {
                extras = start.goals - listOfNotNull(startingFocus).toSet()
                priorities = skipExtraPriorities(primary, priorities, start.priorities)
                trackCycle = start.trackCycle
            }
            else -> Unit
        }
        next()
    }
    BackHandler(enabled = stepIndex > 0 || onBack != null, onBack = back)

    fun finish() {
        if (saving) return
        val p = profile()
        if (store == null) {
            onDone(p)
            return
        }
        val newGoals = if (initial == null) targets.values else emptyList()
        saving = true
        failed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (newGoals.isNotEmpty()) {
                        val goalStore = GoalStore(context)
                        val existing = goalStore.load()
                        goalStore.save(existing + newGoals.filter { goal -> existing.none { it.metric == goal.metric } })
                    }
                    store.save(p)
                    val settings = SettingsStore(context)
                    settings.save(Personalise.scoringSettings(p, settings.settings()))
                    store.onboarded = true
                }
                onDone(p)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
        }
    }

    val canContinue = !saving && when (step) {
        Step.NAME -> name.isNotBlank()
        Step.BIRTH -> !needsConfirmation
        Step.FOCUS -> primary != null
        Step.EXTRA_FOCUS -> !firstSetup || goals.any { it != primary }
        Step.BODY -> invalidFields.isEmpty()
        Step.WELLBEING_BARRIERS, Step.SLEEP_PRIORITIES, Step.FITNESS_PRIORITIES ->
            canSubmitPriority(step.priorityArea, priorities, start.priorities, firstSetup)
        else -> question == null || step.name in answers.value
    }
    val advance = {
        when {
            step == Step.DONE -> finish()
            !canContinue -> Unit
            else -> {
                if (step == Step.WELCOME) skipDetails = false
                if (step == Step.BIRTH) birth = wheel.date.toString()
                if (step == Step.BODY) {
                    // A pending Health Connect read must not change a confirmed blank.
                    heightEdited = true
                    weightEdited = true
                }
                next()
            }
        }
    }
    val optional = question != null || step.priorityArea != null || step in setOf(Step.BIRTH, Step.BODY, Step.FOCUS, Step.EXTRA_FOCUS)

    if (saving || (preview && previewStep == "PREPARE" && step == Step.DONE)) {
        Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            ActivityIndicator(color = Palette.accent)
            Spacer(Modifier.height(16.dp))
            Text(if (firstSetup) "Saving your preferences…" else "Saving your profile…",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            if (preview) Text("Preview only", color = Palette.textSecondary)
        }
        return
    }
    val rtl = LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    if (privacy) DataUseSheet { privacy = false }
    if (guideIntro) {
        GuideWelcome(back = { guideIntro = false }, open = { guideIntro = false; guide = it })
        return
    }
    guide?.let { page ->
        ScoreGuide(page) { guide = it }
        return
    }
    tour?.let { page ->
        FocusPreviewPager(page) { tour = null }
        return
    }
    SetupPanels(step, preview, back, next) { panelStep, drag ->
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                val closing = stepIndex == 0 && !firstSetup
                if (stepIndex > 0 || onBack != null) {
                    Box(
                        Modifier.align(Alignment.CenterStart).size(48.dp).clip(CircleShape)
                            .clickable(role = Role.Button, onClick = back),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Icon(
                            if (closing) Icons.Filled.Close else Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            if (closing) "Close" else "Back",
                            tint = Palette.textPrimary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                SetupProgress(steps.indexOf(panelStep), steps.size, drag)
                if (optional && step != Step.EXTRA_FOCUS) {
                    Box(
                        Modifier.align(Alignment.CenterEnd).widthIn(min = 48.dp).heightIn(min = 48.dp)
                            .clip(CircleShape).clickable(enabled = panelStep == step, role = Role.Button, onClick = ::skip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Skip", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    }
                }
            }

            AnimatedContent(
                targetState = panelStep to drag,
                contentKey = { it.first },
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .questionSwipe(drag, allowBack = stepIndex > 0 && !saving && panelStep == step,
                        allowNext = canContinue && step != Step.DONE && panelStep == step, back = back, next = advance),
                transitionSpec = {
                    val fromRight = (steps.indexOf(targetState.first) > steps.indexOf(initialState.first)) != rtl
                    (slideInHorizontally(tween(320)) { if (fromRight) it / 6 else -it / 6 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(280)) { if (fromRight) -it / 8 else it / 8 } + fadeOut(tween(160)))
                },
                label = "profileStep",
            ) { (current, pageDrag) ->
                Column(
                    setupFocus().graphicsLayer {
                        translationX = pageDrag.floatValue * size.width * (if (rtl) .125f else -.125f)
                    }.softPage { pageDrag.floatValue * .55f }
                        .fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (current) {
                        Step.INTRO -> {
                            Atom(size = 104.dp, color = AtomColor.SKY, expression = AtomExpression.HAPPY,
                                motion = AtomMotion.IDLE, shadow = true)
                            Ask("Welcome to Open Health", "Let’s tailor your scores and goals.")
                            TextButton(onClick = { privacy = true }) {
                                Text("Data and privacy", color = Palette.accent)
                            }
                        }
                        Step.NAME -> {
                            NameStep(name, { name = it.take(40) }, autoFocus = !preview, onNext = {
                                if (name.isNotBlank() && step == Step.NAME) next()
                            })
                        }
                        Step.WIND_DOWN -> Unit // WindDown owns its controls and system back.
                        Step.WELCOME -> {
                            Atom(size = 106.dp, color = AtomColor.SKY, expression = AtomExpression.HAPPY,
                                motion = AtomMotion.IDLE, shadow = true)
                            Spacer(Modifier.height(10.dp))
                            Ask("A bit about you, ${name.trim()}", "Your details help estimate heart rate zones and sleep needs.")
                            GlassTextButton(onClick = ::skip, enabled = panelStep == step) {
                                Text("Skip personal details")
                            }
                        }
                        Step.SEX -> {
                            Ask("What’s your sex?", "Helps estimate your heart rate zones.")
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Sex.entries.forEach { option ->
                                    ChoiceTile(option.label, option == sex, { sex = option })
                                }
                            }
                        }
                        Step.BIRTH -> {
                            Ask("When’s your birthday?")
                            BirthWheels(
                                wheel,
                                onYear = { selectWheel(wheelYear, it) },
                                onMonth = { selectWheel(wheelMonth, it) },
                                onDay = { selectWheel(wheelDay, it) },
                            )
                            if (needsConfirmation) {
                                Text("Use this date", Modifier.clip(CircleShape)
                                    .clickable(role = Role.Button) { confirmDefaultDate = true }
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                    style = MaterialTheme.typography.labelLarge, color = Palette.accent)
                            } else {
                                val age = Period.between(wheel.date, today).years
                                Text("$age years old", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                            }
                        }
                        Step.UNITS -> {
                            Ask("Which units do you use?")
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ChoiceTile("Imperial", units == Units.IMPERIAL, { units = Units.IMPERIAL },
                                    "Miles, feet and pounds")
                                ChoiceTile("Metric", units == Units.METRIC, { units = Units.METRIC },
                                    "Kilometres, centimetres and kilograms")
                            }
                            Text("Change this anytime in Profile.", style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center, color = Palette.textSecondary)
                        }
                        Step.BODY -> {
                            Ask("Height and weight", if (prefilled) "From Health Connect. Adjust if needed." else "Slide the ruler or tap a number.")
                            Segmented(Units.entries.map { it.label }, units.ordinal, {
                                leaveField()
                                units = Units.entries[it]
                            })
                            BodyPickers(units, heightCm, weightKg,
                                { heightEdited = true; heightCm = it },
                                { weightEdited = true; weightKg = it }, CardThemes.strain) { field, valid ->
                                invalidFields = if (valid) invalidFields - field else invalidFields + field
                            }
                            if (invalidFields.isNotEmpty()) {
                                Text(
                                    if (units == Units.METRIC) "Enter a height of 100–230 cm and a weight of 30–250 kg."
                                    else "Use 3 ft 3 in–7 ft 7 in and a weight of 66–551 lb.",
                                    textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Step.FOCUS -> {
                            Ask("What matters most to you?")
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                startingAreas.forEach { area ->
                                    GoalTile(area.theme(), area.label, area.blurb, area == primary, singleChoice = true) {
                                        primary = area
                                    }
                                }
                            }
                        }
                        Step.EXTRA_FOCUS -> {
                            Ask(if (primary == null) "What would you like to focus on?" else "Anything else to focus on?",
                                "Choose as many as you like.")
                            val remaining = startingAreas.filter { it != primary }
                            val additional = FocusArea.entries.filter { it !in startingAreas && (it != FocusArea.CYCLE || canTrackCycle) }
                            val expanded = primary == null || showMoreGoals || additional.any { it in extras }
                            val visible = if (expanded) remaining + additional else remaining
                            visible.forEach { area ->
                                GoalTile(area.theme(), area.label, area.blurb, area in extras) {
                                    extras = if (area in extras) extras - area else extras + area
                                    if (area == FocusArea.CYCLE) trackCycle = area in extras
                                }
                            }
                            if (!expanded) {
                                Text("Show more goals", Modifier.clip(CircleShape)
                                    .clickable(role = Role.Button) { showMoreGoals = true }
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                    style = MaterialTheme.typography.labelLarge, color = Palette.accent)
                            }
                        }
                        Step.WELLBEING_BARRIERS, Step.SLEEP_PRIORITIES, Step.FITNESS_PRIORITIES -> {
                            Ask(when (current) {
                                Step.WELLBEING_BARRIERS -> "What gets in the way of feeling your best?"
                                Step.SLEEP_PRIORITIES -> "What would you like to improve about your sleep?"
                                else -> "What part of your fitness would you like to improve?"
                            })
                            PriorityChoices(requireNotNull(current.priorityArea), priorities) { priorities = it }
                        }
                        Step.SLEEP_GOAL, Step.FITNESS_GOAL, Step.STRESS_GOAL, Step.STEPS_GOAL -> {
                            val q = questions.first { it.step == current }
                            Ask(q.title, q.subtitle)
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                q.options.forEach { target ->
                                    ChoiceTile(q.label(target), answers.value[current.name] == target, { answer(current, target) })
                                }
                            }
                        }
                        Step.CYCLE -> {
                            Ask("Track your cycle?", "Log periods and symptoms here.")
                            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ChoiceTile("Yes, track my cycle", trackCycle, {
                                    trackCycle = true
                                    extras = extras.withCycleTracking(true)
                                })
                                ChoiceTile("Not now", !trackCycle, {
                                    trackCycle = false
                                    extras = extras.withCycleTracking(false)
                                }, "You can turn this on later in Profile.")
                            }
                            Text("Cycle estimates are not contraception.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        Step.DONE -> Summary(profile(), targets)
                    }
                }
            }

            if (firstSetup && step.priorityArea != null) {
                val startPage = FocusPreview.firstFor(step.priorityArea, priorities)
                if (startPage != null) {
                    BigButton(startPage.action, { tour = startPage }, Modifier.padding(top = 6.dp),
                        primary = false, enabled = panelStep == step)
                }
            }
            if (step == Step.EXTRA_FOCUS) {
                BigButton("Skip", ::skip, primary = false, enabled = panelStep == step)
            }
            if (step == Step.DONE) {
                if (failed) Text("Couldn’t finish saving your profile. Please try again.",
                    color = Palette.critical, style = MaterialTheme.typography.bodyMedium)
                BigButton("How the rings work", { guideIntro = true }, primary = false, enabled = !saving)
            }
            BigButton(
                when (step) {
                    Step.DONE -> when {
                        saving -> "Saving…"
                        !firstSetup -> "Save changes"
                        targets.isNotEmpty() || priorities.any { it.area in goals } -> "Start my plan"
                        else -> "Finish setup"
                    }
                    else -> "Continue"
                },
                advance,
                Modifier.padding(top = 10.dp),
                enabled = canContinue && panelStep == step,
            )
        }
    }
}

/** Shown after setup has finished. Neither the button nor the timeout saves the profile again. */
@Composable
internal fun ProfileComplete(autoAdvance: Boolean = true, onContinue: () -> Unit) {
    val latestContinue by rememberUpdatedState(onContinue)
    val accessibility = LocalAccessibilityManager.current
    val exploring = LocalContext.current.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        ?.isTouchExplorationEnabled == true
    if (autoAdvance && !exploring) LaunchedEffect(accessibility) {
        val timeout = accessibility?.calculateRecommendedTimeoutMillis(2_000L,
            containsIcons = true, containsText = true, containsControls = true) ?: 2_000L
        delay(timeout)
        latestContinue()
    }
    BackHandler(onBack = onContinue)
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(76.dp).background(Palette.good.copy(alpha = .12f), CircleShape)
                .padding(13.dp), tint = Palette.good)
            Spacer(Modifier.height(22.dp))
            Text("You’re all set", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("You can edit your profile anytime in Settings.", Modifier.widthIn(max = 300.dp),
                style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary, textAlign = TextAlign.Center)
        }
        BigButton("Get started", onContinue)
    }
}

/** Keep the controls in place between questions. Only the full-screen reminder replaces them. */
@Composable
private fun SetupPanels(
    step: Step, preview: Boolean, back: () -> Unit, next: () -> Unit,
    questions: @Composable (Step, MutableFloatState) -> Unit,
) {
    val offset = remember(step) { mutableFloatStateOf(0f) }
    AnimatedContent(
        targetState = step to offset,
        contentKey = { it.first == Step.WIND_DOWN },
        modifier = Modifier.fillMaxSize().background(Palette.background),
        transitionSpec = { fadeIn(tween(290)) togetherWith fadeOut(tween(230)) },
        label = "Setup schedule",
    ) { (panel, drag) ->
        if (panel == Step.WIND_DOWN) {
            WindDown(preview = preview, onBack = back, onNext = next, active = step == panel)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { questions(panel, drag) }
        }
    }
}

@Composable
private fun Ask(title: String, line: String? = null) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), color = Palette.textPrimary, textAlign = TextAlign.Center)
        if (line != null) {
            Spacer(Modifier.height(6.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), color = Palette.textSecondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun NameStep(name: String, onName: (String) -> Unit, autoFocus: Boolean, onNext: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!autoFocus) return@LaunchedEffect
        delay(380)
        runCatching { focus.requestFocus() }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Ask("What’s your first name?")
        val style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp, textAlign = TextAlign.Center, color = Palette.textPrimary)
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicTextField(
                name,
                onName,
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = "Your first name" },
                textStyle = style,
                singleLine = true,
                cursorBrush = SolidColor(Palette.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onNext() }, onDone = { onNext() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.Center) {
                        if (name.isEmpty()) Text("First name", style = style.copy(color = Palette.textMuted))
                        inner()
                    }
                },
            )
        }
        androidx.compose.material3.HorizontalDivider(color = Palette.hairline)
    }
}

@Composable
private fun BirthWheels(
    wheel: BirthWheelSelection,
    onYear: (Int) -> Unit,
    onMonth: (Int) -> Unit,
    onDay: (Int) -> Unit,
) {
    val minYear = wheel.minYear
    val years = remember(minYear, wheel.maxYear) { (minYear..wheel.maxYear).map { it.toString() } }
    val locale = Locale.getDefault()
    val months = remember(wheel.maxMonth, locale) { Month.entries.take(wheel.maxMonth).map { it.getDisplayName(java.time.format.TextStyle.SHORT, locale) } }
    val days = remember(wheel.maxDay) { (1..wheel.maxDay).map { it.toString() } }
    val row = maxOf(48.dp, with(LocalDensity.current) { 32.sp.toDp() + 12.dp })
    WheelPicker(listOf(
        WheelColumn(days, wheel.date.dayOfMonth - 1, "Day", .8f) { onDay(it + 1) },
        WheelColumn(months, wheel.date.monthValue - 1, "Month") { onMonth(it + 1) },
        WheelColumn(years, wheel.date.year - minYear, "Year", 1.1f) { onYear(it + minYear) },
    ), row)
}

// Whole-inch and whole-pound displays include the rounded metric endpoints.
// Keep the original metric value on a unit change. Only convert on an actual edit.
internal object BodyLimits {
    val cm = 100.0..230.0
    val kg = 30.0..250.0
    val inches = (cm.start / UnitConvert.CM_PER_INCH).roundToInt()..(cm.endInclusive / UnitConvert.CM_PER_INCH).roundToInt()
    val pounds = UnitConvert.kgToLb(kg.start).roundToInt()..UnitConvert.kgToLb(kg.endInclusive).roundToInt()

    fun height(totalInches: Double) = (totalInches * UnitConvert.CM_PER_INCH).coerceIn(cm)
    fun weight(lb: Double) = UnitConvert.lbToKg(lb).coerceIn(kg)
}

// Keep incomplete edits visible across the two fields. Never invent a missing foot value.
internal data class ImperialHeight(val feet: Int?, val inches: Int?) {
    private val total = feet?.let { it * 12 + (inches ?: 0) }
    val valid = if (total == null) inches == null else (inches ?: 0) in 0..11 && total in BodyLimits.inches
    val cm = if (valid) total?.let { BodyLimits.height(it.toDouble()) } else null
}

@Composable
private fun BodyPickers(
    units: Units,
    heightCm: Double?,
    weightKg: Double?,
    onHeight: (Double?) -> Unit,
    onWeight: (Double?) -> Unit,
    theme: CardTheme,
    onValid: (String, Boolean) -> Unit,
) {
    val metric = units == Units.METRIC
    var draft by remember(units) { mutableStateOf<ImperialHeight?>(null) }
    fun editHeight(value: ImperialHeight) {
        draft = value
        onValid("Height", value.valid)
        if (value.valid || value.feet == null) onHeight(value.cm)
    }
    Measure("Height") {
        if (metric) {
            NumeralField(
                heightCm?.roundToInt()?.toString().orEmpty(),
                "170",
                { onHeight(it.toDoubleOrNull()) },
                "Height in centimetres",
                range = BodyLimits.cm, onValid = onValid,
            )
            UnitLabel("cm")
        } else {
            val height = draft ?: heightCm?.let(UnitConvert::cmToFeetInches)?.let { ImperialHeight(it.first, it.second) }
                ?: ImperialHeight(null, null)
            NumeralField(
                height.feet?.toString().orEmpty(),
                "5",
                { editHeight(height.copy(feet = it.toIntOrNull())) },
                "Height, feet",
                range = 3.0..7.0, onValid = onValid,
                width = 64.dp,
            )
            UnitLabel("ft")
            NumeralField(
                height.inches?.toString().orEmpty(),
                if (height.feet == null) "7" else "0",
                { editHeight(height.copy(inches = it.toIntOrNull())) },
                "Height, inches",
                range = 0.0..11.0, onValid = onValid,
                width = 84.dp,
            )
            UnitLabel("in")
        }
    }
    if (metric) {
        RulerPicker(
            (heightCm ?: 170.0).toFloat(), BodyLimits.cm.start.toFloat()..BodyLimits.cm.endInclusive.toFloat(), 1f, 10,
            { onHeight(it.toDouble()) }, theme.deep, "Height ruler",
        )
    } else {
        RulerPicker(
            ((heightCm ?: 170.0) / UnitConvert.CM_PER_INCH).toFloat(),
            BodyLimits.inches.first.toFloat()..BodyLimits.inches.last.toFloat(), 1f, 12,
            {
                draft = null
                onValid("Height", true)
                onHeight(BodyLimits.height(it.toDouble()))
            }, theme.deep, "Height ruler",
            labelFor = { "${(it / 12).roundToInt()} ft" },
        )
    }
    Spacer(Modifier.height(6.dp))
    Measure("Weight") {
        if (metric) {
            NumeralField(
                weightKg?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                "70.0",
                { onWeight(it.toDoubleOrNull()) },
                "Weight in kilograms",
                range = BodyLimits.kg, onValid = onValid,
                width = 150.dp,
                keyboard = KeyboardType.Decimal,
                ime = ImeAction.Done,
            )
            UnitLabel("kg")
        } else {
            NumeralField(
                weightKg?.let { UnitConvert.kgToLb(it).roundToInt().toString() }.orEmpty(),
                "154",
                { onWeight(it.toDoubleOrNull()?.let(BodyLimits::weight)) },
                "Weight in pounds",
                range = BodyLimits.pounds.first.toDouble()..BodyLimits.pounds.last.toDouble(), onValid = onValid,
                ime = ImeAction.Done,
            )
            UnitLabel("lb")
        }
    }
    if (metric) {
        RulerPicker(
            (weightKg ?: 70.0).toFloat(), BodyLimits.kg.start.toFloat()..BodyLimits.kg.endInclusive.toFloat(), 0.5f, 10,
            { onWeight(it.toDouble()) }, theme.deep, "Weight ruler",
        )
    } else {
        RulerPicker(
            UnitConvert.kgToLb(weightKg ?: 70.0).toFloat(),
            BodyLimits.pounds.first.toFloat()..BodyLimits.pounds.last.toFloat(), 1f, 10,
            { onWeight(BodyLimits.weight(it.toDouble())) }, theme.deep, "Weight ruler",
        )
    }
}

@Composable
private fun Measure(label: String, numerals: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        Row(verticalAlignment = Alignment.Bottom) { numerals() }
    }
}

@Composable
private fun UnitLabel(text: String) {
    Text(text, Modifier.padding(bottom = 14.dp, end = 6.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
}

private fun FocusArea.theme(): CardTheme = when (this) {
    FocusArea.WELLBEING -> CardThemes.health
    FocusArea.SLEEP -> CardThemes.sleep
    FocusArea.FITNESS -> CardThemes.strain.copy(glyph = Glyph.BOLT)
    FocusArea.STRESS -> CardThemes.stress
    FocusArea.WEIGHT -> CardThemes.goals.copy(glyph = Glyph.STAIRS)
    FocusArea.CYCLE -> CardThemes.cycle
    FocusArea.LONGEVITY -> CardThemes.recovery.copy(glyph = Glyph.SPARK)
}

@Composable
private fun Summary(profile: UserProfile, targets: Map<FocusArea, Goal>) {
    val hasPlan = targets.isNotEmpty() || profile.priorities.isNotEmpty()
    val age = profile.age()
    val maxHr = age?.let { Personalise.maxHr(profile.sex, it) }
    val sleep = Personalise.sleepNeed(age, profile.sex, profile.cycleEnabled)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Atom(size = 104.dp, color = if (profile.cycleEnabled) AtomColor.BLUSH else AtomColor.MINT, expression = AtomExpression.EXCITED, motion = AtomMotion.CELEBRATE)
        Spacer(Modifier.height(18.dp))
        Text(
            if (hasPlan) "Your personal plan" else "Your starting points",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            color = Palette.textPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(if (hasPlan) "Review your goals and estimates." else "Update your details anytime in Profile.",
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
    }
    Spacer(Modifier.height(4.dp))
    profile.goals.forEach { area ->
        val target = targets[area]
        val guidance = profile.priorities.filter { it.area == area }.joinToString("\n") { it.guidance }
        if (target != null || guidance.isNotBlank()) {
            SummaryRow(area.theme(), target?.title ?: area.label, "", guidance)
        }
    }
    if (maxHr != null) SummaryRow(CardThemes.health, "Max heart rate", "${maxHr.bpm} bpm", "${maxHr.formula} formula, age $age")
    SummaryRow(CardThemes.sleep, "Sleep need", "${fmt(sleep.minHours)} to ${fmt(sleep.maxHours)} h", sleep.hint)
    profile.bmi?.let { bmi -> SummaryRow(CardThemes.goals, "BMI", String.format(Locale.US, "%.1f", bmi), Personalise.bmiNotes(profile, bmi).first()) }
    if (profile.cycleEnabled) SummaryRow(CardThemes.cycle, "Cycle tracking", "On", "Log your last period to start.")
}

private fun fmt(h: Double) = if (h % 1.0 == 0.0) h.toInt().toString() else String.format(Locale.US, "%.1f", h)

@Composable
private fun SummaryRow(theme: CardTheme, label: String, value: String, detail: String) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphChip(theme, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            }
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
    }
}

/** Never render raw authentication or transport exceptions in a user-facing message. */
internal fun signInIssue(error: Exception): String? = when (error) {
    is GoogleAuthError.Cancelled -> null
    is GoogleAuthError -> error.userMessage
    else -> "Google sign-in failed. Try again."
}
