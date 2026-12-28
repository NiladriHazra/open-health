package dev.watchtracker.data.agent

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.watchtracker.R
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.GoalStore
import dev.watchtracker.data.JournalStore
import dev.watchtracker.data.ProfileStore
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.StoredMessage
import dev.watchtracker.data.buddy.BuddyStore
import dev.watchtracker.data.buddy.ThreadMessage
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.domain.AtomMemory
import dev.watchtracker.domain.CoachContext
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.domain.buddy.Cadence
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Runs buddies on their own, from the background worker: each buddy's due routines ("every
 * morning at 9, review my sleep") and each group's daily or weekly check-in on its goal. Results
 * land in the buddy's or group's thread and as a notification that opens it. Needs AI consent
 * and a configured key; does nothing otherwise.
 */
object RoutineRunner {
    const val EXTRA_THREAD = "dev.watchtracker.THREAD"
    private const val CHANNEL = "buddies"
    private const val PREFS = "buddy_runner"

    /** Group check-ins go out from this time of day. */
    private val CHECK_IN_AT: LocalTime = LocalTime.of(9, 30)

    suspend fun run(context: Context, days: List<DayMetrics>, zone: ZoneId = ZoneId.systemDefault()) {
        val settingsStore = SettingsStore(context)
        if (!settingsStore.aiConsent) return
        val ai = AiGatewayClient.forApp(context)
        if (!ai.isConfigured) return
        val store = BuddyStore.get(context)
        val generation = store.historyGeneration
        val host = BackgroundHost(context, ai, days, settingsStore)
        val harness = AgentHarness(ai, AtomTools(host, zone), store, context = {
            CoachContext.SYSTEM_PROMPT + "\n\nUSER DATA:\n" +
                CoachContext.brief(days, LocalDate.now(zone), settingsStore.settings(), host.journal(), zone, GoalStore(context).load()) +
                AtomMemory.brief(host.memories.load(), emptyList(), days) +
                "\n\nYOU'RE WRITING ON YOUR OWN, NOT REPLYING. Open the conversation with the user yourself: short, specific, one useful thing, at most one question. Use tools only if the task needs data you don't have."
        })
        val now = LocalDateTime.now(zone)

        // Buddies' own routines.
        for (b in store.buddies.value) {
            val due = b.routines.firstOrNull { it.isDue(now) } ?: continue
            store.saveBuddy(b.copy(routines = b.routines.map { if (it.id == due.id) it.copy(lastRun = now.toLocalDate()) else it }))
            val thread = store.directThread(b.id)
            val history = store.messages(thread.id).takeLast(12).map { AgentHarness.Turn(if (it.message.fromUser) null else b.id, it.message.text) }
            val actions = mutableListOf<String>()
            val text = runCatching {
                harness.reply(b, history + AgentHarness.Turn(null, "(Routine, ${due.describe()}) ${due.task}")) { e -> if (e is AgentHarness.Event.Action) actions += e.text }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
            if (!store.append(thread.id, ThreadMessage(b.id, StoredMessage(false, text, actions = actions)), generation)) continue
            notify(context, thread.id, b.name, text)
        }

        // Groups checking in on their goal.
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        for ((thread, messages) in store.threads.value) {
            val goal = thread.goal ?: continue
            if (goal.cadence == Cadence.NONE || now.toLocalTime().isBefore(CHECK_IN_AT) || now.toLocalTime().isAfter(CHECK_IN_AT.plusHours(3))) continue
            val last = prefs.getString(thread.id, null)?.let(LocalDate::parse)
            val today = now.toLocalDate()
            val due = when (goal.cadence) {
                Cadence.DAILY -> last != today
                Cadence.WEEKLY -> last == null || !last.plusDays(7).isAfter(today)
                Cadence.NONE -> false
            }
            if (!due) continue
            prefs.edit().putString(thread.id, today.toString()).apply()
            val members = thread.buddyIds.mapNotNull { store.buddy(it) }.ifEmpty { continue }
            val transcript = messages.filterNot { it.note }.takeLast(16).map { AgentHarness.Turn(if (it.message.fromUser) null else it.author, it.message.text) } +
                AgentHarness.Turn(null, "(${goal.cadence.label} check-in) How are we doing on the goal since last time? Use the numbers, say what's working, and give today's one step.")
            var first: Pair<String, String>? = null
            runCatching {
                harness.groupTurn(goal, members, transcript, onEvent = {}) { b, text ->
                    val stored = store.append(thread.id, ThreadMessage(b.id, StoredMessage(false, text)), generation)
                    if (stored && first == null) first = b.name to text
                }
            }
            if (generation == store.historyGeneration) first?.let { (name, text) -> notify(context, thread.id, "${thread.title.ifBlank { "Group" }} · $name", text) }
        }
    }

    private fun notify(context: Context, threadId: String, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Buddies", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Messages your buddies send on their own" },
            )
        }
        val open = Intent(context, dev.watchtracker.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(dev.watchtracker.notify.AlertNotifier.EXTRA_OPEN, "ATOM")
            .putExtra(EXTRA_THREAD, threadId)
        val pending = PendingIntent.getActivity(context, threadId.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val plain = text.replace("**", "").replace(Regex("\\s+"), " ").trim()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_widget_mark)
            .setContentTitle(title)
            .setContentText(plain.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(plain.take(600)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(threadId.hashCode(), n) }
    }
}

/** The tools' view of the app when no screen is open: the same stores the app uses. */
private class BackgroundHost(
    override val context: Context,
    ai: AiGatewayClient,
    private val days: List<DayMetrics>,
    private val settingsStore: SettingsStore,
) : AtomHost {
    private val journalStore = JournalStore(context)
    private val profileStore = ProfileStore(context)
    override val foodAi = FoodAi(ai)
    override fun days() = days
    override fun journal(): List<JournalEntry> = journalStore.load()
    override fun saveJournal(entry: JournalEntry) = journalStore.save(journal().filter { it.date != entry.date } + entry)
    override fun settings(): UserSettings = settingsStore.settings()
    override fun updateSettings(settings: UserSettings) = settingsStore.save(settings)
    override fun profile(): UserProfile? = profileStore.load()
    override fun saveProfile(profile: UserProfile) = profileStore.save(profile)
    override fun open(screen: String) = Unit
}
