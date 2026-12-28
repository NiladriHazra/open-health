package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.AiState
import dev.watchtracker.PreviewBuddies
import dev.watchtracker.data.calendar.BusyTime
import dev.watchtracker.data.calendar.DeviceCalendar
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.BuddyPersona
import dev.watchtracker.ui.buddies.BuddyPersonalitySetup
import dev.watchtracker.ui.theme.Palette
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** No permissions, system accounts, calendar queries, chat sends, or changes to the real profile. */
@Composable
internal fun AtomSetupReview(section: String, close: () -> Unit) {
    key(section) {
        val buddies = remember { PreviewBuddies() }
        val name = section.uppercase()
        if (name in setOf("INTRO", "EXAMPLES", "PERSONALITY", "GUARDIAN")) {
            val atom = buddies.members.first { it.id == Buddies.ATOM }
            val initial = when (name) { "INTRO" -> 0; "EXAMPLES" -> 1; else -> 2 }
            var result by remember { mutableStateOf<String?>(null) }
            if (result != null) Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Offline preview", color = Palette.textSecondary)
                Text(result.orEmpty(), color = Palette.textPrimary)
                TextButton(close) { Text("Done") }
            } else BuddyPersonalitySetup(atom.copy(personality = atom.personality.copy(
                persona = if (name == "GUARDIAN") BuddyPersona.GUARDIAN else BuddyPersona.FRIEND)),
                buddies, initial) { result = it ?: "No draft selected" }
        } else {
            val sample = remember {
                val now = Instant.parse("2026-06-15T08:38:00Z")
                CalendarSample(
                    page = if (name == "DISCONNECT") CalendarPage.MANAGE else CalendarPage.entries.firstOrNull { it.name == name },
                    calendars = if (name == "EMPTY") emptyList() else listOf(
                        DeviceCalendar("home", "Home", 0xff30a7de.toInt(), false),
                        DeviceCalendar("work", "Work", 0xffc467da.toInt(), true)),
                    selected = if (name in setOf("CONNECTED", "MANAGE", "DISCONNECT", "FREE_TIME", "DENIED")) setOf("work")
                        else emptySet(),
                    disconnect = name == "DISCONNECT",
                    busy = listOf(BusyTime(now.plusSeconds(4920), now.plusSeconds(13200)),
                        BusyTime(now.plusSeconds(22920), now.plusSeconds(26520))),
                    clock = Clock.fixed(now, ZoneOffset.UTC),
                )
            }
            var consent by remember { mutableStateOf(true) }
            CompositionLocalProvider(LocalCalendarSample provides sample) {
                AtomIntelligencePreview {
                    AtomIntelligenceSheet(AiState(configured = true, consent = consent, buddies = buddies.members, threads = buddies.threads),
                        buddies, { consent = it }, {}, close, close, preview = true)
                }
            }
        }
    }
}
