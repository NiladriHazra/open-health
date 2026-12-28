package dev.watchtracker.data.workout

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** A self-reported session. No synthetic monitor readings, workouts in Health Connect or strain. */
internal data class ManualActivity(
    val id: String,
    val type: String,
    val title: String,
    val start: Instant,
    val minutes: Int,
    val energy: Double?,
    val kilojoules: Boolean,
    val distance: Double?,
    val miles: Boolean,
    val effort: Int?,
) {
    init {
        require(id.isNotBlank() && type.isNotBlank() && title.isNotBlank() && title.length <= 72)
        require(minutes in 1..1440 && (effort == null || effort in 1..10))
        require(energy == null || energy in 0.0..999999.0)
        require(distance == null || distance in 0.001..99999.0)
    }
    val end: Instant get() = start.plusSeconds(minutes * 60L)
    val paceSeconds: Double? get() = distance?.let { minutes * 60.0 / it }
}

internal fun activityInstant(local: LocalDateTime, zone: ZoneId, initial: Instant?): Instant {
    val offsets = zone.rules.getValidOffsets(local)
    require(offsets.isNotEmpty()) { "That time does not exist on this date. Choose another time." }
    // During the repeated hour, preserve the original instant when editing an existing entry.
    return local.toInstant(offsets.firstOrNull { local.toInstant(it) == initial } ?: offsets.first())
}

/** A null file is the sample activity's in-memory log. Publish changes only after the file is replaced. */
internal class ManualActivityLog(private val file: File?) {
    private val lock = Mutex()
    private val current = MutableStateFlow<List<ManualActivity>>(emptyList())
    val entries = current.asStateFlow()
    private var loaded = false

    private fun read() {
        if (loaded) return
        if (file != null && file.exists()) {
            val rows = JSONArray(file.readText())
            current.value = List(rows.length()) { i ->
                val r = rows.getJSONObject(i)
                ManualActivity(
                    r.getString("id"), r.getString("type"), r.getString("title"), Instant.parse(r.getString("start")),
                    r.getInt("minutes"), if (r.has("energy")) r.getDouble("energy") else null, r.getBoolean("kj"),
                    if (r.has("distance")) r.getDouble("distance") else null, r.getBoolean("miles"),
                    if (r.has("effort")) r.getInt("effort") else null,
                )
            }
        }
        loaded = true
    }

    suspend fun load() = withContext(Dispatchers.IO) { lock.withLock { read() } }

    suspend fun save(activity: ManualActivity, now: Instant = Instant.now()) {
        require(!activity.end.isAfter(now)) { "Choose a start and duration that finish before now." }
        change { rows ->
            require(rows.none { it.id != activity.id && it.start == activity.start && it.type == activity.type }) {
                "This activity already starts at that time. Edit the existing entry instead."
            }
            (rows.filterNot { it.id == activity.id } + activity).sortedByDescending { it.start }
        }
    }

    suspend fun delete(id: String) = change { rows -> rows.filterNot { it.id == id } }

    private suspend fun change(transform: (List<ManualActivity>) -> List<ManualActivity>) = withContext(Dispatchers.IO) {
        lock.withLock {
            read()
            val next = transform(current.value)
            if (file != null) {
                val data = JSONArray()
                next.forEach { r ->
                    data.put(JSONObject().put("id", r.id).put("type", r.type).put("title", r.title)
                        .put("start", r.start.toString()).put("minutes", r.minutes)
                        .put("energy", r.energy).put("kj", r.kilojoules)
                        .put("distance", r.distance).put("miles", r.miles).put("effort", r.effort))
                }
                val pending = File(file.parentFile, file.name + ".tmp")
                try {
                    pending.writeText(data.toString())
                    Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } finally {
                    pending.delete()
                }
            }
            current.value = next
        }
    }
}
