package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.ui.buddies.BuddyAvatar
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.watchtracker.UiState
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun Modifier.buddySky(tint: Color, dark: Boolean, empty: Boolean) = drawWithCache {
    val soft = lerp(tint, if (tint.blue > tint.green) Color(0xfff3b4da) else Color(0xffa2d8fa), .54f)
    val h = if (empty) size.height else size.height * .24f
    val opacity = if (dark) .26f else .52f
    val left = Brush.radialGradient(listOf(tint.copy(opacity), Color.Transparent), Offset(size.width*.04f,h*.40f),size.maxDimension*(if (empty) .68f else .25f))
    val right = Brush.radialGradient(listOf(soft.copy(opacity*.86f),Color.Transparent), Offset(size.width,h*.35f),size.maxDimension*(if (empty) .65f else .28f))
    onDrawBehind { drawRect(left); drawRect(right) }
}

@Composable
internal fun BuddyWelcome(name:String, firstName:String, buddy: Buddy?, onDetails: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top=10.dp).clickable(role=Role.Button,onClickLabel="Buddy details",onClick=onDetails),
        horizontalAlignment=Alignment.CenterHorizontally) {
        key(buddy?.id) { BuddyAvatar(buddy, 100.dp) }
        Spacer(Modifier.height(14.dp))
        Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d"))+"   ·   "+name,
            color=Palette.textPrimary.copy(.7f),fontSize=15.sp,fontFamily=Body)
        Spacer(Modifier.height(8.dp))
        val greeting = when (buddy?.id) {
            "sleep" -> "How did you sleep?"
            "fitness" -> "Ready to move?"
            "diet" -> "What’s on your menu?"
            "mind" -> "What’s on your mind?"
            "heart" -> "How are you feeling?"
            else -> if (firstName.isBlank() || firstName == "Sample") "How are you feeling?" else "How are you feeling, $firstName?"
        }
        Text(greeting,
            fontSize=24.sp,lineHeight=30.sp,fontFamily=Heading,color=Palette.textPrimary,textAlign=TextAlign.Center)
    }
}

@Composable
internal fun BuddyStarters(state: UiState?, buddy: Buddy?, tint: Color, previous: String?, offerToday: Boolean, pick: (String) -> Unit) {
    val link = if (buddy?.id == dev.watchtracker.domain.buddy.Buddies.ATOM) rememberCalendarLink(isAtomPreview()) else null
    val calendar = Triple("Find free time", "Plan around your calendar", "")
    var times by remember(link) { mutableStateOf(false) }
    if (times && link != null) AtomCalendarSheet(link, CalendarPage.FREE_TIME, { times = false }, draft = pick)
    val options = remember(state?.selectedDate, state?.days, state?.goals, state?.syncFailed, state?.refreshing,
        buddy, previous, link?.selected, link?.allowed, offerToday) {
        val base = buddySuggestions(state, buddy, previous, offerToday = offerToday)
        if (link != null && link.allowed && link.selected.isNotEmpty()) base.take(1) + calendar + base.drop(1) else base
    }
    LazyRow(Modifier.fillMaxWidth().padding(bottom=9.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=6.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        itemsIndexed(options) { _, (label,note,draft) ->
            val shape=RoundedCornerShape(16.dp)
            Row(Modifier.width(262.dp).pressSquish().cardSurface(shape).clickable(role = Role.Button,
                    onClickLabel = if (draft.isEmpty()) "Find free time" else "Use as draft") {
                    if (draft.isEmpty()) times = true else pick(draft)
                }.padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(tint.copy(.18f),RoundedCornerShape(11.dp)),contentAlignment=Alignment.Center) {
                    Icon(when {
                        label.contains("morning", true) -> Icons.Outlined.WbSunny
                        label.contains("sleep", true) || label.contains("night", true) -> Icons.Outlined.Bedtime
                        label.contains("training", true) || label.contains("workout", true) || label.contains("session", true) -> Icons.Outlined.FitnessCenter
                        label.contains("meal", true) || label.contains("food", true) -> Icons.Outlined.Restaurant
                        label.contains("recovery", true) || label.contains("heart", true) -> Icons.Outlined.MonitorHeart
                        label.contains("step", true) || label.contains("walk", true) -> Icons.Outlined.DirectionsWalk
                        else -> Icons.Outlined.CalendarMonth
                    },
                        null,tint=if (Palette.isDark) tint else lerp(tint,Color.Black,.36f))
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(label,fontFamily=Heading,fontSize=15.sp,color=Palette.textPrimary,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(note,fontSize=13.sp,color=Palette.textPrimary.copy(.72f),maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
