package dev.watchtracker.data.journal

import android.content.Context
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.JournalInsights
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

internal data class CustomTag(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val symbol: String = "🙂",
    val night: Boolean = false,
    val pinned: Boolean = false,
    val enabled: Boolean = true,
    val default: Boolean? = null,
)

internal data class MoodLog(
    val id: String = UUID.randomUUID().toString(),
    val time: LocalTime = LocalTime.now(),
    val level: Int = 2,
    val feelings: List<String> = emptyList(),
    val causes: List<String> = emptyList(),
)

internal data class JournalDay(
    val moods: List<MoodLog> = emptyList(),
    val answers: Map<String, Boolean> = emptyMap(),
) {
    val latest get() = moods.maxByOrNull { it.time }
    val empty get() = moods.isEmpty() && answers.isEmpty()

    fun answer(id: String, value: Boolean?) = copy(answers = if (value == null) answers - id else answers + (id to value))
    // A new or edited entry wins an exact time tie, including two manual time-picker entries.
    fun withMood(log: MoodLog) = copy(moods = (listOf(log) + moods.filterNot { it.id == log.id }).sortedByDescending { it.time })
    fun withoutMood(id: String) = copy(moods = moods.filterNot { it.id == id })

    fun encode() = JSONObject().put("answers", JSONObject(answers)).put("moods", JSONArray().apply {
        moods.forEach { log ->
            put(JSONObject().put("id", log.id).put("time", log.time.toString()).put("level", log.level)
                .put("feelings", JSONArray(log.feelings)).put("causes", JSONArray(log.causes)))
        }
    }).toString()

    companion object {
        fun decode(text: String): JournalDay {
            val json = JSONObject(text)
            val records = json.optJSONArray("moods") ?: JSONArray()
            val answers = json.optJSONObject("answers") ?: JSONObject()
            fun JSONObject.words(key: String): List<String> {
                val list = optJSONArray(key) ?: return emptyList()
                return (0 until list.length()).map { list.getString(it) }
            }
            return JournalDay((0 until records.length()).mapNotNull { i ->
                runCatching {
                    val m = records.getJSONObject(i)
                    MoodLog(m.getString("id"), LocalTime.parse(m.getString("time")), m.getInt("level").coerceIn(0, 4),
                        m.words("feelings"), m.words("causes"))
                }.getOrNull()
            }, answers.keys().asSequence().associateWith { answers.getBoolean(it) })
        }
    }
}

internal enum class MoodPlacement(val label: String) {
    DAY("Daytime"), NIGHT("Nighttime"), PIN("Pinned");

    companion object {
        fun fromStored(value: String?) = entries.firstOrNull { it.name == value } ?: DAY
    }
}

internal data class JournalDetails(
    val tags: List<CustomTag> = emptyList(),
    val days: Map<LocalDate, JournalDay> = emptyMap(),
    val nightOverrides: Set<String> = emptySet(),
    val moodEnabled: Boolean = true,
    val moodPlacement: MoodPlacement = MoodPlacement.DAY,
) {
    fun night(habit: Behavior) = habit.night != (habit.name in nightOverrides)
    /** Moving a tag changes its section, never its responses or calendar date. */
    fun place(habit: Behavior, night: Boolean) = copy(nightOverrides =
        if (habit.night == night) nightOverrides - habit.name else nightOverrides + habit.name)
    fun day(date: LocalDate) = days[date] ?: JournalDay()
    fun update(date: LocalDate, day: JournalDay) = copy(days = if (day.empty) days - date else days + (date to day))
    fun update(tag: CustomTag) = copy(tags = if (tags.any { it.id == tag.id }) tags.map { if (it.id == tag.id) tag else it } else tags + tag)
    fun remove(id: String) = copy(tags = tags.filterNot { it.id == id },
        days = days.mapValues { it.value.answer(id, null) }.filterValues { !it.empty })

    /** Compare only explicitly logged days, using the same sample threshold as the built-in habits. */
    fun comparisons(scores: Map<LocalDate, Double>): List<Pair<String, Double>> {
        fun difference(answer: (JournalDay) -> Boolean?): Double? {
            val groups = days.mapNotNull { (date, day) ->
                val score = scores[date] ?: return@mapNotNull null
                answer(day)?.let { it to score }
            }.groupBy({ it.first }, { it.second })
            val yes = groups[true].orEmpty()
            val no = groups[false].orEmpty()
            if (minOf(yes.size, no.size) < JournalInsights.MIN_DAYS_EACH) return null
            return yes.average() - no.average()
        }
        return buildList {
            difference { day -> day.latest?.level?.takeUnless { it == 2 }?.let { it > 2 } }
                ?.let { add("Pleasant vs. unpleasant mood" to it) }
            tags.forEach { tag -> difference { it.answers[tag.id] }?.let { add(tag.name to it) } }
        }
    }
}

/** Keep private, local extensions separate from the built-in answers that Atom can read and update. */
internal class JournalDetailStore(context: Context) {
    private val prefs = context.getSharedPreferences("journal", Context.MODE_PRIVATE)
    private val prefix = "detail_day_"
    fun energy(subject: String?): EnergyJournal =
        EnergyJournal.decode(prefs.getStringSet(energyJournalKey(subject), null).orEmpty())

    fun saveEnergy(subject: String?, journal: EnergyJournal) {
        val key = energyJournalKey(subject)
        val edit = prefs.edit()
        if (journal.entries.isEmpty()) edit.remove(key) else edit.putStringSet(key, journal.encode())
        edit.apply()
    }

    fun nightOverrides(): Set<String> = prefs.getStringSet("night_overrides", null).orEmpty()

    fun load(): JournalDetails {
        val tags = prefs.getStringSet("custom_tags", null).orEmpty().mapNotNull {
            runCatching {
                val t = JSONObject(it)
                CustomTag(t.getString("id"), t.getString("name"), t.getString("symbol"), t.optBoolean("night"),
                    t.optBoolean("pinned"), t.optBoolean("enabled", true), t.optString("default").toBooleanStrictOrNull())
            }.getOrNull()
        }.sortedBy { it.name.lowercase() }
        val days = prefs.all.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix) || value !is String) return@mapNotNull null
            runCatching { LocalDate.parse(key.removePrefix(prefix)) to JournalDay.decode(value) }.getOrNull()
        }.toMap()
        return JournalDetails(tags, days, nightOverrides(),
            prefs.getBoolean("mood_enabled", true), MoodPlacement.fromStored(prefs.getString("mood_placement", null)))
    }

    fun save(old: JournalDetails, next: JournalDetails) {
        val editor = prefs.edit()
        if (old.tags != next.tags) editor.putStringSet("custom_tags", next.tags.map {
            JSONObject().put("id", it.id).put("name", it.name).put("symbol", it.symbol)
                .put("night", it.night).put("pinned", it.pinned).put("enabled", it.enabled)
                .put("default", it.default?.toString()).toString()
        }.toSet())
        if (old.nightOverrides != next.nightOverrides) editor.putStringSet("night_overrides", next.nightOverrides)
        if (old.moodEnabled != next.moodEnabled) editor.putBoolean("mood_enabled", next.moodEnabled)
        if (old.moodPlacement != next.moodPlacement) editor.putString("mood_placement", next.moodPlacement.name)
        if (old.days !== next.days) {
            (old.days.keys - next.days.keys).forEach { editor.remove(prefix + it) }
            next.days.forEach { (date, day) -> if (old.days[date] != day) editor.putString(prefix + date, day.encode()) }
        }
        editor.apply()
    }
}
