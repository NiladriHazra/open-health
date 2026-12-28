package dev.watchtracker.ui.onboarding

import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.components.TypingDots
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.R
import dev.watchtracker.DataUseTopic
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.drawWelcomeDial
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

private enum class TourSlide(val title: String, val line: String, val theme: CardTheme, val sky: Int) {
    WELCOME("", "", CardThemes.atom, R.drawable.bg_sky_morning),
    WATCH("Sleep", "See how sleep affects recovery.", CardThemes.sleep, R.drawable.bg_sleep),
    ATOM("Meet Atom", "Ask about your day or plan a workout.", CardThemes.atom, R.drawable.bg_sky_light),
    TRAIN("Fitness", "Track your route, pace and effort.", CardThemes.stress, R.drawable.bg_strain),
    NOTES("Journal", "Find habits behind your best days.", CardThemes.goals, R.drawable.bg_sky_evening),
    BODY("Your body", "Follow body metrics and cycle trends.", CardThemes.cycle, R.drawable.bg_sky_dawn),
    FOOD("Nutrition", "Snap a meal and review portions.", CardThemes.recovery, R.drawable.bg_recovery),
    STRENGTH("Strength", "Log sets and track your lifts.", CardThemes.strain, R.drawable.bg_sky_noon),
}

@Composable
internal fun IntroTour(
    onFinish: () -> Unit,
    onGoogle: (() -> Unit)? = null,
    googleBusy: Boolean = false,
    googleMessage: String? = null,
    reviewPage: Int? = null,
    resumingAccount: Boolean = false,
    addAccount: (() -> Unit)? = null,
    returningUser: Boolean = false,
) {
    val slides = TourSlide.entries
    val pager = rememberPagerState(initialPage = (reviewPage ?: 0).coerceIn(slides.indices)) { slides.size }
    var privacy by rememberSaveable(returningUser) { mutableStateOf(returningUser || reviewPage == slides.size) }
    var plan by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val context = LocalContext.current
    val reduced = remember(context) {
        !android.animation.ValueAnimator.areAnimatorsEnabled() ||
            context.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled
    }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var manual by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(dragged) { if (dragged) manual = true }
    // Cancellation is silent. A real sign-in error opens the existing retry and account controls.
    LaunchedEffect(googleMessage) {
        if (googleMessage != null) { manual = true; privacy = true }
    }
    LaunchedEffect(pager.settledPage, manual, privacy, plan, googleBusy) {
        if (manual || privacy || plan || googleBusy || reduced || reviewPage != null || pager.settledPage == slides.lastIndex) return@LaunchedEffect
        delay(8500)
        if (!pager.isScrollInProgress) pager.animateScrollToPage(pager.settledPage + 1, animationSpec = tween(500))
    }
    BackHandler(privacy) { if (!googleBusy) privacy = false }
    if (plan) dev.watchtracker.ui.screens.BetaPlanSheet(
        onContinue = { plan = false; (onGoogle ?: onFinish)() },
        continueLabel = if (onGoogle != null && !resumingAccount) "Continue with Google" else "Continue",
        onDismiss = { plan = false },
    )
    Crossfade(privacy, animationSpec = tween(260), label = "Account") { signingIn ->
        if (signingIn) {
            AccountWelcome(onGoogle, onFinish, googleBusy, googleMessage, { privacy = false }, { plan = true },
                resumingAccount, addAccount, returningUser)
        } else {
            Box(Modifier.fillMaxSize().background(Palette.background)) {
                // A shared backdrop prevents the vertical seam between two cropped images.
                val first by remember(pager) {
                    androidx.compose.runtime.derivedStateOf {
                        kotlin.math.floor(pager.currentPage + pager.currentPageOffsetFraction).toInt().coerceIn(slides.indices)
                    }
                }
                TourSky(slides[first], Modifier.fillMaxSize())
                if (first < slides.lastIndex) TourSky(slides[first + 1], Modifier.fillMaxSize().graphicsLayer {
                    alpha = (pager.currentPage + pager.currentPageOffsetFraction - first).coerceIn(0f, 1f)
                })
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), userScrollEnabled = !googleBusy) { index ->
                        val slide = slides[index]
                        val active = !reduced && pager.settledPage == index && !privacy && !googleBusy
                        Box(Modifier.fillMaxSize()) {
                            Column(Modifier.softPage { pager.getOffsetDistanceInPages(index) }.fillMaxSize().padding(horizontal = 28.dp)
                                .padding(top = 16.dp, bottom = 10.dp)
                                .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                if (index == 0) Welcome(active) else Feature(slide, active)
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            slides.forEachIndexed { i, slide ->
                                Box(Modifier.size(width = 28.dp, height = 48.dp).semantics {
                                    contentDescription = slide.title.ifEmpty { "Welcome" }
                                    selected = pager.currentPage == i
                                }.clickable(enabled = !googleBusy, role = Role.Tab) {
                                    manual = true
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                                    scope.launch { pager.animateScrollToPage(i, animationSpec = tween(380)) }
                                }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Palette.textPrimary.copy(
                                        alpha = if (pager.currentPage == i) .78f else .19f)))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        BigButton(
                            when {
                                googleBusy -> "Signing in…"
                                onGoogle == null || resumingAccount -> "Continue"
                                else -> "Continue with Google"
                            },
                            onClick = {
                                manual = true
                                if (onGoogle != null) onGoogle() else privacy = true
                            },
                            enabled = !googleBusy,
                        )
                        if (onGoogle != null) TextButton(
                            onClick = { manual = true; privacy = true },
                            enabled = !googleBusy) {
                            Text("Data and privacy", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TourSky(slide: TourSlide, modifier: Modifier) {
    val dark = Palette.isDark
    val night = dark || slide == TourSlide.WATCH
    val art = if (dark && slide == TourSlide.WELCOME) R.drawable.bg_sky_night else slide.sky
    val tint = if (night) slide.theme.ink else slide.theme.deep
    Box(modifier) {
        Image(painterResource(art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to if (!dark && night) Palette.background.copy(.76f) else tint.copy(if (dark) .76f else .12f),
            .105f to tint.copy(if (dark) .75f else .15f),
            .39f to tint.copy(if (dark) .62f else .04f),
            .7f to Palette.background.copy(if (night) .75f else .46f),
            .94f to Palette.background,
        )).grain(.07f))
    }
}

@Composable
private fun Welcome(active: Boolean) {
    val ink = Palette.textPrimary
    Box(Modifier.size(202.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { drawWelcomeDial() }
        Atom(size = 134.dp, color = AtomColor.SKY, expression = AtomExpression.HAPPY, motion = AtomMotion.IDLE,
            animated = active, appear = false, shadow = true)
    }
    Spacer(Modifier.height(22.dp))
    Text(androidx.compose.ui.res.stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge,
        color = ink, textAlign = TextAlign.Center)
    Spacer(Modifier.height(9.dp))
    Text("Sleep, movement and recovery.", style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center, color = ink.copy(.78f))
}

@Composable
private fun Feature(slide: TourSlide, active: Boolean) {
    val ink = if (Palette.isDark || slide == TourSlide.WATCH) Color.White else Palette.textPrimary
    Column(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
        Text(slide.title, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 42.sp, lineHeight = 48.sp), color = ink)
        Spacer(Modifier.height(8.dp))
        Text(slide.line, style = MaterialTheme.typography.bodyLarge.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), color = ink.copy(.9f))
        Spacer(Modifier.height(40.dp))
        val shape = RoundedCornerShape(24.dp)
        val tint = slide.theme.fill
        Box(Modifier.fillMaxWidth().heightIn(min = 252.dp)
            .then(if (slide == TourSlide.WATCH) Modifier else Modifier.clip(shape)
                .background(Brush.linearGradient(listOf(Color.White.copy(.94f), androidx.compose.ui.graphics.lerp(tint, Color.White, .5f))))
                .border(1.dp, Color.White.copy(.72f), shape).padding(16.dp)),
            contentAlignment = Alignment.Center) {
            when (slide) {
                TourSlide.WATCH -> SleepArt(active)
                TourSlide.ATOM -> AtomArt(slide.theme, active)
                TourSlide.TRAIN -> TrainArt(slide.theme, active)
                TourSlide.NOTES -> NotesArt(slide.theme, active)
                TourSlide.BODY -> BodyArt(slide.theme, active)
                TourSlide.FOOD -> FoodTourArt(active)
                TourSlide.STRENGTH -> StrengthArt(slide.theme, active)
                TourSlide.WELCOME -> Unit
            }
        }
    }
}

@Composable
internal fun SleepArt(active: Boolean) {
    val t = reveal(active, 1150)
    val shape = RoundedCornerShape(20.dp)
    val blue = Color(0xFF455997)
    val tile = Modifier.clip(shape).background(Color.White.copy(.85f)).border(1.dp, Color.White.copy(.85f), shape)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).then(tile).padding(14.dp)) {
                Text("Time asleep", style = MaterialTheme.typography.labelLarge, color = blue)
                Text("7h 25m", style = MaterialTheme.typography.headlineSmall, color = blue)
                Canvas(Modifier.fillMaxWidth().height(58.dp).padding(top = 8.dp)) {
                    val stages = listOf(1,2,2,3,3,2,0,2,2,3,1,1,0,1,2,3,2,2,1,0,1)
                    val w = size.width / stages.size
                    stages.forEachIndexed { i, s ->
                        val h = (t * stages.size - i).coerceIn(0f, 1f) * size.height * (.23f + .23f*s)
                        drawRoundRect(blue.copy(.35f + .2f*s), Offset(i*w, size.height-h), Size(w*.81f,h), CornerRadius(w*.32f))
                    }
                }
            }
            Box(Modifier.weight(1f).then(tile).heightIn(min = 129.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                            val stroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                            drawCircle(blue.copy(.13f), style = stroke)
                            drawArc(Brush.sweepGradient(listOf(CardThemes.sleep.deep, CardThemes.atom.fill, blue, CardThemes.sleep.deep)),
                                -90f, 302f * t, false, style = stroke)
                        }
                        Text("84%", color = blue, style = MaterialTheme.typography.headlineSmall)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Sleep score", style = MaterialTheme.typography.labelLarge, color = blue)
                }
            }
        }
        Row(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(blue, Color(0xFF7E8FCD))))
            .border(1.dp, Color.White.copy(.4f), shape).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bedtime tonight", color = Color.White, style = MaterialTheme.typography.labelLarge)
                Text("10:30 PM", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                Text("Wake at 6:30 AM", color = Color.White.copy(.9f), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Outlined.Bedtime, null, tint = Color.White.copy(.88f), modifier = Modifier.size(55.dp))
        }
    }
}

@Composable
private fun AccountWelcome(onGoogle: (() -> Unit)?, onFinish: () -> Unit, busy: Boolean, error: String?,
                           onBack: () -> Unit, onPlan: () -> Unit, resumingAccount: Boolean, addAccount: (() -> Unit)?,
                           returningUser: Boolean) {
    var details by rememberSaveable { mutableStateOf(false) }
    if (details) DataUseSheet { details = false }
    val secondary = Palette.textPrimary.copy(alpha = .76f)
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(horizontal = 20.dp)) {
        if (returningUser) TextButton(onClick = onBack, enabled = !busy, modifier = Modifier.padding(top = 8.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = Palette.textPrimary)
            Text("View tour", color = Palette.textPrimary)
        } else GlassIconButton(onClick = onBack, enabled = !busy, modifier = Modifier.padding(top = 8.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Vault()
            Spacer(Modifier.height(36.dp))
            Text(if (returningUser) "Welcome back" else "You control your data", style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text(when {
                returningUser -> "Your profile is still on this phone."
                onGoogle == null -> "Choose what Open Health can read."
                else -> "Signing in doesn’t grant access to your health records."
            }, style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, color = secondary)
            TextButton(onClick = { details = true }, enabled = !busy) {
                Text("How your data is used", style = MaterialTheme.typography.labelLarge,
                    textDecoration = TextDecoration.Underline, color = Palette.textPrimary)
            }
            error?.let {
                Text(it, Modifier.fillMaxWidth().padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textPrimary, textAlign = TextAlign.Center)
                if (addAccount != null) TextButton(onClick = addAccount, enabled = !busy) {
                    Text("Add Google account", color = Palette.accent)
                }
            }
        }
        BigButton(when {
            busy -> "Signing in…"
            error != null && onGoogle != null -> "Try Google again"
            resumingAccount -> "Continue"
            onGoogle != null -> "Continue with Google"
            else -> "Get started"
        },
            onGoogle ?: onFinish, enabled = !busy)
        TextButton(onClick = onPlan, enabled = !busy, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Free in beta · View features", color = secondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DataUseSheet(initialTopic: DataUseTopic? = null, onClose: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(initialTopic) }
    OpenHealthBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
            val scroll = rememberScrollState()
            // The inner column provides stable item positions in content coordinates while scrolling.
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll)) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(48.dp).background(Palette.accent.copy(alpha = .12f), CircleShape)
                            .padding(11.dp), tint = Palette.accent)
                        Spacer(Modifier.height(12.dp))
                        Text("How your data is used", Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, color = Palette.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text("Your phone calculates scores. Review sharing below.",
                            Modifier.widthIn(max = 340.dp), style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center, color = Palette.textSecondary)
                    }
                    DataUseTopic.entries.forEach { topic ->
                        DataUseItem(topic, expanded == topic, scroll) {
                            expanded = if (expanded == topic) null else topic
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            BigButton("Done", onClose)
        }
    }
}

@Composable
private fun DataUseItem(topic: DataUseTopic, open: Boolean, scroll: ScrollState, onClick: () -> Unit) {
    val icon = when (topic) {
        DataUseTopic.HEALTH -> Icons.Outlined.FavoriteBorder
        DataUseTopic.GOOGLE -> Icons.Outlined.AccountCircle
        DataUseTopic.ATOM -> null
        DataUseTopic.SYNC -> Icons.Outlined.Sync
        DataUseTopic.FRIENDS -> Icons.Outlined.Groups
        DataUseTopic.WEATHER -> null
        DataUseTopic.SUPPORT -> Icons.Outlined.SupportAgent
        DataUseTopic.SERVICES -> Icons.Outlined.Link
    }
    val reveal = if (open) {
        var top by remember { mutableIntStateOf(0) }
        var height by remember { mutableIntStateOf(0) }
        val viewport = scroll.viewportSize
        // Expanding a row can resize the sheet itself. Reveal only after both have been
        // measured. A long disclosure starts at its heading and remains freely scrollable.
        LaunchedEffect(top, height, viewport) {
            if (height == 0 || viewport == 0) return@LaunchedEffect
            val target = when {
                top < scroll.value || height > viewport -> top
                top + height > scroll.value + viewport -> top + height - viewport
                else -> return@LaunchedEffect
            }
            scroll.scrollTo(target)
        }
        Modifier.onPlaced {
            top = it.positionInParent().y.roundToInt()
            height = it.size.height
        }
    } else Modifier
    Row(Modifier.fillMaxWidth().then(reveal).clip(RoundedCornerShape(18.dp)).background(Palette.surface)
        .clickable(role = Role.Button, onClickLabel = if (open) "Collapse" else "Expand", onClick = onClick)
        .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
        .heightIn(min = 68.dp).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            topic == DataUseTopic.ATOM -> dev.watchtracker.ui.atom.Atom(size = 24.dp, appear = false, animated = false)
            topic == DataUseTopic.WEATHER -> dev.watchtracker.ui.screens.WeatherSymbol("partlycloudy_day", Modifier.size(24.dp))
            icon != null -> Icon(icon, null, Modifier.size(24.dp), tint = Palette.accent)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(topic.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(topic.summary, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            if (open) Text(topic.detail, Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        }
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            null, Modifier.size(20.dp), tint = Palette.textSecondary)
    }
}

@Composable
private fun Vault() {
    val dark = Palette.isDark
    val bright = if (dark) Color(0xFF646872) else Color.White
    val base = if (dark) Color(0xFF34363C) else Color(0xFFDFE2E8)
    val edge = if (dark) Color(0xFF24252B) else Color(0xFFC0C5CF)
    val shape = RoundedCornerShape(27)
    val metal = Brush.linearGradient(listOf(bright, base, edge, base))
    val face = Brush.linearGradient(listOf(base, bright.copy(.52f), base))
    val shadow = Color.Black.copy(.35f)
    Box(Modifier.size(184.dp).shadow(18.dp, shape, ambientColor = shadow, spotColor = shadow)
        .background(metal, shape).padding(9.dp).border(1.dp, bright.copy(.75f), shape).background(face, shape),
        contentAlignment = Alignment.Center) {
        val angle = remember { Animatable(-100f) }
        LaunchedEffect(Unit) { angle.animateTo(0f, tween(950, easing = FastOutSlowInEasing)) }
        Box(Modifier.size(118.dp).shadow(12.dp, CircleShape, ambientColor = shadow, spotColor = shadow)
            .background(metal, CircleShape).padding(5.dp).background(face, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.value }) {
                repeat(36) { i ->
                    val a = i * PI / 18
                    val v = Offset(sin(a).toFloat(), -kotlin.math.cos(a).toFloat())
                    drawLine(if (i == 0) CardThemes.atom.deep else if (i%3==0) bright else edge, center + v * (size.width*.39f),
                        center + v*(size.width*.45f), 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            Box(Modifier.size(64.dp).shadow(6.dp, CircleShape).background(metal, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Lock, null, tint = if (dark) Color.White else Color(0xFF70798A), modifier = Modifier.size(26.dp))
            }
        }
    }
}

/** 0 to 1 over [ms] each time [active] turns on; holds 1 otherwise so neighbours look finished. */
@Composable
private fun reveal(active: Boolean, ms: Int = 1100, delayMs: Long = 0): Float {
    val anim = remember { Animatable(1f) }
    LaunchedEffect(active) {
        if (!active) { anim.snapTo(1f); return@LaunchedEffect }
        anim.snapTo(0f)
        delay(delayMs)
        anim.animateTo(1f, tween(ms, easing = FastOutSlowInEasing))
    }
    return anim.value
}

/** Steps through 0..[count] while [active], one step every [stepMs]. */
@Composable
private fun beats(active: Boolean, count: Int, stepMs: Long, startMs: Long = 250): Int {
    var n by remember { mutableIntStateOf(count) }
    LaunchedEffect(active) {
        if (!active) { n = count; return@LaunchedEffect }
        n = 0
        delay(startMs)
        while (n < count) {
            n++
            delay(stepMs)
        }
    }
    return n
}

// ---------------------------------------------------------------------------------------------
@Composable
private fun AtomArt(theme: CardTheme, active: Boolean) {
    val step = beats(active, 3, 900, 300)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            AnimatedVisibility(step >= 1, enter = fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 2 }, exit = fadeOut()) {
                Bubble("Why am I so tired today?", theme.ink, Color.White, Modifier.widthIn(max = 254.dp))
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Atom(
                size = 64.dp,
                color = AtomColor.SKY,
                expression = if (step == 2) AtomExpression.THINKING else AtomExpression.HAPPY,
                motion = if (step == 2) AtomMotion.TYPING else AtomMotion.BOB,
                appear = false, animated = active,
            )
            Spacer(Modifier.width(10.dp))
            AnimatedVisibility(step >= 2, enter = fadeIn(tween(250)) + scaleIn(tween(250), 0.85f), exit = fadeOut()) {
                if (step == 2) {
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .72f)).padding(horizontal = 18.dp, vertical = 13.dp)) {
                        TypingDots(Modifier.size(28.dp, 12.dp), theme.ink)
                    }
                } else {
                    Bubble(
                        "You slept 45 minutes less than usual. Want to plan an earlier bedtime?",
                        Color.White,
                        Color(0xff14233c),
                        Modifier.widthIn(max = 230.dp),
                    )
                }
            }
        }
        AnimatedVisibility(step >= 3, enter = fadeIn(tween(300)), exit = fadeOut()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Remembers you", theme)
                Chip("Sets goals", theme)
            }
        }
    }
}

@Composable
private fun Bubble(text: String, background: Color, ink: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(18.dp)).background(background).padding(horizontal = 14.dp, vertical = 10.dp),
        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Body,
            fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
        color = ink,
    )
}

@Composable
private fun Chip(text: String, theme: CardTheme, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(theme.ink).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PixelGlyph(theme.glyph, Color(0xFFCEE3FF), size = 12.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, lineHeight = 18.sp,
            fontFamily = Body, fontWeight = FontWeight.Medium), color = Color.White)
    }
}

/** A loop through a park, drawn over map-like tiles. */
private val ROUTE = listOf(
    0.12f to 0.78f, 0.22f to 0.62f, 0.2f to 0.42f, 0.32f to 0.28f, 0.5f to 0.24f, 0.62f to 0.34f,
    0.78f to 0.3f, 0.88f to 0.46f, 0.8f to 0.64f, 0.64f to 0.7f, 0.5f to 0.82f, 0.32f to 0.86f, 0.12f to 0.78f,
)

@Composable
internal fun TrainArt(theme: CardTheme, active: Boolean) {
    val t = reveal(active, 2200, 150)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.42f)),
        ) {
            // Map blocks.
            val cell = 22.dp.toPx()
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            for (r in 0 until rows) for (c in 0 until cols) {
                if ((r * 7 + c * 3) % 5 == 0) {
                    drawRoundRect(theme.deep.copy(alpha = 0.16f), Offset(c * cell + 2f, r * cell + 2f), Size(cell - 4f, cell - 4f), CornerRadius(4f))
                }
            }
            val path = Path().apply {
                ROUTE.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * size.width, y * size.height) else lineTo(x * size.width, y * size.height) }
            }
            drawPath(path, theme.ink.copy(alpha = 0.12f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val measure = PathMeasure().apply { setPath(path, false) }
            val seg = Path()
            measure.getSegment(0f, measure.length * t, seg, true)
            drawPath(seg, theme.deep, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val head = measure.getPosition(measure.length * t)
            drawCircle(Color.White, 9.dp.toPx(), head)
            drawCircle(theme.ink, 6.dp.toPx(), head)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(String.format(java.util.Locale.US, "%.1f", 5.2f * t), "km", theme, Modifier.weight(1f))
            Stat("5:41", "/km", theme, Modifier.weight(1f))
            Stat("${(142 * t).toInt()}", "bpm", theme, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(value: String, unit: String, theme: CardTheme, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.5f)).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 24.sp), color = theme.ink)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = theme.ink.copy(alpha = 0.65f))
    }
}

@Composable
internal fun NotesArt(theme: CardTheme, active: Boolean) {
    val step = beats(active, 5, 520, 300)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.72f))
                .padding(16.dp),
        ) {
            Text("Tuesday", style = TextStyle(fontFamily = Heading, fontSize = 20.sp), color = theme.ink)
            Spacer(Modifier.height(8.dp))
            NoteLine("Slept badly. Coffee at 4 pm.", step >= 1, theme)
            NoteLine("Legs sore after squats.", step >= 2, theme)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Habit("Late caffeine", step >= 3, theme, Modifier.weight(1f))
            Habit("Stretched", step >= 4, theme, Modifier.weight(1f))
        }
        AnimatedVisibility(step >= 5, enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 2 }, exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(theme.ink).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Atom(size = 30.dp, color = AtomColor.SKY, expression = AtomExpression.CURIOUS, appear = false)
                Spacer(Modifier.width(10.dp))
                Text("Late coffee days: 22% less deep sleep.", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    }
}

@Composable
private fun NoteLine(text: String, shown: Boolean, theme: CardTheme) {
    val a = if (shown) 1f else 0f
    Text(
        text,
        Modifier.padding(vertical = 2.dp).graphicsLayer { alpha = a },
        style = MaterialTheme.typography.bodyLarge,
        color = theme.ink.copy(alpha = 0.85f),
    )
}

@Composable
private fun Habit(label: String, done: Boolean, theme: CardTheme, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(7.dp)).background(if (done) theme.ink else theme.ink.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = theme.ink)
    }
}

@Composable
private fun BodyArt(theme: CardTheme, active: Boolean) {
    val t = reveal(active, 1400, 100)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Biological age", style = MaterialTheme.typography.labelMedium, color = theme.ink.copy(alpha = 0.7f))
                Text(
                    String.format(java.util.Locale.US, "%.1f", 29f - 1.6f * t),
                    style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 56.sp),
                    color = theme.ink,
                )
                Text(
                    "1.6 years younger",
                    Modifier.clip(RoundedCornerShape(50)).background(theme.ink).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
            CycleDial(theme, t)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.5f)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("BMI", style = MaterialTheme.typography.labelMedium, color = theme.ink.copy(alpha = 0.7f))
                Spacer(Modifier.weight(1f))
                Text("21.8  Normal", style = MaterialTheme.typography.labelLarge, color = theme.ink)
            }
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val bands = 4
                val gap = 4.dp.toPx()
                val w = (size.width - gap * (bands - 1)) / bands
                val y = size.height / 2 - 3.dp.toPx()
                repeat(bands) { i ->
                    drawRoundRect(theme.ink.copy(alpha = if (i == 1) 0.7f else 0.18f), Offset(i * (w + gap), y), Size(w, 6.dp.toPx()), CornerRadius(3.dp.toPx()))
                }
                val x = (w + gap) * (1f + 0.45f * t) - gap / 2
                drawCircle(Color.White, 7.dp.toPx(), Offset(x, size.height / 2))
                drawCircle(theme.ink, 4.dp.toPx(), Offset(x, size.height / 2))
            }
        }
    }
}

/** A cycle as 28 pixel segments: period, fertile window, and today's marker sweeping round. */
@Composable
private fun CycleDial(theme: CardTheme, t: Float) {
    Box(Modifier.size(122.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val n = 28
            val r = size.minDimension / 2 - 8.dp.toPx()
            val seg = 7.dp.toPx()
            val today = (9 * t).toInt()
            for (i in 0 until n) {
                val angle = (-90f + i * 360f / n) * (PI / 180f).toFloat()
                val c = Offset(center.x + r * kotlin.math.cos(angle), center.y + r * sin(angle))
                val color = when (i) {
                    in 0..4 -> theme.ink
                    in 11..16 -> theme.deep
                    else -> theme.ink.copy(alpha = 0.16f)
                }
                drawRoundRect(color, Offset(c.x - seg / 2, c.y - seg / 2), Size(seg, seg), CornerRadius(seg * 0.2f))
                if (i == today) drawCircle(Color.White, seg * 0.36f, c)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Day", style = MaterialTheme.typography.labelSmall, color = theme.ink.copy(alpha = 0.7f))
            Text("${(9 * t).toInt().coerceAtLeast(1)}", style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 30.sp), color = theme.ink)
        }
    }
}

@Composable
internal fun StrengthArt(theme: CardTheme, active: Boolean) {
    val done = beats(active, 3, 740, 380)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) {
            Text("Back squat", Modifier.weight(1f), color = theme.ink, style = MaterialTheme.typography.titleLarge)
            Text("$done of 3 sets", color = theme.ink, style = MaterialTheme.typography.labelLarge)
        }
        repeat(3) { index ->
            val completed = index < done
            val fill by androidx.compose.animation.animateColorAsState(
                if (completed) Color.White.copy(.88f) else Color.White.copy(.32f),
                tween(280), label = "Set completed")
            Row(Modifier.fillMaxWidth().background(fill, RoundedCornerShape(15.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Set ${index + 1}", Modifier.weight(1f), color = theme.ink.copy(.78f), style = MaterialTheme.typography.labelLarge)
                Text("${40 + index * 5} kg  ×  ${10 - index * 2}", color = theme.ink,
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(16.dp))
                Canvas(Modifier.size(24.dp)) {
                    drawCircle(if (completed) theme.ink else theme.ink.copy(.12f))
                    if (completed) {
                        val tick = Path().apply {
                            moveTo(size.width * .26f, center.y)
                            lineTo(size.width * .44f, size.height * .68f)
                            lineTo(size.width * .75f, size.height * .33f)
                        }
                        drawPath(tick, Color.White, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}
