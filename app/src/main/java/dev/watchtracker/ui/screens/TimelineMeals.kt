package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.food.FoodThumb
import dev.watchtracker.ui.food.MealPhotos
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

internal val LocalTimelineSample = staticCompositionLocalOf<List<FoodEntry>?> { null }

// Group for display only. Keep the individual IDs and amounts used by Nutrition.
internal fun timelineMeals(entries: List<FoodEntry>, date: LocalDate, zone: ZoneId): Map<Instant, List<List<FoodEntry>>> =
    entries.filter { it.time.atZone(zone).toLocalDate() == date }
        .groupBy { it.time.truncatedTo(ChronoUnit.MINUTES) to it.meal }
        .values.groupBy { group -> group.maxOf { it.time } }

@Composable
internal fun TimelineMeal(items: List<FoodEntry>, photos: MealPhotos?, zone: ZoneId, open: () -> Unit) {
    val meal = items.first()
    val grouped = items.size > 1
    var expanded by rememberSaveable(meal.id) { mutableStateOf(false) }
    val shape = dev.watchtracker.ui.components.CardShape
    val time = meal.time.formatCompact(zone)
    Column(Modifier.fillMaxWidth().cardSurface(shape)) {
        val title = if (grouped) meal.meal.label else meal.name
        val action = if (!grouped) "Open nutrition" else if (expanded) "Collapse meal" else "Show foods"
        Row(Modifier.fillMaxWidth().pressSquish(.98f).semantics {
            if (grouped) stateDescription = if (expanded) "Expanded" else "Collapsed"
        }.clickable(role = Role.Button, onClickLabel = action) {
            if (grouped) expanded = !expanded else open()
        }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val cover = items.firstOrNull { it.iconKey != null || it.photo != null } ?: items.maxBy { it.kcal }
            FoodThumb(cover, photos, compact = true)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                MealName(title, true)
                Text(if (grouped) "$time · ${items.size} items" else time, fontFamily = dev.watchtracker.ui.theme.Body,
                    fontSize = 12.sp, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MealEnergy(items.sumOf { it.kcal })
            Icon(when {
                !grouped -> Icons.AutoMirrored.Outlined.KeyboardArrowRight
                expanded -> Icons.Outlined.KeyboardArrowUp
                else -> Icons.Outlined.KeyboardArrowDown
            }, null, Modifier.size(18.dp), tint = Palette.textMuted)
        }
        AnimatedVisibility(grouped && expanded) {
            Column(Modifier.fillMaxWidth().padding(bottom = 5.dp)) {
                items.forEach { item ->
                    key(item.id) {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open nutrition", onClick = open)
                            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FoodThumb(item, photos, compact = true)
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.weight(1f)) { MealName(item.name, false) }
                            MealEnergy(item.kcal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MealName(name: String, header: Boolean) {
    Text(name, fontSize = if (header) 16.sp else 14.sp, fontFamily = dev.watchtracker.ui.theme.Body,
        fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
        color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun MealEnergy(kcal: Double) {
    Text("${kcal.roundToInt()} kcal", Modifier.padding(horizontal = 6.dp),
        fontFamily = dev.watchtracker.ui.theme.Body, fontSize = 13.sp, color = Palette.textSecondary, maxLines = 1)
}
