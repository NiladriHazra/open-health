package dev.watchtracker.data.journal

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/** Things the journal counts rather than ticks: caffeine in mg, water in ml, alcohol in drinks. */
enum class Intake(val label: String, val unit: String, val quick: Double, val step: Double, val goal: Double, val isLimit: Boolean) {
    CAFFEINE("Caffeine", "mg", 50.0, 10.0, 400.0, isLimit = true),
    WATER("Hydration", "ml", 250.0, 50.0, 2000.0, isLimit = false),
    ALCOHOL("Alcohol", "drinks", 1.0, 0.5, 2.0, isLimit = true),
}

/** Zero records an explicit answer. Missing data is the absence of a row. */
data class IntakeEntry(
    val id: String = UUID.randomUUID().toString(),
    val kind: Intake,
    val amount: Double,
    val time: Instant = Instant.now(),
    val drink: String = "",
)

internal object IntakeLog {
    fun put(entries: List<IntakeEntry>, entry: IntakeEntry, zone: ZoneId): List<IntakeEntry> {
        if (!entry.amount.isFinite() || entry.amount < 0) return entries
        val date = entry.time.atZone(zone).toLocalDate()
        fun sameDay(it: IntakeEntry) = it.kind == entry.kind && it.time.atZone(zone).toLocalDate() == date
        // A late zero must never erase a positive entry from a widget or another screen.
        if (entry.amount == 0.0 && entries.any { sameDay(it) && it.amount > 0 }) return entries
        return entries.filterNot { it.id == entry.id || (it.amount == 0.0 && sameDay(it)) } + entry
    }

    // A widget or Atom may have logged a drink while the confirmation was open.
    fun fillMissing(
        entries: List<IntakeEntry>, amounts: Map<Intake, Double>, date: LocalDate, zone: ZoneId, now: Instant,
    ): List<IntakeEntry> {
        val current = now.atZone(zone).toLocalDate()
        if (date > current) return entries
        val time = if (date == current) now else date.atTime(LocalTime.NOON).atZone(zone).toInstant()
        val answered = entries.asSequence().filter { it.time.atZone(zone).toLocalDate() == date }.map { it.kind }.toSet()
        return entries + amounts.mapNotNull { (kind, amount) ->
            if (kind in answered || amount !in 0.0..999999.9) null
            else IntakeEntry(kind = kind, amount = amount, time = time)
        }
    }

    fun recentDrinks(entries: List<IntakeEntry>, kind: Intake) = entries.asSequence()
        .filter { it.kind == kind && it.amount > 0 && it.drink.isNotBlank() }
        .sortedByDescending { it.time }.distinctBy { it.drink.trim().lowercase() }.take(8).toList()

    fun step(kind: Intake, current: Double, increase: Boolean): Double {
        val next = current + if (increase) kind.step else -kind.step
        return if (next <= 0 || next >= 1_000_000) current else kotlin.math.round(next * 10) / 10
    }

    fun amount(text: String, allowZero: Boolean = false): Double? = text.trim().replace(',', '.')
        .takeIf { it.matches(Regex("[0-9]{1,6}([.][0-9])?")) }
        ?.toDoubleOrNull()?.takeIf { allowZero || it > 0 }

    fun encode(list: List<IntakeEntry>): String = JSONArray().apply {
        list.forEach { entry ->
            put(JSONObject().put("id", entry.id).put("kind", entry.kind.name).put("amount", entry.amount)
                .put("time", entry.time.toEpochMilli()).put("drink", entry.drink))
        }
    }.toString()

    fun decode(text: String): List<IntakeEntry> = runCatching {
        val a = JSONArray(text)
        (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                IntakeEntry(o.getString("id"), Intake.valueOf(o.getString("kind")), o.getDouble("amount"),
                    Instant.ofEpochMilli(o.getLong("time")), o.optString("drink"))
                    .takeIf { it.amount.isFinite() && it.amount >= 0 }
            }.getOrNull()
        }
    }.getOrDefault(emptyList())
}

/** Intake entries as JSON in app-private storage, observable so every screen updates together. */
class IntakeStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val file = File(context.filesDir, "intake.json")
    private val _entries = MutableStateFlow(read())
    val entries: StateFlow<List<IntakeEntry>> = _entries

    fun forDay(date: LocalDate, kind: Intake, zone: ZoneId = ZoneId.systemDefault()): List<IntakeEntry> =
        _entries.value.filter { it.kind == kind && it.time.atZone(zone).toLocalDate() == date }.sortedBy { it.time }

    fun total(date: LocalDate, kind: Intake, zone: ZoneId = ZoneId.systemDefault()): Double = forDay(date, kind, zone).sumOf { it.amount }

    @Synchronized
    fun add(entry: IntakeEntry) = write(IntakeLog.put(_entries.value, entry, ZoneId.systemDefault()))

    @Synchronized
    internal fun logDefaults(date: LocalDate, amounts: Map<Intake, Double>) {
        val current = _entries.value
        val updated = IntakeLog.fillMissing(current, amounts, date, ZoneId.systemDefault(), Instant.now())
        if (updated.size > current.size) write(updated)
    }

    @Synchronized
    fun edit(entry: IntakeEntry) {
        if (_entries.value.any { it.id == entry.id && it.kind == entry.kind }) add(entry)
    }

    @Synchronized
    fun remove(id: String) = write(_entries.value.filter { it.id != id })

    @Synchronized
    fun clearDay(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) =
        write(_entries.value.filter { it.time.atZone(zone).toLocalDate() != date })

    private fun write(list: List<IntakeEntry>) {
        _entries.value = list
        runCatching { file.writeText(IntakeLog.encode(list)) }
        // Keep the hydration widget in step with the app.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            runCatching { dev.watchtracker.widget.HydrationWidget().updateAll(app) }
        }
    }

    private fun read(): List<IntakeEntry> = runCatching {
        IntakeLog.decode(file.readText())
    }.getOrDefault(emptyList())

    companion object {
        @Volatile private var instance: IntakeStore? = null
        fun get(context: Context): IntakeStore = instance ?: synchronized(this) { instance ?: IntakeStore(context.applicationContext).also { instance = it } }

        /** Daily water target: 33 ml per kg of body weight, or 2 L without a weight. */
        fun waterGoal(weightKg: Double?): Double = weightKg?.takeIf { it in 30.0..250.0 }?.let { (it * 33 / 50).toInt() * 50.0 } ?: 2000.0
    }
}
