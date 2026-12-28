package dev.watchtracker.ui.cycle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.SamsungMerge
import dev.watchtracker.domain.cycle.DeviationMetric
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun TemperatureGuide(initiallyOpen: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(initiallyOpen) }
    val anchor = remember { BringIntoViewRequester() }
    var reveal by remember { mutableStateOf(false) }
    val metric = DeviationMetric.TEMPERATURE
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button) {
                expanded = !expanded
                reveal = expanded
            }.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(metric.icon(), null, Modifier.size(21.dp), tint = Palette.accent)
            Text("Temperature and your cycle", Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Palette.textSecondary)
        }
        AnimatedVisibility(expanded) {
            if (reveal && transition.currentState == EnterExitState.Visible) {
                LaunchedEffect(Unit) {
                    anchor.bringIntoView()
                    reveal = false
                }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.bringIntoViewRequester(anchor), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Wrist temperature may rise after ovulation and fall during a period. Patterns vary.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Text("Estimated phases cannot confirm ovulation. Never use this chart for diagnosis or birth control.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
                GuideSection("Your baseline",
                    "Automatic checks Health Connect, then Samsung Health, then OpenWatch. Choose one source in Calculations to use only its readings.")
                GuideSection("Watch readings",
                    "Samsung readings use the median from the prior 30 days. OpenWatch uses the mean of up to 30 earlier nights. Both need at least ${SamsungMerge.MIN_BASELINE_NIGHTS} earlier nights with readings.")
                GuideSection("Why the line moves",
                    "Each point averages that reading with up to two before and two after. New data can shift the last points. Missing days are skipped.")
                GuideSection("Reading the numbers",
                    "The app labels shifts under ${metric.within} °C in either direction as within baseline. Phase averages use the smoothed line. Max deviation shows the largest daily shift, up or down.")
                Text("Research", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Column {
                    StudyLink("Wrist and basal temperature", "Zhu et al. · 2021", "https://pubmed.ncbi.nlm.nih.gov/34100763/")
                    HorizontalDivider(color = Palette.divider)
                    StudyLink("Limits of cycle estimates", "Wang et al. · 2025", "https://pubmed.ncbi.nlm.nih.gov/39881571/")
                }
            }
        }
    }
}

@Composable
private fun GuideSection(title: String, explanation: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text(explanation, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}

@Composable
private fun StudyLink(title: String, reference: String, url: String) {
    val browser = LocalUriHandler.current
    var unavailable by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open study on PubMed") {
        unavailable = runCatching { browser.openUri(url) }.isFailure
    }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.accent)
            Text("$reference · PubMed", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (unavailable) Text("No browser available. PubMed ID ${url.trimEnd('/').substringAfterLast('/')}",
                style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary)
        }
        Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp), tint = Palette.accent)
    }
}
