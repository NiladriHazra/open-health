package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import dev.watchtracker.domain.UserSettings

/** No live account, submissions, system sharing or real attachments in these previews. */
@Composable
internal fun SupportReview(route: String, close: () -> Unit) {
    if (route == "supportcalculationsother") {
        CalculationSheet(UserSettings(), {}, close, startAtResting = true)
        return
    }
    val page = when (route) {
        "supportfaq" -> HelpPage.FAQ
        "supportresources", "supportstrain" -> HelpPage.SCORES
        "supportcalculations" -> HelpPage.CALCULATIONS
        "supportstart" -> HelpPage.START
        else -> null
    }
    if (page != null) {
        HelpResources(page, UserSettings(), ScoreArticle.STRAIN.takeIf { route == "supportstrain" }, {}, close)
    } else {
        val type = when (route) {
            "supportbug" -> ReportType.BUG
            "supportfeature" -> ReportType.FEATURE
            else -> ReportType.TEMPLATE
        }
        val reviewing = route in setOf("supportreview", "supportretry", "supportselected", "supportguest", "supportplain")
        SupportReport(type, preview = true,
            initial = if (type != ReportType.TEMPLATE) "" else "One exercise appears twice when I create a template.",
            pick = route == "supportphotos", sample = route == "supportattached" || reviewing && route != "supportplain",
            review = reviewing, previewSelected = route == "supportselected", previewGuest = route == "supportguest",
            previewReceipt = route == "supportreceipt", previewRetry = route == "supportretry", close = close)
    }
}
