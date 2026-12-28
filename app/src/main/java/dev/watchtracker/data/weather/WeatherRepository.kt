package dev.watchtracker.data.weather

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.CloudException
import dev.watchtracker.data.cloud.ConnectorScope
import dev.watchtracker.data.cloud.WEATHER_PREFERENCE
import dev.watchtracker.data.cloud.cloudPrefsName
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Explicit selections only. Store validated fields, never a raw fix, query, result list or raw provider response. */
internal fun encodeWeatherPreference(owner: String, place: WeatherPlace, forecast: WeatherForecast?, now: Instant): String =
    JSONObject().put("owner", owner).put("place", place.request().put("label", place.label)).apply {
        if (forecast != null && forecast.showUntil > now) {
            put("savedAt", now.toString())
            put("forecast", forecast.toCache())
        }
    }.toString()

internal fun restoreWeatherPreference(owner: ConnectorScope, raw: String?, now: Instant): WeatherState {
    val empty = WeatherState(owner.signedIn)
    if (!owner.signedIn || raw == null) return empty
    return runCatching {
        val json = JSONObject(raw)
        if (json.opt("owner") != owner.partition) return empty
        val saved = json.getJSONObject("place")
        val place = WeatherPlace(saved.getString("label"), saved.getDouble("latitude"), saved.getDouble("longitude"), owner.partition)
        // Validate records against their original fetch hour, then check expiry against the current clock.
        val forecast = runCatching {
            val at = Instant.parse(json.getString("savedAt"))
            require(at <= now && at > now.minusSeconds(86400))
            parseWeather(json.getJSONObject("forecast"), at)?.takeIf { it.showUntil > now }
        }.getOrNull()
        WeatherState(true, place, forecast)
    }.getOrDefault(empty)
}

/** A failure belongs to one selected area in one session, independently of the Home tab. */
internal class WeatherRetry {
    private var deadline = 0L
    var reason: WeatherFailure? = null
        private set

    fun failed(reason: WeatherFailure, now: Long) {
        deadline = now + if (reason == WeatherFailure.NETWORK) 300_000L else 900_000L
        this.reason = reason
    }

    fun remaining(now: Long): Long = (deadline - now).coerceAtLeast(0L)

    fun reset() {
        deadline = 0L
        reason = null
    }
}

/** The singleton owns one optional place per active Worker session. It never initiates a refresh. */
internal class WeatherRepository private constructor(private val app: Context) {
    private val cloud = Cloud.get(app)
    private val prefs = app.getSharedPreferences(cloudPrefsName("cloud"), Context.MODE_PRIVATE)
    private val initialOwner = cloud.connectorScope.value
    private val snapshot = MutableStateFlow(restoreWeatherPreference(
        initialOwner, prefs.getString(WEATHER_PREFERENCE, null), Instant.now(),
    ))
    val state = snapshot.asStateFlow()
    private val tasks = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = Mutex()
    // A late response only holds the old retry object after an owner or area change.
    @Volatile var retry = WeatherRetry()
        private set

    init {
        // The session store removes the on-disk selection in the same edit as token replacement.
        tasks.launch(Dispatchers.Unconfined) {
            var previous = initialOwner
            cloud.connectorScope.collect { current ->
                if (previous !== current) {
                    retry = WeatherRetry()
                    snapshot.value = WeatherState(signedIn = current.signedIn)
                    previous = current
                }
            }
        }
        tasks.launch {
            state.collectLatest { current ->
                val place = current.place ?: return@collectLatest
                val expires = current.forecast?.showUntil ?: return@collectLatest
                while (true) {
                    val remaining = Duration.between(Instant.now(), expires).toMillis()
                    if (remaining <= 0) break
                    delay(remaining.coerceAtMost(60_000L))
                }
                val owner = cloud.connectorScope.value
                if (!owner.signedIn) return@collectLatest
                try {
                    cloud.updateWeatherPreference(owner) {
                        if (snapshot.value === current) publish(owner, place, null)
                    }
                } catch (_: CloudException) {
                    // The owner changed while waiting. The session store already removed the entry.
                }
            }
        }
    }

    suspend fun search(query: String): List<WeatherPlace> = scoped(WeatherFailure.SEARCH) { owner ->
        searchWeatherCities(app, query).map { it.scoped(owner.partition) }
    }

    suspend fun nearby(): WeatherPlace = scoped(WeatherFailure.LOCATION) { owner ->
        currentWeatherPlace(app).scoped(owner.partition)
    }

    suspend fun select(place: WeatherPlace): Unit = scoped { owner ->
        if (place.sessionPartition != null && place.sessionPartition != owner.partition) throw WeatherException(WeatherFailure.SIGN_IN)
        cloud.updateWeatherPreference(owner) {
            val current = snapshot.value
            if (current.place != place) {
                val forecast = current.forecast?.takeIf { place.sameArea(current.place) && Instant.now() < it.showUntil }
                publish(owner, place.scoped(owner.partition), forecast)
            }
        }
    }

    suspend fun clear(): Unit = scoped { owner ->
        cloud.updateWeatherPreference(owner) {
            prefs.edit { remove(WEATHER_PREFERENCE) }
            retry = WeatherRetry()
            snapshot.value = WeatherState(signedIn = true)
        }
    }

    /** Coalesce concurrent refreshes. A changed/cleared selection cannot be restored by a late response. */
    suspend fun fetch(place: WeatherPlace): WeatherForecast = scoped { owner ->
        if (place.sessionPartition != null && place.sessionPartition != owner.partition) throw WeatherException(WeatherFailure.SIGN_IN)
        requests.withLock {
            val selected = snapshot.value
            if (selected.place != place) throw WeatherException(WeatherFailure.LOCATION)
            selected.forecast?.takeIf { it.expiresAt > Instant.now() }?.let { return@withLock it }
            val requestedAt = Instant.now()
            val reply = cloud.weatherRequest(owner, place)
            currentCoroutineContext().ensureActive()
            val forecast = parseWeather(reply, Instant.now(), requestedAt) ?: throw WeatherException(WeatherFailure.UNAVAILABLE)
            cloud.updateWeatherPreference(owner) {
                if (snapshot.value.place !== selected.place) throw WeatherException(WeatherFailure.LOCATION)
                publish(owner, requireNotNull(selected.place), forecast)
            }
            forecast
        }
    }

    private fun publish(owner: ConnectorScope, place: WeatherPlace, forecast: WeatherForecast?) {
        // Renaming the same area (for example Nearby to a named city) keeps the original cache window.
        val savedAt = if (forecast != null && forecast === snapshot.value.forecast) runCatching {
            Instant.parse(JSONObject(prefs.getString(WEATHER_PREFERENCE, null).orEmpty()).getString("savedAt"))
        }.getOrNull() else null
        val data = encodeWeatherPreference(owner.partition, place, forecast, savedAt ?: Instant.now())
        prefs.edit { putString(WEATHER_PREFERENCE, data) }
        if (!place.sameArea(snapshot.value.place)) retry = WeatherRetry()
        snapshot.value = WeatherState(true, place, forecast)
    }

    private suspend fun <T> scoped(
        fallback: WeatherFailure = WeatherFailure.UNAVAILABLE, block: suspend (ConnectorScope) -> T,
    ): T = coroutineScope {
        val owner = cloud.connectorScope.value
        if (!owner.signedIn) throw WeatherException(WeatherFailure.SIGN_IN)
        val guard = launch(start = CoroutineStart.UNDISPATCHED) {
            cloud.connectorScope.first { it !== owner }
            this@coroutineScope.cancel()
        }
        try {
            currentCoroutineContext().ensureActive()
            val value = block(owner)
            currentCoroutineContext().ensureActive()
            if (owner !== cloud.connectorScope.value) throw WeatherException(WeatherFailure.SIGN_IN)
            value
        } catch (e: CancellationException) {
            throw e
        } catch (e: WeatherException) {
            throw e
        } catch (e: CloudException) {
            throw WeatherException(when (e.status) {
                401, 403 -> WeatherFailure.SIGN_IN
                429 -> WeatherFailure.LIMITED
                else -> WeatherFailure.UNAVAILABLE
            })
        } catch (_: SecurityException) {
            throw WeatherException(if (fallback == WeatherFailure.LOCATION) WeatherFailure.PERMISSION else fallback)
        } catch (_: IOException) {
            throw WeatherException(WeatherFailure.NETWORK)
        } catch (_: Exception) {
            throw WeatherException(fallback)
        } finally { guard.cancel() }
    }

    companion object {
        @Volatile private var instance: WeatherRepository? = null
        fun get(context: Context): WeatherRepository = instance ?: synchronized(this) {
            instance ?: WeatherRepository(context.applicationContext).also { instance = it }
        }
    }
}
