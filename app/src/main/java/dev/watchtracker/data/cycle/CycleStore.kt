package dev.watchtracker.data.cycle

import android.content.Context
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.domain.cycle.Contraceptive
import dev.watchtracker.domain.cycle.CycleEntry
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Mood
import dev.watchtracker.domain.cycle.PeriodSpan
import dev.watchtracker.domain.cycle.Symptom
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Periods, flow, symptoms and mood the user logs by hand, as a JSON file in app-private storage.
 * Never leaves the phone and is never written to Health Connect.
 */
class CycleStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "cycle_log.json")

    @Synchronized
    fun load(): CycleLog = if (!file.exists()) CycleLog() else CycleLogCodec.decode(file.readText())

    @Synchronized
    fun save(log: CycleLog) = file.writeText(CycleLogCodec.encode(log))

    /** Starts a period on [date], or does nothing when one already covers that day. */
    fun startPeriod(date: LocalDate, today: LocalDate = LocalDate.now()): CycleLog = update { CycleLogCodec.startPeriod(it, date, today) }

    /** Only ends a manually logged period that covers [date]. */
    fun endPeriod(date: LocalDate): CycleLog = update { CycleLogCodec.endPeriod(it, date) }

    fun configure(setup: CycleSetup, dates: Set<LocalDate>) = update { CycleLogCodec.configure(it, setup, dates, LocalDate.now()) }

    fun saveMethods(methods: List<Contraceptive>) = update { it.copy(methods = methods) }

    fun deletePeriod(start: LocalDate): CycleLog = update { log -> log.copy(periods = log.periods.filterNot { it.start == start }) }

    /** Saves one day's log; an empty one removes the day. */
    fun logDay(day: DayLog): CycleLog = update { log ->
        log.copy(days = if (day.isEmpty) log.days - day.date else log.days + (day.date to day))
    }

    @Synchronized
    private fun update(change: (CycleLog) -> CycleLog): CycleLog = change(load()).also(::save)

    fun clear() {
        file.delete()
    }
}

/** JSON form of [CycleLog] plus the pure edits behind [CycleStore]. */
internal object CycleLogCodec {
    fun encode(log: CycleLog): String = JSONObject()
        .put("v", 2)
        .put("setup", log.setup?.let {
            JSONObject().put("cycle", it.cycleDays).put("period", it.periodDays).put("contraception", it.usesContraception)
        })
        .put("methods", JSONArray().apply {
            log.methods.forEach { put(JSONObject().put("name", it.method).put("start", it.start?.toString()).put("end", it.end?.toString())) }
        })
        .put(
            "periods",
            JSONArray().apply {
                log.periods.sortedBy { it.start }.forEach { p ->
                    put(JSONObject().put("start", p.start.toString()).put("end", p.end?.toString() ?: JSONObject.NULL))
                }
            },
        )
        .put(
            "days",
            JSONArray().apply {
                log.days.values.sortedBy { it.date }.forEach { d ->
                    put(
                        JSONObject()
                            .put("date", d.date.toString())
                            .put("flow", d.flow?.name ?: JSONObject.NULL)
                            .put("symptoms", JSONArray(d.symptoms.map { it.name }))
                            .put("mood", d.mood?.name ?: JSONObject.NULL)
                            .put("note", d.note)
                            .put("entries", JSONArray().apply {
                                d.entries.forEach { entry ->
                                    put(JSONObject().put("time", entry.time?.toString()).put("flow", entry.flow?.name)
                                        .put("symptoms", JSONArray(entry.symptoms.map { it.name })))
                                }
                            }),
                    )
                }
            },
        )
        .toString()

    fun decode(json: String): CycleLog = runCatching {
        val o = JSONObject(json)
        val periods = o.optJSONArray("periods") ?: JSONArray()
        val days = o.optJSONArray("days") ?: JSONArray()
        val methods = o.optJSONArray("methods") ?: JSONArray()
        CycleLog(
            setup = o.optJSONObject("setup")?.let {
                CycleSetup(it.optInt("cycle").takeIf { days -> days in CycleMath.PLAUSIBLE_CYCLE },
                    it.optInt("period").takeIf { days -> days in 1..12 }, it.optBoolean("contraception"))
            },
            methods = (0 until methods.length()).mapNotNull { i ->
                val m = methods.optJSONObject(i) ?: return@mapNotNull null
                Contraceptive(m.optString("name"), date(m.optString("start")), date(m.optString("end"))).takeIf { it.method.isNotBlank() }
            },
            periods = (0 until periods.length()).mapNotNull { i ->
                val p = periods.getJSONObject(i)
                val start = date(p.optString("start")) ?: return@mapNotNull null
                PeriodSpan(start, if (p.isNull("end")) null else date(p.optString("end")))
            },
            days = (0 until days.length()).mapNotNull { i ->
                val d = days.getJSONObject(i)
                val date = date(d.optString("date")) ?: return@mapNotNull null
                val symptoms = d.optJSONArray("symptoms") ?: JSONArray()
                val entries = d.optJSONArray("entries") ?: JSONArray()
                DayLog(
                    entries = (0 until entries.length()).mapNotNull entry@{ j ->
                        val e = entries.optJSONObject(j) ?: return@entry null
                        val symptomsAtTime = e.optJSONArray("symptoms") ?: JSONArray()
                        CycleEntry(
                            runCatching { java.time.LocalTime.parse(e.optString("time")) }.getOrNull(),
                            enumOrNull<Flow>(e.optString("flow")),
                            (0 until symptomsAtTime.length()).mapNotNull { enumOrNull<Symptom>(symptomsAtTime.optString(it)) }.toSet(),
                        ).takeIf { it.flow != null || it.symptoms.isNotEmpty() }
                    },
                    date = date,
                    flow = if (d.isNull("flow")) null else enumOrNull<Flow>(d.optString("flow")),
                    symptoms = (0 until symptoms.length()).mapNotNull { enumOrNull<Symptom>(symptoms.optString(it)) }.toSet(),
                    mood = if (d.isNull("mood")) null else enumOrNull<Mood>(d.optString("mood")),
                    note = d.optString("note"),
                )
            }.associateBy { it.date },
        )
    }.getOrDefault(CycleLog())

    fun configure(log: CycleLog, setup: CycleSetup, dates: Set<LocalDate>, today: LocalDate): CycleLog {
        val spans = mutableListOf<PeriodSpan>()
        dates.filter { d -> d <= today && log.periods.none { it.contains(d, minOf(today, it.start.plusDays(CycleMath.MAX_OPEN_PERIOD - 1L))) } }
            .sorted().forEach { day ->
                val last = spans.lastOrNull()
                if (last?.end?.plusDays(1) == day) spans[spans.lastIndex] = last.copy(end = day)
                else spans.add(PeriodSpan(day, day))
            }
        val validated = setup.copy(
            cycleDays = setup.cycleDays?.takeIf { it in CycleMath.PLAUSIBLE_CYCLE },
            periodDays = setup.periodDays?.takeIf { it in 1..12 },
        )
        return log.copy(setup = validated, periods = (log.periods + spans).sortedBy { it.start })
    }

    fun startPeriod(log: CycleLog, date: LocalDate, today: LocalDate): CycleLog {
        // An open period counts as over after its tenth day, as in CycleMath.periods.
        if (log.periods.any { it.contains(date, minOf(today, it.start.plusDays(CycleMath.MAX_OPEN_PERIOD - 1L))) }) return log
        // Close any period still open before the new one starts.
        val closed = log.periods.map { p ->
            if (p.end == null && p.start.isBefore(date)) p.copy(end = minOf(date.minusDays(1), p.start.plusDays(CycleMath.MAX_OPEN_PERIOD - 1L))) else p
        }
        val end = if (date.isBefore(today.minusDays(9))) date.plusDays((log.setup?.periodDays ?: CycleMath.DEFAULT_PERIOD) - 1L) else null
        return log.copy(periods = (closed + PeriodSpan(date, end)).sortedBy { it.start })
    }

    fun endPeriod(log: CycleLog, date: LocalDate): CycleLog {
        // A Health Connect period or a flow-only day must not extend an unrelated manual period.
        val target = log.periods.filter {
            it.contains(date, it.start.plusDays(CycleMath.MAX_OPEN_PERIOD - 1L))
        }.maxByOrNull { it.start } ?: return log
        return log.copy(periods = log.periods.map { if (it == target) it.copy(end = date) else it })
    }

    private fun date(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? = runCatching { enumValueOf<E>(name) }.getOrNull()
}
