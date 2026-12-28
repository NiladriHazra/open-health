package dev.watchtracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.LoadingRow
import dev.watchtracker.ui.components.SkeletonParagraph
import dev.watchtracker.ui.components.SkeletonRows
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.food.PrimaryButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

/** Every loader on one page. The first button switches between idle and busy. */
@Composable
internal fun LoadersReview() {
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1500); busy = !busy } }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BigButton(if (busy) "Saving…" else "Save changes", {}, enabled = !busy)
        PrimaryButton("Checking…", enabled = false) {}
        GlassTextButton({}) { StatusText("Loading history…") }
        StatusText("Refreshing readings…", color = Palette.textSecondary)
        LoadingRow("Searching foods…")
        Text("Atom", color = Palette.textPrimary)
        ThinkingDots()
        ThinkingDots(label = "Atom is reading your week")
        SkeletonParagraph(3)
        SkeletonRows(3, "Loading lifts")
    }
}
