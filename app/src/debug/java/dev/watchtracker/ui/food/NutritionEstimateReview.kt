package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutritionEstimateReview(food: String, close: () -> Unit) {
    val details = food != "food-estimate-empty"
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        if (food == "food-estimate-calculating") EstimateTransition(.64f) else NutritionEstimate(
            if (details) UserProfile(heightCm = 175.0, weightKg = 76.0, sex = Sex.FEMALE,
                birthDate = LocalDate.now().minusYears(36)) else null,
            back = close, initialActivity = EnergyActivity.ACTIVE.takeIf { details },
            initialResult = food == "food-estimate-result",
        ) { _, _, _ -> close() }
    }
}
