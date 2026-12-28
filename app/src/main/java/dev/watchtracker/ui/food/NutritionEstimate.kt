package dev.watchtracker.ui.food

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

internal enum class EnergyActivity(val label: String) {
    INACTIVE("Inactive"), LOW("Low active"), ACTIVE("Active"), VERY_ACTIVE("Very active")
}

// Health Canada DRI, adults 19 and older. Age in completed years, height in cm, weight in kg.
// https://www.canada.ca/en/health-canada/services/food-nutrition/healthy-eating/dietary-reference-intakes/tables/equations-estimate-energy-requirement.html
internal fun adultEnergyEstimate(
    age: Int?, cm: Double?, kg: Double?, sex: Sex?, activity: EnergyActivity?, eligible: Boolean,
): Int? {
    if (!eligible || activity == null || age == null || age !in 19..120 ||
        cm == null || cm !in 50.0..260.0 || kg == null || kg !in 20.0..400.0) return null
    val daily = when (sex) {
        Sex.MALE -> when (activity) {
            EnergyActivity.INACTIVE -> 753.07 + 6.50 * cm + 14.10 * kg
            EnergyActivity.LOW -> 581.47 + 8.30 * cm + 14.94 * kg
            EnergyActivity.ACTIVE -> 1004.82 + 6.52 * cm + 15.91 * kg
            EnergyActivity.VERY_ACTIVE -> -517.88 + 15.61 * cm + 19.11 * kg
        } - 10.83 * age
        Sex.FEMALE -> when (activity) {
            EnergyActivity.INACTIVE -> 584.90 + 5.72 * cm + 11.71 * kg
            EnergyActivity.LOW -> 575.77 + 6.60 * cm + 12.14 * kg
            EnergyActivity.ACTIVE -> 710.25 + 6.54 * cm + 12.34 * kg
            EnergyActivity.VERY_ACTIVE -> 511.83 + 9.07 * cm + 12.56 * kg
        } - 7.01 * age
        else -> return null
    }
    return daily.roundToInt().takeIf { it > 0 }
}

@Composable
internal fun NutritionEstimate(
    profile: UserProfile?, back: () -> Unit, initialActivity: EnergyActivity? = null,
    initialResult: Boolean = false, save: (Map<Macro, Int>, Int, String?) -> Unit,
) {
    val today = LocalDate.now()
    var height by rememberSaveable { mutableStateOf(profile?.heightCm?.toString().orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(profile?.weightKg?.toString().orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(profile?.sex?.takeIf { it == Sex.MALE || it == Sex.FEMALE }) }
    var birthday by rememberSaveable { mutableStateOf(profile?.birthDate?.toEpochDay()) }
    var activity by rememberSaveable { mutableStateOf(initialActivity) }
    var eligible by rememberSaveable { mutableStateOf(initialResult) }
    var result by rememberSaveable { mutableStateOf(initialResult) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val date = birthday?.let { LocalDate.ofEpochDay(it) }
    val age = date?.let { Period.between(it, today).years }
    val cm = height.replace(',', '.').toDoubleOrNull()
    val kg = weight.replace(',', '.').toDoubleOrNull()
    val estimate = adultEnergyEstimate(age, cm, kg, sex, activity, eligible)
    val review = result && estimate != null
    val previous: () -> Unit = {
        when {
            editing -> editing = false
            result -> result = false
            else -> back()
        }
    }
    BackHandler(onBack = previous)
    if (editing && estimate != null) {
        GoalEditor(Macro.entries.associateWith { 0 }, estimate, null, onBack = previous, save = save)
        return
    }
    // Reuse the input-ring reveal. The local estimate is synchronous, so no artificial loading timer.
    val still = rememberReduceMotion()
    val reveal = remember(review) { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    if (review && !still && reveal.value < 1f) {
        LaunchedEffect(reveal) { reveal.animateTo(1f, tween(340)) }
        EstimateTransition(reveal.value)
        return
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GlassIconButton(previous, Modifier.align(Alignment.CenterStart).padding(start = 14.dp)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
            }
            Text("Nutrition goal", Modifier.padding(horizontal = 50.dp), color = Palette.textPrimary,
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (review && estimate != null) {
                EstimateInputs(1f)
                Text("Estimated daily energy", color = Palette.textSecondary, style = MaterialTheme.typography.titleMedium)
                Text("${kcalText(estimate.toDouble())} kcal", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = Palette.textPrimary, style = HeadingNumber.copy(fontSize = 38.sp), textAlign = TextAlign.Center)
                Text("Health Canada · Adult DRI estimate", color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                TextButton({ result = false }) { Text("Review measurements", color = Palette.accent) }
            } else {
                Text("Confirm your details", style = MaterialTheme.typography.headlineSmall,
                    color = Palette.textPrimary, textAlign = TextAlign.Center)
                Text("Edits apply only to this estimate.", style = MaterialTheme.typography.bodyMedium,
                    color = Palette.textSecondary, textAlign = TextAlign.Center)
                Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp)) {
                    Measurement("Height", height, "cm", cm != null && cm in 50.0..260.0) { height = it }
                    HorizontalDivider(color = Palette.divider)
                    Measurement("Weight", weight, "kg", kg != null && kg in 20.0..400.0) { weight = it }
                    HorizontalDivider(color = Palette.divider)
                    EstimateChoice("Sex", sex?.label, listOf(Sex.FEMALE, Sex.MALE), { it.label }) { sex = it }
                    HorizontalDivider(color = Palette.divider)
                    EstimateRow("Birthday", date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                        dev.watchtracker.ui.components.datePickerAction(date ?: today.minusYears(19), maximum = today) {
                            birthday = it.toEpochDay()
                        })
                    HorizontalDivider(color = Palette.divider)
                    EstimateChoice("Activity", activity?.label, EnergyActivity.entries, { it.label }) { activity = it }
                }
                if (age != null && age !in 19..120) Text("Use a manual goal for this age.",
                    color = Palette.critical, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(eligible, role = Role.Checkbox) { eligible = it },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(eligible, null, Modifier.padding(12.dp))
                    Text("I’m 19 or older and not pregnant or breastfeeding.", Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
            }
        }
        PrimaryButton(if (review) "Use estimate" else "Calculate estimate",
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp), enabled = estimate != null) {
            if (review) editing = true else result = true
        }
    }
}

@Composable
internal fun EstimateTransition(progress: Float) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().heightIn(min = 362.dp).verticalScroll(rememberScrollState())
        .padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        EstimateInputs(progress)
        Text("Estimating daily energy", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary,
            textAlign = TextAlign.Center)
        Text("Using your measurements and activity level.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EstimateInputs(progress: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val track = Palette.track
        listOf(Icons.Outlined.Straighten, Icons.Outlined.MonitorWeight, Icons.Filled.DirectionsRun)
            .forEachIndexed { i, icon ->
                val central = i == 1
                val ink = if (central) FatInk else Palette.textSecondary
                Box(Modifier.size(if (central) 58.dp else 46.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                        val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(track, style = stroke)
                        drawArc(ink, -90f, 360f * (progress * 1.4f - i * .2f).coerceIn(0f, 1f),
                            false, style = stroke)
                    }
                    Icon(icon, null, tint = ink, modifier = Modifier.size(if (central) 25.dp else 20.dp))
                }
            }
    }
}

@Composable
private fun Measurement(title: String, value: String, unit: String, valid: Boolean, change: (String) -> Unit) {
    TextField(value, { input ->
        if (input.length <= 7 && input.all { it in '0'..'9' || it == ',' || it == '.' }) change(input)
    }, Modifier.fillMaxWidth(), label = { Text(title) }, suffix = { Text(unit) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = value.isNotEmpty() && !valid, container = Palette.surface)
}

@Composable
private fun EstimateRow(label: String, value: String?, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(role = Role.Button, onClick = click),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
        Text(value ?: "Select", Modifier.weight(1.5f, fill = false), textAlign = TextAlign.End, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        Chevron()
    }
}

@Composable
private fun <T> EstimateChoice(label: String, value: String?, choices: List<T>, name: (T) -> String, set: (T) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        EstimateRow(label, value) { menu = true }
        GlassMenu(menu, { menu = false }) {
            choices.forEach { choice ->
                GlassMenuItem(name(choice), { set(choice); menu = false })
            }
        }
    }
}
