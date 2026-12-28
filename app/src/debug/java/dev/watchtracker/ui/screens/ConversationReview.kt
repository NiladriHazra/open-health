package dev.watchtracker.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.watchtracker.ChatMessage
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.agent.mealReviewAction
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.food.jpeg

private const val WEEK_PROMPT = "How did my week compare with last week?"
private const val INTERVIEW_PROMPT = "How can I improve my VO₂ max?"
private const val INTERVIEW_QUESTION = "For your VO₂ max goal, let’s start with the activity you already enjoy. " +
    "What does a typical week of movement look like for you?"

private fun interviewTurn() = ChatMessage(false, INTERVIEW_QUESTION,
    quickReplies = listOf("I’m just getting started", "I walk or run a few days a week", "I mix strength training and cardio"))

internal fun reviewInterviewReply(section: String?, text: String): ChatMessage? =
    if ((section == "DRAFT" || section == "INTERVIEW_START") && text == INTERVIEW_PROMPT) interviewTurn() else null

internal val conversationCases = setOf("REPLY", "EMPTY_SIDEBAR", "ATTACH", "PHOTOS", "MANY", "PDF", "SENT", "DRAFT", "FOLLOW", "RETRY", "STEPS", "ANSWER",
    "INTERVIEW_START", "INTERVIEW_TURN", "INTERVIEW_STEPS", "INTERVIEW_RETRY", "HYDRATION_CHECK", "WORKOUT_REPLY", "FOOD_REPLY",
    "CONTEXT_MENU", "CONTEXT", "CONTEXT_DRAFT", "CONTEXT_WAIT", "CONTEXT_ANSWER",
    "QUICK_START", "QUICK_WAIT", "QUICK_TRACE", "QUICK_ANSWER", "QUICK_END",
    "QUICK_MENU", "QUICK_PHOTOS", "QUICK_CAPTION", "QUICK_SENT", "ONE_PHOTO", "ONE_SENT",
    "QUICK_FEEDBACK", "QUICK_TONE", "QUICK_NOTE", "QUICK_FEEDBACK_SAVED", "QUICK_CORRECTED",
    "FEEDBACK", "FEEDBACK_REASON", "FEEDBACK_SAVED",
    "VOICE_ACTIVE", "VOICE_TRANSCRIBING", "VOICE_TEXT", "VOICE_DENIED",
    "SEARCH_REMINDER", "CHECK_INS", "QUICK_COPY", "QUICK_HISTORY",
    "HISTORY", "HISTORY_AFTER", "HISTORY_MENU", "HISTORY_EDIT", "HISTORY_DELETE")

internal val sampleHydration = dev.watchtracker.domain.buddy.Routine(
    "demo-water", java.time.LocalTime.of(14, 0), name = "Hydration check-in", task = "Ask me after lunch if I’ve had water.",
)

private const val breakfast = "What do you think of my breakfast?"
private const val onePhoto = "What can you tell me about this meal?"
private const val correctionNote = "Use plain language."

@Composable
internal fun ReviewControls(section: String?, replies: MutableList<dev.watchtracker.data.ReplyFile>, content: @Composable () -> Unit) {
    val input = when (section) {
        "QUICK_FEEDBACK", "FEEDBACK" -> CorrectionInput()
        "FEEDBACK_REASON", "FEEDBACK_SAVED" -> CorrectionInput(setOf(ReplyProblem.WRONG))
        "QUICK_TONE" -> CorrectionInput(setOf(ReplyProblem.TONE))
        "QUICK_NOTE", "QUICK_FEEDBACK_SAVED", "QUICK_CORRECTED" -> CorrectionInput(setOf(ReplyProblem.TONE), correctionNote)
        else -> null
    }
    val voice = when (section) {
        "VOICE_ACTIVE" -> VoiceIndicator(5, .72f, false)
        "VOICE_TRANSCRIBING" -> VoiceIndicator(5, 0f, true)
        else -> null
    }
    val history = when (section) {
        "HISTORY", "HISTORY_AFTER" -> HistoryPage.LIST
        "HISTORY_MENU" -> HistoryPage.MENU
        "HISTORY_DELETE" -> HistoryPage.DELETE
        "HISTORY_EDIT" -> HistoryPage.EDIT
        else -> null
    }
    val copy = androidx.compose.runtime.remember { arrayOfNulls<String>(1) }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalPreviewFiles provides replies,
        LocalReplyClipboard provides { text -> copy[0] = text; copy[0] == text },
        LocalReplyPreviewAction provides when (section) {
            "QUICK_COPY" -> ReplyPreviewAction.COPY
            "QUICK_FEEDBACK_SAVED", "FEEDBACK_SAVED" -> ReplyPreviewAction.SAVE_FEEDBACK
            "QUICK_CORRECTED" -> ReplyPreviewAction.PREPARE_CORRECTION
            else -> null
        },
        LocalHistoryPage provides history,
        dev.watchtracker.ui.buddies.LocalSidebarStart provides dev.watchtracker.ui.buddies.SidebarStart(
            search = if (section == "SEARCH_REMINDER") "Reminder" else "", checkIns = section == "CHECK_INS"),
        LocalCorrection provides input,
        LocalVoiceIndicator provides voice,
        LocalMicrophoneBlocked provides (section == "VOICE_DENIED"),
        content = content,
    )
}

internal fun conversationSample(section: String, state: dev.watchtracker.UiState): List<ChatMessage> {
    val intro = ChatMessage(false, "Hi Alex, I’m Atom. What’s your main goal right now?",
        quickReplies = listOf(INTERVIEW_PROMPT, "I’d like to sleep more consistently", "I want to build a regular exercise habit"))
    val question = ChatMessage(true, WEEK_PROMPT)
    val steps = listOf("Comparing activity", "Reviewing your sleep schedule")
    val response = ChatMessage(false, "**You took two more walks this week.**\n\nYour bedtime was also more consistent. Would you like to see the daily breakdown?",
        steps = steps, thoughtMs = 2400, quickReplies = listOf("Show my week", "Compare my sleep"))
    val running = ChatMessage(true, INTERVIEW_PROMPT)
    val context = ChatMessage(true, questionWithContext("", homeContext(state)))
    val trace = listOf("Reviewing recent activities", "Comparing weekly trends")
    val summary = INTERVIEW_QUESTION
    val plan = "**Compare your VO₂ max readings**\n\n" +
        "Open Biology and pick a month with several readings. Compare readings from the same watch. " +
        "One point is a snapshot, so look for changes across several weeks.\n\n" +
        "**Check what changed**\n\n" +
        "Find two walks or runs on the same route. Compare your pace and how hard each one felt. " +
        "A hillier route or a break halfway through can make two similar distances feel very different.\n\n" +
        "**Keep a short training log**\n\n" +
        "After each session, note the route, duration and effort. Next week you can compare the same route again.\n\n" +
        "**Plan your next week**\n\n" + summary
    return when (section) {
        "INTERVIEW_START" -> listOf(intro)
        "INTERVIEW_TURN" -> listOf(intro, running, interviewTurn())
        "INTERVIEW_STEPS" -> listOf(running, interviewTurn().copy(steps = trace, thoughtMs = 2100))
        "INTERVIEW_RETRY" -> listOf(ChatMessage(true, "My schedule varies. I fit in hikes or bike rides when I can."),
            ChatMessage(false, "Couldn’t reach Atom. Check your connection.", isError = true))
        "HYDRATION_CHECK" -> listOf(ChatMessage(true, "Remind me to drink water every day at 2 pm."),
            ChatMessage(false, "You can change the time or pause this check-in whenever you like.",
                actions = listOf("Routine: ${sampleHydration.describe()}, ${sampleHydration.task.take(60)}")))
        "WORKOUT_REPLY" -> listOf(ChatMessage(true, "Can you plan a 30-minute full body workout?"),
            ChatMessage(false, "Here’s a full body session. You can review the exercises before saving it to your templates."))
        "FOOD_REPLY" -> {
            val time = state.selectedDate.atTime(13, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
            val items = listOf(
                FoodEntry(id = "sample-chicken", time = time, meal = Meal.LUNCH, name = "Fried chicken",
                    portion = "1 piece", kcal = 312.0, protein = 29.8, carbs = 10.8, fat = 15.8),
                FoodEntry(id = "sample-coconut", time = time, meal = Meal.LUNCH, name = "Fresh coconut",
                    portion = "45 g", kcal = 159.0, protein = 1.5, carbs = 6.8, fat = 15.1),
            )
            listOf(ChatMessage(true, "I had fried chicken with fresh coconut for lunch."),
                ChatMessage(false, "I estimate about **471 kcal** for lunch. Check the portions before you log it.",
                    steps = listOf("Estimated fried chicken", "Estimated fresh coconut"), thoughtMs = 2100,
                    actions = listOf(mealReviewAction(items))))
        }
        "REPLY", "EMPTY_SIDEBAR", "QUICK_START" -> emptyList()
        "QUICK_SENT" -> listOf(ChatMessage(true, breakfast), ChatMessage(false, "", steps = listOf("Reading photos")))
        "ONE_PHOTO" -> listOf(running, ChatMessage(false, summary, steps = trace, thoughtMs = 2100,
            quickReplies = listOf("I’m just getting started", "I walk or run a few days a week", "I mix strength training and cardio")))
        "ONE_SENT" -> listOf(ChatMessage(true, onePhoto), ChatMessage(false, "I see an egg. Would you like to add it to breakfast?",
            steps = listOf("Reviewed one photo"), thoughtMs = 1800))
        "FEEDBACK", "FEEDBACK_REASON", "FEEDBACK_SAVED",
        "QUICK_HISTORY", "QUICK_COPY",
        "QUICK_MENU", "QUICK_PHOTOS", "QUICK_CAPTION", "QUICK_FEEDBACK", "QUICK_TONE", "QUICK_NOTE",
        "QUICK_FEEDBACK_SAVED", "QUICK_CORRECTED" -> listOf(running, ChatMessage(false, summary,
            steps = trace, thoughtMs = 2100))
        "QUICK_WAIT" -> listOf(running, ChatMessage(false, ""))
        "QUICK_TRACE" -> listOf(running, ChatMessage(false, "", steps = trace))
        "QUICK_ANSWER", "QUICK_END" -> listOf(running, ChatMessage(false, plan, steps = trace, thoughtMs = 2100))
        "CONTEXT_WAIT" -> listOf(context, ChatMessage(false, "", steps = listOf("Reading Home summary")))
        "CONTEXT_ANSWER" -> listOf(context, ChatMessage(false, "Your selected day shows **${homeContext(state).substringAfter('\n')}**. What would you like to look at next?",
            quickReplies = listOf("Compare with yesterday", "Show my sleep trends", "Review my activity")))

        "SENT" -> listOf(question, response, ChatMessage(true, "PDF · 2 pages\nSummarize the training plan."),
            ChatMessage(false, "**Sample plan**\n\nTwo walking days and one strength session."))
        "DRAFT" -> listOf(intro)
        "RETRY" -> listOf(question, ChatMessage(false, "Couldn’t reach Atom. Check your connection.", isError = true))
        "STEPS" -> listOf(question, ChatMessage(false, "", steps = steps))
        "ANSWER" -> listOf(question, response.copy(quickReplies = emptyList()))
        else -> listOf(question, response)
    }
}

/** The review activity can exercise a full in-flight reply without an account or network access. */
internal fun isReviewPrompt(section: String?, text: String) = section == "REPLY" && text == WEEK_PROMPT

internal suspend fun replayWeeklyPreview(state: dev.watchtracker.UiState, show: (ChatMessage) -> Unit) {
    val answer = conversationSample("ANSWER", state).last()
    val started = android.os.SystemClock.elapsedRealtime()
    for (i in 1..answer.steps.size) {
        kotlinx.coroutines.delay(2200)
        show(ChatMessage(false, "", steps = answer.steps.take(i)))
    }
    kotlinx.coroutines.delay(2400)
    val duration = android.os.SystemClock.elapsedRealtime() - started
    for (line in answer.text.split("\n\n").runningReduce { a, b -> a + "\n\n" + b }) {
        show(answer.copy(text = line, thoughtMs = duration))
        kotlinx.coroutines.delay(1450)
    }
}

/** All files live only in the isolated activity. Its send callback never uses the network. */
@Composable
internal fun ReviewComposer(section: String, account: String?, threadId: String, state: dev.watchtracker.UiState) {
    val session: CoachFileSession = androidx.lifecycle.viewmodel.compose.viewModel()
    LaunchedEffect(section, threadId) {
        val draft = session.draft(account, threadId)
        when (section) {
            "CONTEXT", "CONTEXT_DRAFT" -> {
                draft.homeSummary = homeContext(state)
                if (section == "CONTEXT_DRAFT") draft.text.value = "Summarize this day."
            }
            "DRAFT" -> draft.text.value = INTERVIEW_PROMPT
            "REPLY" -> draft.text.value = WEEK_PROMPT
            "VOICE_TEXT" -> draft.text.value = voiceDraft("", "Hi, can you help me?")
            "PHOTOS", "MANY", "ONE_PHOTO", "ONE_SENT", "QUICK_PHOTOS", "QUICK_CAPTION", "QUICK_SENT" -> {
                val count = when {
                    section == "MANY" -> 10
                    section.startsWith("ONE_") -> 1
                    section.startsWith("QUICK_") -> 2
                    else -> 3
                }
                val pages = List(count) { i ->
                    val tile = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(tile).apply {
                            drawColor(0xFFF7EEE2.toInt())
                            drawText(listOf("🍳","🥗","🥑","🍎","🍊","🍓","🍜","🥪","🍚","🥕")[i], 120f, 172f,
                                Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 140f })
                        }
                        jpeg(tile)
                    } finally { tile.recycle() }
                }
                when (section) {
                    "ONE_SENT" -> session.sent.save(threadId, 0, onePhoto, pages)
                    "QUICK_SENT" -> session.sent.save(threadId, 0, breakfast, pages)
                    else -> {
                        draft.file = CoachAttachment(if (count == 1) "Photo" else "$count photos", pages, false)
                        if (section == "QUICK_CAPTION") draft.text.value = breakfast
                    }
                }
            }
            "PDF" -> draft.file = CoachAttachment("Sample training plan.pdf", List(2) { index ->
                val page = Bitmap.createBitmap(660, 900, Bitmap.Config.ARGB_8888)
                try {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    Canvas(page).apply {
                        drawColor(android.graphics.Color.WHITE)
                        paint.color = 0xFF326CCB.toInt()
                        paint.textSize = 21f
                        drawText("OPEN HEALTH     /     SAMPLE     0${index + 1}", 52f, 76f, paint)
                        paint.color = 0xFF182335.toInt()
                        paint.textSize = 48f
                        drawText(if (index == 0) "Training days" else "Rest days", 52f, 164f, paint)
                        paint.textSize = 28f
                        val rows = if (index == 0) listOf("Monday     ·     Strength", "Wednesday     ·     Run", "Friday     ·     Strength")
                            else listOf("Tuesday     ·     Rest", "Thursday     ·     Rest", "Weekend     ·     Free")
                        rows.forEachIndexed { i, text -> drawText(text, 52f, 268f + 70f * i, paint) }
                    }
                    jpeg(page)
                } finally { page.recycle() }
            }, true)
        }
    }
}
