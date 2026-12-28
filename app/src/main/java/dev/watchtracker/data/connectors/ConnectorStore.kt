package dev.watchtracker.data.connectors

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import dev.watchtracker.data.cloud.Cloud

/** Health Connect belongs to this installation. Never import the legacy, unowned online cache. */
class ConnectorStore(context: Context) {
    private val local = context.getSharedPreferences("connectors", Context.MODE_PRIVATE)
    private val cloud = Cloud.get(context)
    private val owner = cloud.connectorScope.value
    private val current get() = owner === cloud.connectorScope.value
    private val prefs = context.getSharedPreferences("connector_cache_${owner.partition}", Context.MODE_PRIVATE)
    private val cache = File(context.noBackupFilesDir, "external_activities_${owner.partition}.json")

    var healthConnectSyncedAt: Long
        get() = local.getLong(KEY_HC_SYNC, 0)
        set(value) = local.edit { putLong(KEY_HC_SYNC, value) }

    fun fetchedAt(slug: String): Long = if (current) prefs.getLong("fetched_$slug", 0) else 0

    fun fetchedCount(slug: String): Int = if (current) prefs.getInt("count_$slug", 0) else 0

    fun load(): List<ExternalActivity> = synchronized(lock) { runCatching {
        if (!current || !cache.exists()) return emptyList()
        val array = JSONArray(cache.readText())
        (0 until array.length()).map { ExternalActivity.fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList()) }

    /** Invalidate the previous grant before using a cached result, even during its freshness window. */
    fun bind(slug: String, grant: String?): Boolean = synchronized(lock) {
        if (!current) return false
        val previous = prefs.getString("grant_$slug", null)
        if (previous == grant && (grant != null || fetchedAt(slug) == 0L)) return false
        clear(slug)
        if (grant != null) prefs.edit { putString("grant_$slug", grant) }
        true
    }

    /** Replaces one service's activities in the cache and records when they were fetched. */
    fun put(slug: String, grant: String, activities: List<ExternalActivity>): Unit = synchronized(lock) {
        if (!current || prefs.getString("grant_$slug", null) != grant) return
        write(load().filter { it.source != slug } + activities)
        prefs.edit {
            putLong("fetched_$slug", System.currentTimeMillis())
            putInt("count_$slug", activities.size)
        }
    }

    fun clear(slug: String): Unit = synchronized(lock) {
        if (!current) return
        write(load().filter { it.source != slug })
        prefs.edit {
            remove("grant_$slug")
            remove("fetched_$slug")
            remove("count_$slug")
        }
    }

    private fun write(activities: List<ExternalActivity>) {
        val array = JSONArray()
        activities.sortedByDescending { it.start }.take(MAX).forEach { array.put(it.toJson()) }
        cache.writeText(array.toString())
    }

    private companion object {
        val lock = Any()
        const val KEY_HC_SYNC = "hc_synced_at"
        const val MAX = 2000
    }
}

/** Read access to activities imported from connected services, for merging elsewhere. */
object ConnectorData {
    suspend fun recentActivities(context: Context): List<ExternalActivity> =
        withContext(Dispatchers.IO) { ConnectorStore(context.applicationContext).load() }
}
