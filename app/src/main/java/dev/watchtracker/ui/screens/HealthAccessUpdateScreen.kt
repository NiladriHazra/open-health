package dev.watchtracker.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

/** The system picker receives just these new reads. Back and skip preserve existing access. */
@Composable
internal fun HealthAccessUpdateScreen(readings: Collection<String>, review: () -> Unit, skip: () -> Unit) {
    BackHandler(onBack = skip)
    var failed by remember { mutableStateOf(false) }
    val edge = Palette.ink.copy(alpha = if (Palette.isDark) .065f else .035f)
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(width = 12.dp.toPx())
            val wash = Brush.verticalGradient(listOf(edge, Color.Transparent))
            drawOval(wash, Offset(-size.width * 1.55f, size.height * .08f),
                Size(size.width * 3.3f, size.height * 1.5f), style = stroke)
            drawOval(wash, Offset(-size.width * .2f, size.height * .65f),
                Size(size.width * 3.2f, size.height * 1.3f), style = stroke)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 32.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).widthIn(max = 420.dp).verticalScroll(rememberScrollState())
                .padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.size(72.dp))
                Text("New health readings", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, color = Palette.textPrimary)
                Spacer(Modifier.height(10.dp))
                Text("Choose what to share from Health Connect.",
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = Palette.textSecondary)
                Text(readings.joinToString(" · "), Modifier.padding(top = 12.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (failed) Text("You can review access later in Health Connect.",
                    Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
            }
            BigButton("Review access", { failed = runCatching(review).isFailure }, Modifier.widthIn(max = 460.dp))
            TextButton(onClick = skip) { Text("Not now", color = Palette.textSecondary) }
        }
    }
}
