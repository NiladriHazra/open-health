package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.data.ProfileStore
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette

internal data class HomeBetaPreview(val dismissed: MutableState<Boolean>, val showPlan: Boolean)
internal val LocalHomeBetaPreview = staticCompositionLocalOf<HomeBetaPreview?> { null }

/** A watch with no steps, sleep or pulse samples can still have other readings. */
internal fun emptyBetaOverview(days: List<DayMetrics>) = days.isNotEmpty() && days.none {
    it.workouts.isNotEmpty() || it.recovery != null || it.strain != null || it.hrv != null ||
        it.restingHr != null || it.spo2 != null || it.respiratoryRate != null || it.skinTempDeltaC != null ||
        it.activeKcal != null || it.totalKcal != null || it.distanceM != null
}

/** An initial read must complete before we treat an empty cache as an empty dashboard. */
internal fun homeBetaEligible(state: UiState, emptyOverview: Boolean) =
    emptyOverview && state.profileDone && !state.watchSetup && state.phase == Phase.Ready &&
        state.lastUpdated != null && !state.syncFailed

@Composable
internal fun HomeBetaEntry(subject: String?, open: () -> Unit) {
    val preview = LocalHomeBetaPreview.current
    if (LocalTodayPreview.current != null && preview == null) return
    val context = LocalContext.current
    val store = remember(context, preview) { if (preview == null) ProfileStore(context) else null }
    val dismissed = preview?.dismissed ?: remember(store, subject) {
        mutableStateOf(store?.betaDismissed(subject) == true)
    }
    if (dismissed.value) return

    val shape = RoundedCornerShape(18.dp)
    val compact = LocalDensity.current.fontScale > 1.35f
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).cardSurface(),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "View free beta features", onClick = open)
            .heightIn(min = 56.dp).padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LauncherMark(LauncherStyle.WOVEN, Modifier.size(38.dp).shadow(3.dp, RoundedCornerShape(11.dp)))
            Text(if (compact) "Free beta" else "Free beta features",
                Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Palette.textSecondary)
        }
        IconButton(onClick = {
            store?.dismissBeta(subject)
            dismissed.value = true
        }) {
            Icon(Icons.Rounded.Close, "Dismiss beta features", Modifier.size(18.dp), tint = Palette.textSecondary)
        }
    }
}
