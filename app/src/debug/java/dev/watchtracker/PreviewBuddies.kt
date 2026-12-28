package dev.watchtracker

import androidx.compose.runtime.*
import dev.watchtracker.domain.buddy.*
import dev.watchtracker.ui.buddies.BuddyActions

/** Preview state stays in memory. It cannot edit production conversations. */
internal class PreviewBuddies : BuddyActions {
    var members by mutableStateOf(Buddies.builtIns)
    var threads by mutableStateOf(members.map { BuddyThread("dm_" + it.id, listOf(it.id), pinned = it.pinned) })
    var current by mutableStateOf("dm_atom")
    val chats = mutableStateMapOf<String,List<ChatMessage>>()
    fun seedHistory(section: String) {
        if (section == "HYDRATION_CHECK") {
            members = members.map { buddy ->
                if (buddy.id == Buddies.ATOM) buddy.copy(routines = listOf(dev.watchtracker.ui.screens.sampleHydration)) else buddy
            }
            return
        }
        if (section == "SEARCH_REMINDER" || section == "CHECK_INS") {
            val titles = listOf("Exercise reminder", "Phone down reminder", "Nighttime reminder")
            val now = System.currentTimeMillis()
            members = members.mapIndexed { index, buddy ->
                val checkIn = titles.getOrNull(index)
                chats["dm_" + buddy.id] = if (checkIn != null) listOf(ChatMessage(false, checkIn))
                    else listOf(ChatMessage(true, "Review my week"))
                buddy.copy(routines = if (checkIn == null) emptyList() else listOf(
                    Routine("sample-$index", java.time.LocalTime.of(9, 0), task = checkIn)))
            }
            threads = threads.mapIndexed { index, thread -> thread.copy(updatedAt = now - (index + 1) * 3600000L) }
            return
        }
        if (!section.startsWith("HISTORY") && section != "QUICK_HISTORY") return
        val extra = conversationThread(Buddies.ATOM, "vo2").copy(title = "Improving VO₂ max")
        threads = listOf(extra) + threads.map {
            if (it.id == "dm_atom") it.copy(title = "Improving cardio status", updatedAt = extra.updatedAt - 60000) else it
        }
        chats[extra.id] = listOf(ChatMessage(true, "What affected my VO₂ max?"))
        if (section == "HISTORY_AFTER") deleteThread(extra.id)
    }

    override fun openBuddy(buddyId: String) { current = "dm_" + buddyId }
    override fun startConversation(buddyId: String) {
        val thread = conversationThread(buddyId)
        threads = listOf(thread) + threads
        current = thread.id
    }
    override fun renameConversation(id: String, title: String) {
        threads = threads.map { if (it.id == id) it.copy(title = title) else it }
    }
    override fun openThread(id: String) { current = id }
    override fun saveBuddy(buddy: Buddy) {
        members = members.filterNot { it.id == buddy.id } + buddy
        val id = "dm_" + buddy.id
        if (threads.none { it.id == id }) threads += BuddyThread(id, listOf(buddy.id))
    }
    override fun deleteBuddy(id: String) { members = members.filterNot { it.id == id }; deleteThread("dm_" + id) }
    override fun pinThread(id: String, pinned: Boolean) { threads = threads.map { if (it.id == id) it.copy(pinned=pinned) else it } }
    override fun deleteThread(id: String) {
        chats.remove(id)
        threads = threads.filterNot { it.id == id && (it.isGroup || it.isConversation) }
            .map { if (it.id == id) it.copy(title = "") else it }
        if (current == id) current = "dm_atom"
    }
    override fun createGroup(title: String, memberIds: List<String>, goal: GroupGoal) {
        val id = java.util.UUID.randomUUID().toString()
        threads += BuddyThread(id, memberIds, title, goal)
        current = id
    }
    override fun updateGroup(thread: BuddyThread) { threads = threads.map { if (it.id == thread.id) thread else it } }
    override fun goalProgress(metric: String): Double? = null
}
