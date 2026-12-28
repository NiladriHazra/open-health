package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette

internal enum class HelpPage(val title: String) {
    NEWS("What’s new"), START("Getting started"), FAQ("Frequently asked questions"), SCORES("How scores work"), CALCULATIONS("Calculations")
}

internal enum class ScoreArticle(val label: String, val image: Int, val intro: String, val method: String, val caveat: String) {
    STRAIN("Strain", R.drawable.bg_strain, "See how heart rate builds up your daily score.",
        "Open Health looks at how long your heart rate stays above your resting rate and how close it gets to your maximum. More intense minutes carry more weight. The score runs from 0 to 21.",
        "A recorded workout is optional. Heart rate from the rest of the day counts too. Large gaps between readings can leave parts of the day out."),
    RECOVERY("Recovery", R.drawable.bg_recovery, "Compare your latest night with your own history.",
        "Open Health compares resting heart rate and heart rate variability with your previous 30 days. Sleep also contributes to the score.",
        "When heart rate variability is missing, the score uses the other available signals. Open the Recovery page to check which readings contributed."),
    SLEEP("Sleep", R.drawable.bg_sleep, "Compare time asleep with your sleep goal.",
        "Your score compares recorded sleep with the amount you need. Time awake in bed doesn’t count as time asleep.",
        "Sleep is grouped by wake-up date. If a night looks incomplete, check the following day and the session times in the source app."),
    STRESS("Stress", R.drawable.bg_stress, "Read the daily average on a scale from 0 to 3.",
        "Open Health compares heart rate with your resting and maximum rates. The daily average leaves out recorded sleep and exercise periods.",
        "Movement can raise this number. It doesn’t tell you how you felt. If there are too few heart rate samples, the score stays blank.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HelpResources(
    page: HelpPage, settings: UserSettings, initial: ScoreArticle? = null,
    onSave: (UserSettings) -> Unit, close: () -> Unit,
    readings: CalculationReadings? = null,
) {
    if (page == HelpPage.CALCULATIONS) {
        CalculationSheet(settings, onSave, close, readings = readings)
        return
    }
    var article by rememberSaveable(page) { mutableStateOf(initial) }
    val selected = article
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background, contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        BackHandler(enabled = selected != null) { article = null }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected != null) GlassTextButton({ article = null }) { Text("Back") }
                Text(if (selected == null) page.title else "Resources", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close") }
            }
            val scroll = key(selected) { rememberScrollState() }
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when {
                    selected != null -> {
                        ArticleImage(selected, Modifier.fillMaxWidth().height(176.dp))
                        Text("What is ${selected.label}?", style = MaterialTheme.typography.headlineSmall)
                        Text(selected.intro, color = Palette.textSecondary)
                        HorizontalDivider(color = Palette.divider)
                        HelpBlock("How it works", selected.method)
                        HelpBlock("Reading the chart", selected.caveat)
                    }
                    page == HelpPage.NEWS -> {
                        val sample = remember { GallerySample() }
                        WidgetArtwork(sample, GalleryWidget.TODAY,
                            if (Palette.isDark) dev.watchtracker.widget.WidgetStyle.GLASS
                            else dev.watchtracker.widget.WidgetStyle.LIGHT)
                        Text("Today widget · Sample data", style = MaterialTheme.typography.labelMedium,
                            color = Palette.textSecondary)
                        HelpBlock("Preview your widgets", "In Appearance, choose a style and swipe through the previews.")
                        HelpBlock("Explore Atom’s charts", "Expand a chart or sketch to zoom, copy or share it.")
                        HelpBlock("Find an exercise", "Tap A–Z in the library to jump to a letter.")
                    }
                    page == HelpPage.START -> {
                        HelpBlock("1. Connect your watch", "In Settings, open Data sources. Choose the app that records your watch data and check its connection to Health Connect.")
                        HelpBlock("2. Choose what to share", "Open Manage health permissions and allow the readings you want to see. You can change these permissions later.")
                        HelpBlock("3. Check your first day", "Home refreshes automatically. Tap the date for earlier days or hold it to see the week.")
                        HelpBlock("4. Make Home yours", "Open Customization, then Edit home. Show the cards you care about and drag them into order.")
                    }
                    page == HelpPage.FAQ -> {
                        HelpBlock("Why is a reading missing?", "Check the source app first. If the measurement appears there, verify its Health Connect permissions and sync again.")
                        HelpBlock("Where are older days?", "Check your data loading window in Customization. Reload health data to read the available history again.")
                        HelpBlock("Where are my manual activities?", "Look under Activities on the day they started. A manual entry doesn’t change the score recorded by your watch.")
                        HelpBlock("What goes into a report?", "You choose the description, photo and app version. No logs, account details or health readings are attached automatically.")
                    }
                    else -> {
                        Text("Resources", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(ScoreArticle.entries, key = { it.name }) { entry ->
                                Column(Modifier.width(206.dp).clip(RoundedCornerShape(18.dp))
                                    .clickable(role = Role.Button) { article = entry }.padding(bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ArticleImage(entry, Modifier.fillMaxWidth().height(124.dp))
                                    Text(entry.intro, Modifier.padding(horizontal = 6.dp), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        HorizontalDivider(color = Palette.divider)
                        ScoreArticle.entries.forEach { entry ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .clickable(role = Role.Button) { article = entry }) {
                                HelpBlock(entry.label, entry.method)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ArticleImage(article: ScoreArticle, modifier: Modifier) {
    val resources = LocalContext.current.resources
    val image by produceState<ImageBitmap?>(null, article, resources) {
        value = withContext(Dispatchers.Default) {
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
            android.graphics.BitmapFactory.decodeResource(resources, article.image, options)?.apply { prepareToDraw() }?.asImageBitmap()
        }
    }
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Text(article.label, Modifier.align(Alignment.BottomStart).padding(14.dp), color = Color.White,
            style = MaterialTheme.typography.titleLarge.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = .35f), blurRadius = 14f)))
    }
}

@Composable
private fun HelpBlock(title: String, body: String) {
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}
