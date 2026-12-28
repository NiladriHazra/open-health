package dev.watchtracker.data.agent

import android.content.Context
import dev.watchtracker.data.MemoryFact
import dev.watchtracker.data.MemoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.watchtracker.data.alarm.AlarmType
import dev.watchtracker.data.alarm.SleepAlarm
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeStore
import dev.watchtracker.data.meds.DoseState
import dev.watchtracker.data.meds.Medicine
import dev.watchtracker.data.meds.MedicineStore
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.screens.ActivityStatus
import dev.watchtracker.ui.screens.ActivityStatusStore
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the tools need from the app: its state and the few changes that live in the view model. */
interface AtomHost {
    val context: Context
    val foodAi: FoodAi
    fun days(): List<DayMetrics>
    fun journal(): List<JournalEntry>
    fun saveJournal(entry: JournalEntry)
    fun settings(): UserSettings
    fun updateSettings(settings: UserSettings)
    fun profile(): UserProfile?
    fun saveProfile(profile: UserProfile)
    val memories: MemoryStore get() = MemoryStore.get(context)
    /** Opens a screen once the reply is shown (a [dev.watchtracker.ui.screens.Detail] name, NUTRITION or CYCLE). */
    fun open(screen: String)
}

/**
 * Result of one tool run: JSON for the model, a progress line for the thinking trace, and, for
 * anything that changed the user's data, a plain line shown under Atom's reply.
 */
data class ToolResult(val json: String, val step: String, val action: String? = null)

/**
 * Everything Atom can do inside the app, as OpenAI-style function tools: log, edit and remove
 * food, water, caffeine and alcohol; answer journal questions; manage medicines and doses; set
 * activity status, sleep schedule and the smart alarm; update height and weight; remember or
 * forget things about the user; read any metric over a date range; and open a screen.
 */
class AtomTools(private val host: AtomHost, private val zone: ZoneId = ZoneId.systemDefault()) {

    val definitions: JSONArray = JSONArray().apply {
        put(tool("log_food", "Estimate food or drink. Use review_first for an editable estimate. Log immediately only if the user explicitly asks to log or save. Plain water, coffee and alcohol use log_intake.",
            props("description" to str("What was eaten with amounts, e.g. '2 rotis and a bowl of dal'"),
                "review_first" to bool("True for a review, portion estimate or food report without explicit logging intent. False only for a direct request to log this meal."),
                "meal" to enum("Meal; omit to infer from the time", "breakfast", "lunch", "dinner", "snack"), "date" to date(), "time" to time()), "description"))
        put(tool("list_food", "List food logged on a day with ids, so entries can be edited or removed.", props("date" to date())))
        put(tool("edit_food", "Correct a logged food entry (amount, name, meal or nutrition). Only pass fields that change.",
            props("id" to str("Entry id from list_food or log_food"), "name" to str("New name"), "portion" to str("New portion"), "kcal" to num("Calories"), "protein_g" to num("Protein g"), "carbs_g" to num("Carbs g"), "fat_g" to num("Fat g"), "meal" to enum("Meal", "breakfast", "lunch", "dinner", "snack")), "id"))
        put(tool("remove_food", "Remove logged food entries by id.", props("ids" to arr(str("Entry id"))), "ids"))
        put(tool("log_intake", "Log water (ml), caffeine (mg) or alcohol (standard drinks). Coffee ~95 mg a cup, espresso ~63 mg a shot, tea ~47 mg, cola ~35 mg a can; a glass of water ~250 ml.",
            props("kind" to enum("What", "water", "caffeine", "alcohol"), "amount" to num("Amount in ml, mg or drinks"), "date" to date(), "time" to time()), "kind", "amount"))
        put(tool("remove_intake", "Remove water, caffeine or alcohol entries: the most recent one, or all of a day.",
            props("kind" to enum("What", "water", "caffeine", "alcohol"), "which" to enum("Which entries", "last", "all_day"), "date" to date()), "kind"))
        put(tool("list_intake", "Water, caffeine and alcohol logged on a day, with totals and goals.", props("date" to date())))
        put(tool("set_journal", "Answer the user's daily journal (habits and behaviours) for a day. Habits: " + Behavior.entries.joinToString(", ") { "${it.name} (${it.question})" },
            props("date" to date(), "answers" to arr(obj(props("habit" to str("Habit name from the list"), "yes" to bool("Did it happen")), "habit", "yes")), "note" to str("Optional note for the day")), "answers"))
        put(tool("list_medicines", "The user's medicines with today's doses and whether each was taken.", props()))
        put(tool("add_medicine", "Add a medicine or supplement with reminder times.",
            props("name" to str("Name"), "dose" to str("Dose, e.g. 500 mg"), "times" to arr(str("HH:mm, 24-hour")), "days" to arr(enum("Day", *DayOfWeek.entries.map { it.name.lowercase() }.toTypedArray()))), "name", "times"))
        put(tool("mark_medicine", "Mark a dose as taken or skipped.",
            props("name" to str("Medicine name"), "state" to enum("State", "taken", "skipped", "clear"), "date" to date(), "time" to time()), "name", "state"))
        put(tool("remove_medicine", "Delete a medicine and its reminders.", props("name" to str("Medicine name")), "name"))
        put(tool("set_activity_status", "Set the user's status: active, sick, injured or on a break, optionally until a date. Lowers training targets while not active.",
            props("status" to enum("Status", "active", "sick", "injured", "break"), "until" to date()), "status"))
        put(tool("set_sleep_schedule", "Set the usual bedtime and/or wake time.", props("bedtime" to time(), "wake_time" to time())))
        put(tool("set_alarm", "Set the phone's wake alarm: smart (rings in light sleep inside a window before wake time), regular, or off.",
            props("type" to enum("Alarm type", "smart", "regular", "off"), "wake_time" to time(), "window_min" to num("Smart window in minutes, 10 to 40")), "type"))
        put(tool("update_profile", "Update the user's body details. Only pass what changes.",
            props("weight_kg" to num("Weight in kg"), "height_cm" to num("Height in cm"), "birth_date" to date(), "sex" to enum("Sex", "male", "female"))))
        put(tool("remember", "Save a durable fact about the user to long-term memory (job, routine, diet, preferences, conditions, goals and why, family, training history).",
            props("fact" to str("One short fact in third person"), "category" to enum("Category", "profile", "routine", "health", "preference", "goal", "context")), "fact", "category"))
        put(tool("forget", "Delete remembered facts that contain some text.", props("match" to str("Text to match")), "match"))
        put(tool("get_metrics", "Read the user's daily data for a metric over a date range (max 90 days).",
            props("metric" to enum("Metric", "sleep_hours", "sleep_score", "recovery", "strain", "resting_hr", "hrv", "spo2", "steps", "active_kcal", "stress", "breathing_rate", "skin_temp_delta", "workouts"), "from" to date(), "to" to date()), "metric"))
        put(tool("open_screen", "Open a screen in the app after replying.",
            props("screen" to enum("Screen", "recovery", "strain", "sleep", "stress", "health", "activities", "weekly", "nutrition", "cycle")), "screen"))
    }

    private val parameters = (0 until definitions.length()).associate { index ->
        val function = definitions.getJSONObject(index).getJSONObject("function")
        function.getString("name") to function.getJSONObject("parameters")
    }

    // The model can return arguments that do not match the advertised schema. Validate the
    // entire object before opening a store, especially for removal, alarms and dose changes.
    private fun validate(schema: JSONObject, value: Any, field: String) {
        when (schema.getString("type")) {
            "object" -> {
                require(value is JSONObject) { "Expected an object for $field" }
                val properties = schema.getJSONObject("properties")
                val required = schema.getJSONArray("required")
                for (i in 0 until required.length()) {
                    val key = required.getString(i)
                    require(!value.isNull(key)) { "Missing $key" }
                }
                for (key in value.keys()) {
                    val property = properties.optJSONObject(key) ?: error("Unknown argument $key")
                    validate(property, value.get(key), key)
                }
            }
            "array" -> {
                require(value is JSONArray && value.length() > 0) { "Expected a nonempty list for $field" }
                val item = schema.getJSONObject("items")
                for (i in 0 until value.length()) validate(item, value.get(i), field)
            }
            "string" -> {
                require(value is String && value.isNotBlank()) { "Expected text for $field" }
                val choices = schema.optJSONArray("enum") ?: return
                require((0 until choices.length()).any { choices.getString(it) == value }) { "Invalid $field" }
            }
            "number" -> require(value is Number && value.toDouble().isFinite()) { "Expected a number for $field" }
            "boolean" -> require(value is Boolean) { "Expected true or false for $field" }
            else -> error("Unsupported parameter type")
        }
    }

    suspend fun run(name: String, arguments: String): ToolResult = runCatching {
        val schema = parameters[name] ?: error("Unknown tool $name")
        val a = JSONObject(arguments)
        validate(schema, a, name)
        if (name == "update_profile" || name == "set_sleep_schedule") require(a.length() > 0) { "No changes specified" }
        if (name == "edit_food") require(a.length() > 1) { "No changes specified" }
        when (name) {
            "log_food" -> logFood(a)
            "list_food" -> listFood(a)
            "edit_food" -> editFood(a)
            "remove_food" -> removeFood(a)
            "log_intake" -> logIntake(a)
            "remove_intake" -> removeIntake(a)
            "list_intake" -> listIntake(a)
            "set_journal" -> setJournal(a)
            "list_medicines" -> listMedicines()
            "add_medicine" -> addMedicine(a)
            "mark_medicine" -> markMedicine(a)
            "remove_medicine" -> removeMedicine(a)
            "set_activity_status" -> setStatus(a)
            "set_sleep_schedule" -> setSchedule(a)
            "set_alarm" -> setAlarm(a)
            "update_profile" -> updateProfile(a)
            "remember" -> withContext(Dispatchers.IO) { remember(a) }
            "forget" -> withContext(Dispatchers.IO) { forget(a) }
            "get_metrics" -> metrics(a)
            "open_screen" -> openScreen(a)
            else -> ToolResult(fail("Unknown tool $name"), "Tried $name")
        }
    }.getOrElse { e -> ToolResult(fail(e.message ?: "Failed"), "Couldn't finish $name") }

    // ---- Food -------------------------------------------------------------------------------

    private val food get() = FoodStore(host.context)

    private suspend fun logFood(a: JSONObject): ToolResult {
        val description = a.getString("description")
        val day = day(a)
        val at = timeOf(a) ?: if (day == today()) LocalTime.now(zone) else null
        val meal = a.optString("meal").takeIf { it.isNotBlank() }?.let { Meal.valueOf(it.uppercase(Locale.US)) } ?: Meal.now(at ?: LocalTime.NOON)
        val time = day.atTime(at ?: mealHour(meal)).atZone(zone).toInstant()
        val entries = host.foodAi.fromText(description, meal).map { it.copy(time = time, meal = meal) }
        if (entries.isEmpty()) return ToolResult(fail("Couldn't recognise that food"), "Couldn't read “$description”")
        val names = entries.joinToString(", ") { it.name }
        if (reviewFoodFirst(a)) {
            return ToolResult(
                ok().put("pending_review", true).put("logged", false).put("estimate", totalsJson(entries))
                    .put("items", JSONArray(entries.map { foodJson(it).apply { remove("id") } })),
                "Estimated $names", mealReviewAction(entries),
            )
        }
        food.addAll(entries)
        return ToolResult(
            ok().put("logged", JSONArray(entries.map(::foodJson))).put("day_total", totalsJson(food.forDay(day, zone))),
            "Logging $names",
            loggedMealReceipt(entries),
        )
    }

    private fun listFood(a: JSONObject): ToolResult {
        val day = day(a)
        val entries = food.forDay(day, zone)
        return ToolResult(ok().put("date", day.toString()).put("entries", JSONArray(entries.map(::foodJson))).put("total", totalsJson(entries)), "Checked food on ${label(day)}")
    }

    private fun editFood(a: JSONObject): ToolResult {
        val e = food.all().firstOrNull { it.id == a.getString("id") } ?: return ToolResult(fail("No entry with that id"), "Looked for a food entry")
        fun d(k: String, v: Double) = if (a.has(k) && !a.isNull(k)) a.getDouble(k) else v
        val updated = e.copy(
            name = a.optString("name").ifBlank { e.name },
            portion = a.optString("portion").ifBlank { e.portion },
            kcal = d("kcal", e.kcal), protein = d("protein_g", e.protein), carbs = d("carbs_g", e.carbs), fat = d("fat_g", e.fat),
            meal = a.optString("meal").takeIf { it.isNotBlank() }?.let { Meal.valueOf(it.uppercase(Locale.US)) } ?: e.meal,
        )
        food.update(updated)
        return ToolResult(ok().put("entry", foodJson(updated)), "Updating ${e.name}", "Updated ${updated.name}, ${updated.kcal.roundToInt()} kcal")
    }

    private fun removeFood(a: JSONObject): ToolResult {
        val ids = a.getJSONArray("ids").let { arr -> (0 until arr.length()).map { arr.getString(it) } }
        val gone = food.all().filter { it.id in ids }
        gone.forEach { food.remove(it.id) }
        if (gone.isEmpty()) return ToolResult(fail("No entries with those ids"), "Looked for food to remove")
        val names = gone.joinToString(", ") { it.name }
        return ToolResult(ok().put("removed", gone.size), "Removing $names", "Removed $names")
    }

    private fun foodJson(e: FoodEntry) = JSONObject().put("id", e.id).put("name", e.name).put("portion", e.portion).put("meal", e.meal.name.lowercase())
        .put("kcal", e.kcal.roundToInt()).put("protein_g", e.protein.roundToInt()).put("carbs_g", e.carbs.roundToInt()).put("fat_g", e.fat.roundToInt())
        .put("time", e.time.atZone(zone).toLocalTime().withNano(0).toString())

    private fun totalsJson(entries: List<FoodEntry>) = FoodTotals.of(entries).let { t ->
        JSONObject().put("kcal", t.kcal.roundToInt()).put("protein_g", t.protein.roundToInt()).put("carbs_g", t.carbs.roundToInt()).put("fat_g", t.fat.roundToInt())
    }

    private fun mealHour(meal: Meal): LocalTime = when (meal) {
        Meal.BREAKFAST -> LocalTime.of(8, 30)
        Meal.LUNCH -> LocalTime.of(13, 0)
        Meal.DINNER -> LocalTime.of(20, 0)
        Meal.SNACK -> LocalTime.of(17, 0)
    }

    // ---- Water, caffeine, alcohol ---------------------------------------------------------------

    private val intake get() = IntakeStore.get(host.context)

    private fun kind(a: JSONObject) = when (a.getString("kind")) {
        "water" -> Intake.WATER
        "caffeine" -> Intake.CAFFEINE
        "alcohol" -> Intake.ALCOHOL
        else -> error("Invalid kind")
    }

    private fun logIntake(a: JSONObject): ToolResult {
        val k = kind(a)
        val amount = a.getDouble("amount")
        require(amount > 0 && amount < 10_000) { "Amount out of range" }
        val day = day(a)
        val at = timeOf(a) ?: if (day == today()) LocalTime.now(zone) else LocalTime.NOON
        intake.add(IntakeEntry(kind = k, amount = amount, time = day.atTime(at).atZone(zone).toInstant()))
        val total = intake.total(day, k, zone)
        val goal = if (k == Intake.WATER) IntakeStore.waterGoal(host.profile()?.weightKg) else k.goal
        return ToolResult(
            ok().put("day_total", total).put("unit", k.unit).put(if (k.isLimit) "limit" else "goal", goal),
            "Adding ${fmt(amount)} ${k.unit} ${k.label.lowercase()}",
            "Added ${fmt(amount)} ${k.unit} ${k.label.lowercase()}, ${fmt(total)} ${k.unit} ${label(day)}",
        )
    }

    private fun removeIntake(a: JSONObject): ToolResult {
        val k = kind(a)
        val day = day(a)
        val entries = intake.forDay(day, k, zone).sortedBy { it.time }
        if (entries.isEmpty()) return ToolResult(fail("Nothing logged"), "Checked ${k.label.lowercase()}")
        val gone = if (a.optString("which") == "all_day") entries else listOf(entries.last())
        gone.forEach { intake.remove(it.id) }
        val total = intake.total(day, k, zone)
        return ToolResult(
            ok().put("removed", gone.size).put("day_total", total),
            "Removing ${k.label.lowercase()}",
            "Removed ${fmt(gone.sumOf { it.amount })} ${k.unit} ${k.label.lowercase()}, ${fmt(total)} ${k.unit} left ${label(day)}",
        )
    }

    private fun listIntake(a: JSONObject): ToolResult {
        val day = day(a)
        val o = ok().put("date", day.toString())
        Intake.entries.forEach { k ->
            o.put(k.name.lowercase(), JSONObject().put("total", intake.total(day, k, zone)).put("unit", k.unit)
                .put(if (k.isLimit) "limit" else "goal", if (k == Intake.WATER) IntakeStore.waterGoal(host.profile()?.weightKg) else k.goal))
        }
        return ToolResult(o, "Checked water and caffeine")
    }

    // ---- Journal ---------------------------------------------------------------------------------

    private fun setJournal(a: JSONObject): ToolResult {
        val day = day(a)
        val answers = a.getJSONArray("answers")
        val parsed = (0 until answers.length()).mapNotNull { i ->
            val o = answers.getJSONObject(i)
            Behavior.entries.firstOrNull { it.name.equals(o.getString("habit"), true) }?.let { it to o.getBoolean("yes") }
        }.toMap()
        require(parsed.isNotEmpty()) { "No known habits in answers" }
        val existing = host.journal().firstOrNull { it.date == day }
        val entry = JournalEntry(day, existing?.answers.orEmpty() + parsed, a.optString("note").ifBlank { existing?.note.orEmpty() })
        host.saveJournal(entry)
        val words = parsed.entries.joinToString(", ") { (b, yes) -> "${b.short} ${if (yes) "yes" else "no"}" }
        return ToolResult(ok().put("saved", parsed.size), "Filling in your journal", "Journal for ${label(day)}: $words")
    }

    // ---- Medicines ---------------------------------------------------------------------------------

    private val meds get() = MedicineStore.get(host.context)

    private fun med(name: String): Medicine? =
        meds.medicines.value.singleOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    private fun listMedicines(): ToolResult {
        val today = today()
        val list = JSONArray()
        meds.medicines.value.forEach { m ->
            list.put(JSONObject().put("name", m.name).put("dose", m.dose).put("times", JSONArray(m.times.map { it.toString() })).put("active", m.active)
                .put("today", JSONArray(meds.doses(today).filter { it.medicine.id == m.id }.map { d -> JSONObject().put("time", d.time.toString()).put("state", meds.state(d)?.name?.lowercase() ?: "due") })))
        }
        return ToolResult(ok().put("medicines", list), "Checked your medicines")
    }

    private fun addMedicine(a: JSONObject): ToolResult {
        val times = a.getJSONArray("times").let { t -> (0 until t.length()).map { LocalTime.parse(t.getString(it)) } }.sorted()
        val days = a.optJSONArray("days")?.let { d -> (0 until d.length()).map { DayOfWeek.valueOf(d.getString(it).uppercase(Locale.US)) }.toSet() }?.takeIf { it.isNotEmpty() } ?: DayOfWeek.entries.toSet()
        val m = Medicine(name = a.getString("name"), dose = a.optString("dose"), times = times, days = days)
        meds.save(m)
        return ToolResult(ok(), "Adding ${m.name}", "Added ${m.name}${m.dose.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()} at ${times.joinToString(", ")}")
    }

    private fun markMedicine(a: JSONObject): ToolResult {
        val m = med(a.getString("name")) ?: return ToolResult(fail("No medicine called that"), "Looked for ${a.getString("name")}")
        val day = day(a)
        val at = timeOf(a) ?: LocalTime.now(zone)
        val dose = meds.doses(day).filter { it.medicine.id == m.id }.minByOrNull { abs(it.time.toSecondOfDay() - at.toSecondOfDay()) }
            ?: return ToolResult(fail("No dose of ${m.name} scheduled that day"), "Checked ${m.name}")
        val state = when (a.getString("state")) { "taken" -> DoseState.TAKEN; "skipped" -> DoseState.SKIPPED; "clear" -> null; else -> error("Invalid state") }
        meds.mark(dose.key, state)
        val word = when (state) { DoseState.TAKEN -> "taken"; DoseState.SKIPPED -> "skipped"; null -> "cleared" }
        return ToolResult(ok(), "Marking ${m.name}", "${m.name} at ${dose.time} marked $word")
    }

    private fun removeMedicine(a: JSONObject): ToolResult {
        val m = med(a.getString("name")) ?: return ToolResult(fail("No medicine called that"), "Looked for ${a.getString("name")}")
        meds.delete(m.id)
        return ToolResult(ok(), "Removing ${m.name}", "Removed ${m.name} and its reminders")
    }

    // ---- Status, schedule, alarm, profile ---------------------------------------------------------

    private fun setStatus(a: JSONObject): ToolResult {
        val status = ActivityStatus.valueOf(a.getString("status").uppercase(Locale.US))
        val until = if (status == ActivityStatus.ACTIVE) null else a.optString("until").takeIf { it.isNotBlank() }?.let(::parseDate)
        ActivityStatusStore.save(host.context, status, until)
        return ToolResult(ok(), "Setting your status", "Status set to ${status.label}${until?.let { " until ${label(it)}" }.orEmpty()}")
    }

    private fun setSchedule(a: JSONObject): ToolResult {
        val s = host.settings()
        val bed = timeOf(a, "bedtime") ?: s.bedtime
        val wake = timeOf(a, "wake_time") ?: s.wakeTime
        host.updateSettings(s.copy(bedtime = bed, wakeTime = wake))
        return ToolResult(ok(), "Updating your sleep schedule", "Sleep schedule: bed ${bed ?: "unset"}, wake ${wake ?: "unset"}")
    }

    private fun setAlarm(a: JSONObject): ToolResult {
        val current = SleepAlarm.load(host.context)
        val type = when (a.getString("type")) { "smart" -> AlarmType.SMART; "regular" -> AlarmType.REGULAR; "off" -> AlarmType.OFF; else -> error("Invalid type") }
        val next = current.copy(
            type = type,
            wake = timeOf(a, "wake_time") ?: current.wake,
            windowMin = if (a.has("window_min")) a.getDouble("window_min").roundToInt().coerceIn(10, 40) else current.windowMin,
        )
        SleepAlarm.save(host.context, next)
        SleepAlarm.schedule(host.context, next)
        val line = if (type == AlarmType.OFF) "Alarm turned off" else "${type.label} set for ${next.wake}${if (type == AlarmType.SMART) " (${next.windowMin} min window)" else ""}"
        return ToolResult(ok().put("can_schedule_exact", SleepAlarm.canSchedule(host.context)), "Setting your alarm", line)
    }

    private fun updateProfile(a: JSONObject): ToolResult {
        val p = host.profile() ?: UserProfile()
        val weight = if (a.has("weight_kg")) a.getDouble("weight_kg").also { require(it in 25.0..300.0) { "Weight out of range" } } else p.weightKg
        val height = if (a.has("height_cm")) a.getDouble("height_cm").also { require(it in 100.0..250.0) { "Height out of range" } } else p.heightCm
        val birth = a.optString("birth_date").takeIf { it.isNotBlank() }?.let(::parseDate) ?: p.birthDate
        val sex = when (a.optString("sex")) { "male" -> Sex.MALE; "female" -> Sex.FEMALE; else -> p.sex }
        host.saveProfile(p.copy(weightKg = weight, heightCm = height, birthDate = birth, sex = sex))
        val parts = listOfNotNull(
            weight?.takeIf { a.has("weight_kg") }?.let { "weight ${fmt(it)} kg" },
            height?.takeIf { a.has("height_cm") }?.let { "height ${fmt(it)} cm" },
            birth?.takeIf { a.has("birth_date") }?.let { "born $it" },
        )
        return ToolResult(ok(), "Updating your profile", "Profile updated: ${parts.joinToString(", ").ifBlank { "details" }}")
    }

    // ---- Memory ---------------------------------------------------------------------------------------

    private fun remember(a: JSONObject): ToolResult {
        val fact = a.getString("fact").trim()
        require(fact.isNotBlank()) { "Specify a fact to remember." }
        val added = host.memories.replace(null, MemoryFact(fact, a.optString("category", "context"), System.currentTimeMillis()))
        if (!added) return ToolResult(ok().put("already_known", true), "Already knew that")
        return ToolResult(ok(), "Remembering that", "Remembered: $fact")
    }

    private fun forget(a: JSONObject): ToolResult {
        val match = a.getString("match")
        val n = host.memories.forget(match)
        return ToolResult(ok().put("forgotten", n), "Forgetting that", if (n > 0) "Forgot $n thing${if (n > 1) "s" else ""} about $match" else null)
    }

    // ---- Reading data and navigation ------------------------------------------------------------------

    private fun metrics(a: JSONObject): ToolResult {
        val metric = a.getString("metric")
        val to = a.optString("to").takeIf { it.isNotBlank() }?.let(::parseDate) ?: today()
        val from = (a.optString("from").takeIf { it.isNotBlank() }?.let(::parseDate) ?: to.minusDays(13)).let { if (it.isBefore(to.minusDays(89))) to.minusDays(89) else it }
        val pick: (DayMetrics) -> Any? = when (metric) {
            "sleep_hours" -> { d -> d.sleep?.asleep?.toMinutes()?.div(60.0)?.let { r1(it) } }
            "sleep_score" -> { d -> d.sleep?.performance }
            "recovery" -> { d -> d.recovery }
            "strain" -> { d -> d.strain }
            "resting_hr" -> { d -> d.restingHr }
            "hrv" -> { d -> d.hrv?.roundToInt() }
            "spo2" -> { d -> d.spo2?.let { r1(it) } }
            "steps" -> { d -> d.steps }
            "active_kcal" -> { d -> d.activeKcal?.roundToInt() }
            "stress" -> { d -> d.stress?.average?.let { r1(it) } }
            "breathing_rate" -> { d -> d.respiratoryRate?.let { r1(it) } }
            "skin_temp_delta" -> { d -> d.skinTempDeltaC?.let { r1(it) } }
            "workouts" -> { d -> d.workouts.takeIf { it.isNotEmpty() }?.let { w -> JSONArray(w.map { JSONObject().put("type", it.type).put("minutes", java.time.Duration.between(it.start, it.end).toMinutes()).put("strain", it.strain) }) } }
            else -> error("Invalid metric")
        }
        val rows = JSONArray()
        host.days().filter { it.date in from..to }.sortedBy { it.date }.forEach { d -> pick(d)?.let { rows.put(JSONObject().put("date", d.date.toString()).put("value", it)) } }
        return ToolResult(ok().put("metric", metric).put("from", from.toString()).put("to", to.toString()).put("days", rows), "Read your ${metric.replace('_', ' ')} from ${label(from)} to ${label(to)}")
    }

    private fun openScreen(a: JSONObject): ToolResult {
        val screen = a.getString("screen").uppercase(Locale.US)
        host.open(screen)
        return ToolResult(ok(), "Opening ${screen.lowercase()}")
    }

    // ---- Helpers ----------------------------------------------------------------------------------

    private fun today() = LocalDate.now(zone)
    private fun parseDate(s: String): LocalDate = when (s.lowercase(Locale.US)) {
        "today" -> today()
        "yesterday" -> today().minusDays(1)
        else -> LocalDate.parse(s.take(10))
    }
    private fun day(a: JSONObject) = a.optString("date").takeIf { it.isNotBlank() }?.let(::parseDate) ?: today()
    private fun timeOf(a: JSONObject, key: String = "time"): LocalTime? = a.optString(key).takeIf { it.isNotBlank() && it != "now" }?.let { LocalTime.parse(it.take(5)) }
    private fun label(d: LocalDate) = when (d) { today() -> "today"; today().minusDays(1) -> "yesterday"; else -> d.toString() }
    private fun fmt(v: Double) = if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)
    private fun r1(v: Double) = (v * 10).roundToInt() / 10.0
    private fun ok() = JSONObject().put("ok", true)
    private fun fail(message: String) = JSONObject().put("ok", false).put("error", message).toString()
    private fun ToolResult(json: JSONObject, step: String, action: String? = null) = ToolResult(json.toString(), step, action)

    private companion object {
        fun tool(name: String, description: String, parameters: JSONObject, vararg required: String) = JSONObject()
            .put("type", "function")
            .put("function", JSONObject().put("name", name).put("description", description).put("parameters", parameters.put("required", JSONArray(required.toList()))))

        fun props(vararg p: Pair<String, JSONObject>) = JSONObject().put("type", "object").put("properties", JSONObject().apply { p.forEach { (k, v) -> put(k, v) } })
        fun str(d: String) = JSONObject().put("type", "string").put("description", d)
        fun num(d: String) = JSONObject().put("type", "number").put("description", d)
        fun bool(d: String) = JSONObject().put("type", "boolean").put("description", d)
        fun enum(d: String, vararg v: String) = JSONObject().put("type", "string").put("description", d).put("enum", JSONArray(v.toList()))
        fun arr(item: JSONObject) = JSONObject().put("type", "array").put("items", item)
        fun obj(p: JSONObject, vararg required: String) = p.put("required", JSONArray(required.toList()))
        fun date() = str("YYYY-MM-DD, or 'today' / 'yesterday'; omit for today")
        fun time() = str("HH:mm 24-hour; omit for now")
    }
}
