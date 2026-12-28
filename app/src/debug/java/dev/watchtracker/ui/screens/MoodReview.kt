package dev.watchtracker.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.watchtracker.data.journal.JournalDay
import dev.watchtracker.data.journal.MoodLog
import dev.watchtracker.data.journal.MoodPlacement
import java.time.LocalDate
import java.time.LocalTime

/** A separate memory-only journal for the interactive mood review. */
@Composable
internal fun MoodReview(stage: String, close: () -> Unit) {
    val seed = MoodLog(
        id = "sample",
        time = LocalTime.of(11, 12),
        level = when (stage) { "low" -> 0; "unpleasant" -> 1; "neutral" -> 2; "high" -> 4; else -> 3 },
        feelings = if (stage in listOf("selected", "causes", "tagged", "saved")) listOf("Happy", "Hopeful", "Joyful") else emptyList(),
        causes = if (stage == "tagged" || stage == "saved") listOf("Friends", "Health", "Hobbies") else emptyList(),
    )
    var data by rememberSaveable(stage) {
        mutableStateOf(if (stage == "saved") JournalDay().withMood(seed).encode() else JournalDay().encode())
    }
    var placement by rememberSaveable(stage) { mutableStateOf(MoodPlacement.DAY) }
    val first = when (stage) {
        "low", "unpleasant", "neutral", "pleasant", "high" -> 1
        "feelings", "selected" -> 2
        "causes", "tagged" -> 3
        "settings" -> 4
        else -> 0
    }
    MoodSheet(LocalDate.now(), JournalDay.decode(data), { data = it.encode() }, placement,
        { placement = it }, initialPage = first, initialLog = seed, close = close)
}
