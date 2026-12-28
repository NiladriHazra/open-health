package dev.watchtracker.wear

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToInt

/**
 * Foreground service that reads continuous heart rate (with beat-to-beat intervals), skin
 * temperature and wrist movement, summarises every five minutes, and hands the summaries to the
 * phone. In Overnight mode the sensors are only subscribed from 21:00 to 11:00.
 *
 * Skin temperature streams when the watch supports SKIN_TEMPERATURE_CONTINUOUS; otherwise it is
 * spot-read with SKIN_TEMPERATURE_ON_DEMAND every [SKIN_SPOT_MS] during sleep hours. Movement
 * comes from the SDK's ACCELEROMETER_CONTINUOUS when supported, else from Android's own
 * accelerometer at 10 Hz in batch mode.
 */
class SensorService : LifecycleService() {
    private var tracking: HealthTrackingService? = null
    private var connected = false
    private var hrTracker: HealthTracker? = null
    private var skinTracker: HealthTracker? = null
    private var accelTracker: HealthTracker? = null
    private var accelListener: SensorEventListener? = null
    private var skinSpot: Job? = null
    private var lastSkinSpot = 0L
    private var supported: Set<HealthTrackerType> = emptySet()
    /** After a tracker error, wait this long before subscribing again so the status stays readable. */
    private var retryAt = 0L
    private var ticker: Job? = null
    private val sending = Mutex()

    // The current window, filled from SDK callback threads.
    private val lock = Any()
    private var windowStart = 0L
    private val heartRates = ArrayList<Int>()
    private val ibis = ArrayList<Int?>()
    private val skinTemps = ArrayList<Double>()
    private val movement = MovementAccumulator()

    override fun onCreate() {
        super.onCreate()
        WearState.load(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP || !WearState.isEnabled(this)) {
            shutDown()
            return START_NOT_STICKY
        }
        if (!WearState.canTrack(this)) {
            WearState.setStatus("Needs permission", "Allow sensor access in Open Health on your watch")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        connect()
        if (ticker == null) {
            ticker = lifecycleScope.launch {
                while (isActive) {
                    tick()
                    delay(TICK_MS)
                }
            }
        } else {
            lifecycleScope.launch { tick() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        unsubscribe()
        runCatching { tracking?.disconnectService() }
        tracking = null
        connected = false
        super.onDestroy()
    }

    /** Applies the schedule, closes a finished window and retries the Health Platform connection. */
    private suspend fun tick() {
        if (tracking == null) connect()
        val active = WearState.isAllDay(this) || VitalsMath.inOvernightWindow(ZonedDateTime.now().toLocalTime())
        if (!connected) {
            closeWindowIfDue()
            return
        }
        if (active) {
            if (System.currentTimeMillis() >= retryAt) subscribe()
            maybeSpotSkin()
        } else {
            if (hrTracker != null) closeWindowIfDue(force = true)
            unsubscribe()
            WearState.setStatus("Waiting for 9 PM")
            scheduleWake()
            updateNotification()
        }
        closeWindowIfDue()
        if (System.currentTimeMillis() - WatchStatus.lastSent(this) >= WatchStatus.RESEND_MS) {
            withContext(Dispatchers.IO) { PhoneLink.sendStatus(this@SensorService) }
        }
    }

    /** Reads, logs and stores what the watch supports, and tells the phone when it changed. */
    private fun readCapabilities(service: HealthTrackingService) {
        val capability = runCatching { service.trackingCapability }.getOrNull()
        supported = runCatching { capability?.supportHealthTrackerTypes.orEmpty().toSet() }.getOrDefault(emptySet())
        val version = runCatching { capability?.version }.getOrNull()
        val changed = WatchStatus.saveCapabilities(this, supported.map { it.name }, version)
        if (changed || System.currentTimeMillis() - WatchStatus.lastSent(this) >= WatchStatus.RESEND_MS) {
            lifecycleScope.launch(Dispatchers.IO) { PhoneLink.sendStatus(this@SensorService) }
        }
    }

    private fun connect() {
        if (tracking != null) return
        WearState.setStatus("Connecting to Health Platform")
        lastFailure = null
        tracking = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() {
                connected = true
                tracking?.let { readCapabilities(it) }
                lifecycleScope.launch { tick() }
            }

            override fun onConnectionEnded() {
                connected = false
                hrTracker = null
                skinTracker = null
                accelTracker = null
                tracking = null
            }

            override fun onConnectionFailed(e: HealthTrackerException) {
                connected = false
                tracking = null
                lastFailure = e
                when (e.errorCode) {
                    HealthTrackerException.OLD_PLATFORM_VERSION ->
                        WearState.setStatus("Update Health Platform", "Tap Fix to open the store")
                    HealthTrackerException.PACKAGE_NOT_INSTALLED ->
                        WearState.setStatus("Health Platform not installed", "Tap Fix to install it")
                    else -> WearState.setStatus("Health Platform unavailable", e.message)
                }
                updateNotification()
            }
        }, applicationContext).also { it.connectService() }
    }

    private fun subscribe() {
        val service = tracking ?: return
        if (hrTracker == null) {
            if (supported.isEmpty()) readCapabilities(service)
            if (supported.isNotEmpty() && HealthTrackerType.HEART_RATE_CONTINUOUS !in supported) {
                WearState.setStatus("Heart rate tracking not supported")
                return
            }
            hrTracker = runCatching {
                service.getHealthTracker(HealthTrackerType.HEART_RATE_CONTINUOUS).also { it.setEventListener(heartListener) }
            }.onFailure { Log.w(TAG, "heart rate tracker", it) }.getOrNull() ?: return
            synchronized(lock) {
                windowStart = System.currentTimeMillis()
                ibis.add(null) // never join beats across a pause
            }
            if (skinAllowed() && HealthTrackerType.SKIN_TEMPERATURE_CONTINUOUS in supported) {
                skinTracker = runCatching {
                    service.getHealthTracker(HealthTrackerType.SKIN_TEMPERATURE_CONTINUOUS).also { it.setEventListener(skinListener) }
                }.onFailure { Log.w(TAG, "skin temperature tracker", it) }.getOrNull()
                Log.i(TAG, "skin temperature: continuous ${if (skinTracker != null) "on" else "failed"}")
            } else {
                Log.i(TAG, "skin temperature: ${if (skinAllowed()) "spot reads at night" else "not allowed"}")
            }
            startMovement(service)
        }
        WearState.setStatus(if (WearState.isAllDay(this)) "Collecting all day" else "Collecting overnight")
        cancelWake()
        updateNotification()
    }

    private fun unsubscribe() {
        runCatching { hrTracker?.unsetEventListener() }
        runCatching { skinTracker?.unsetEventListener() }
        runCatching { accelTracker?.unsetEventListener() }
        accelListener?.let { l -> runCatching { getSystemService(SensorManager::class.java).unregisterListener(l) } }
        skinSpot?.cancel()
        skinSpot = null
        hrTracker = null
        skinTracker = null
        accelTracker = null
        accelListener = null
    }

    private fun skinAllowed() =
        android.os.Build.VERSION.SDK_INT < 36 || WearState.granted(this, "android.permission.health.READ_SKIN_TEMPERATURE")

    /** Without continuous skin temperature: one on-demand reading every [SKIN_SPOT_MS] in sleep hours. */
    private fun maybeSpotSkin() {
        val service = tracking ?: return
        if (skinTracker != null || skinSpot != null || !skinAllowed()) return
        if (HealthTrackerType.SKIN_TEMPERATURE_ON_DEMAND !in supported) return
        if (!VitalsMath.inOvernightWindow(ZonedDateTime.now().toLocalTime())) return
        if (System.currentTimeMillis() - lastSkinSpot < SKIN_SPOT_MS) return
        lastSkinSpot = System.currentTimeMillis()
        skinSpot = lifecycleScope.launch {
            val tracker = runCatching { service.getHealthTracker(HealthTrackerType.SKIN_TEMPERATURE_ON_DEMAND) }
                .onFailure { Log.w(TAG, "skin spot tracker", it) }.getOrNull()
            if (tracker == null) { skinSpot = null; return@launch }
            val got = kotlinx.coroutines.CompletableDeferred<Double?>()
            tracker.setEventListener(object : HealthTracker.TrackerEventListener {
                override fun onDataReceived(points: List<DataPoint>) {
                    val value = points.firstNotNullOfOrNull { p ->
                        val status: Int? = p.getValue(ValueKey.SkinTemperatureSet.STATUS)
                        val temp: Float? = p.getValue(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)
                        temp?.toDouble()?.takeIf { status == 0 }
                    }
                    if (value != null) got.complete(value)
                }
                override fun onFlushCompleted() = Unit
                override fun onError(error: HealthTracker.TrackerError) { Log.w(TAG, "skin spot error $error"); got.complete(null) }
            })
            val value = kotlinx.coroutines.withTimeoutOrNull(SKIN_SPOT_TIMEOUT_MS) { got.await() }
            runCatching { tracker.unsetEventListener() }
            Log.i(TAG, "skin spot read: ${value ?: "none"}")
            if (value != null) synchronized(lock) { skinTemps += value }
            skinSpot = null
        }
    }

    /** Wrist movement: the SDK's accelerometer when supported, otherwise Android's at 10 Hz, batched. */
    private fun startMovement(service: HealthTrackingService) {
        if (accelTracker != null || accelListener != null) return
        if (HealthTrackerType.ACCELEROMETER_CONTINUOUS in supported) {
            accelTracker = runCatching {
                service.getHealthTracker(HealthTrackerType.ACCELEROMETER_CONTINUOUS).also { it.setEventListener(accelSdkListener) }
            }.onFailure { Log.w(TAG, "accelerometer tracker", it) }.getOrNull()
            if (accelTracker != null) { Log.i(TAG, "movement: SDK accelerometer"); return }
        }
        val manager = getSystemService(SensorManager::class.java) ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Event times are nanoseconds since boot; turn them into wall-clock milliseconds.
                val ms = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000
                synchronized(lock) { movement.add(ms, event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble()) }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager.registerListener(listener, sensor, ACCEL_PERIOD_US, ACCEL_LATENCY_US)) {
            accelListener = listener
            Log.i(TAG, "movement: Android accelerometer")
        }
    }

    private val accelSdkListener = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(points: List<DataPoint>) {
            val now = System.currentTimeMillis()
            synchronized(lock) {
                for (p in points) {
                    val x: Int = p.getValue(ValueKey.AccelerometerSet.ACCELEROMETER_X) ?: continue
                    val y: Int = p.getValue(ValueKey.AccelerometerSet.ACCELEROMETER_Y) ?: continue
                    val z: Int = p.getValue(ValueKey.AccelerometerSet.ACCELEROMETER_Z) ?: continue
                    val t = p.timestamp.takeIf { it in (now - 3_600_000)..(now + 60_000) } ?: now
                    movement.add(t, x.toDouble(), y.toDouble(), z.toDouble())
                }
            }
        }

        override fun onFlushCompleted() = Unit

        override fun onError(error: HealthTracker.TrackerError) {
            Log.w(TAG, "accelerometer error $error, using Android's instead")
            lifecycleScope.launch {
                runCatching { accelTracker?.unsetEventListener() }
                accelTracker = null
                supported = supported - HealthTrackerType.ACCELEROMETER_CONTINUOUS
                tracking?.let { startMovement(it) }
            }
        }
    }

    private val heartListener = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(points: List<DataPoint>) {
            var latest: Int? = null
            synchronized(lock) {
                for (p in points) {
                    val bpm: Int? = p.getValue(ValueKey.HeartRateSet.HEART_RATE)
                    val status: Int? = p.getValue(ValueKey.HeartRateSet.HEART_RATE_STATUS)
                    if (bpm != null && bpm > 0 && status == HR_STATUS_OK) {
                        heartRates += bpm
                        latest = bpm
                    }
                    val list: List<Int>? = p.getValue(ValueKey.HeartRateSet.IBI_LIST)
                    val statuses: List<Int>? = p.getValue(ValueKey.HeartRateSet.IBI_STATUS_LIST)
                    if (!list.isNullOrEmpty()) ibis += VitalsMath.cleanIbis(list, statuses.orEmpty())
                }
            }
            latest?.let { WearState.liveHeartRate(it) }
            lifecycleScope.launch { closeWindowIfDue() }
        }

        override fun onFlushCompleted() = Unit

        override fun onError(error: HealthTracker.TrackerError) = trackerError(error, heart = true)
    }

    private val skinListener = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(points: List<DataPoint>) {
            synchronized(lock) {
                for (p in points) {
                    val status: Int? = p.getValue(ValueKey.SkinTemperatureSet.STATUS)
                    val temp: Float? = p.getValue(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)
                    if (status == 0 && temp != null) skinTemps += temp.toDouble()
                }
            }
            if (skinTemps.size == 1) Log.i(TAG, "skin temperature streaming")
        }

        override fun onFlushCompleted() = Unit

        override fun onError(error: HealthTracker.TrackerError) = trackerError(error, heart = false)
    }

    /** Skin temperature is an extra: its errors drop that tracker but never block heart rate. */
    private fun trackerError(error: HealthTracker.TrackerError, heart: Boolean) {
        Log.w(TAG, "tracker error $error (heart=$heart)")
        lifecycleScope.launch {
            if (!heart) {
                runCatching { skinTracker?.unsetEventListener() }
                skinTracker = null
                return@launch
            }
            unsubscribe()
            retryAt = System.currentTimeMillis() + VitalsMath.WINDOW_MS
            when (error) {
                HealthTracker.TrackerError.SDK_POLICY_ERROR -> WearState.setStatus(
                    "Turn on Health Platform developer mode",
                    "Settings > Apps > Health Platform, tap the title 10 times",
                )
                HealthTracker.TrackerError.PERMISSION_ERROR ->
                    WearState.setStatus("Needs permission", "Allow sensor access in Open Health on your watch")
            }
            updateNotification()
        }
    }

    /** Summarises the current window once it is five minutes old (or now, when [force]d) and sends. */
    private suspend fun closeWindowIfDue(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val summary = synchronized(lock) {
            if (windowStart == 0L) {
                windowStart = now
                null
            } else if (force || now - windowStart >= VitalsMath.WINDOW_MS) {
                VitalsMath.summarise(windowStart, heartRates.toList(), ibis.toList(), skinTemps.toList(), movement.summary()).also {
                    heartRates.clear()
                    ibis.clear()
                    skinTemps.clear()
                    movement.clear()
                    windowStart = now
                }
            } else {
                return
            }
        }
        if (!sending.tryLock()) return
        val wake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OpenWatch:send")
        try {
            wake.acquire(SEND_WAKE_MS)
            withContext(Dispatchers.IO) {
                summary?.let {
                    Log.i(TAG, "window: hr=${it.hr?.roundToInt()} rmssd=${it.rmssd?.roundToInt()} sdnn=${it.sdnn?.roundToInt()} skin=${it.skin} mv=${it.mv} still=${it.still}/${it.am}")
                    VitalsBuffer.append(this@SensorService, it)
                    WearState.recordReading(this@SensorService, it.hr?.roundToInt(), it.rmssd?.roundToInt())
                }
                // Anything not delivered stays buffered and is retried after the next window.
                PhoneLink.flush(this@SensorService)
                WearState.setPending(VitalsBuffer.size(this@SensorService))
            }
        } finally {
            if (wake.isHeld) wake.release()
            sending.unlock()
        }
    }

    private fun goForeground(): Boolean {
        ensureChannel()
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            true
        } catch (e: Exception) {
            Log.w(TAG, "startForeground", e)
            WearState.setStatus("Needs permission", "Allow sensor access in Open Health on your watch")
            false
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_heart)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(WearState.ui.value.status)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
    }

    private fun updateNotification() {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification()) }
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.channel_tracking), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    /** Wakes the service at 21:00, in case the minute ticker was held back by doze. */
    private fun scheduleWake() {
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        var start = LocalDate.now(zone).atTime(VitalsMath.NIGHT_START).atZone(zone)
        if (!start.isAfter(now)) start = start.plusDays(1)
        getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, start.toInstant().toEpochMilli(), wakeIntent())
    }

    private fun cancelWake() = getSystemService(AlarmManager::class.java).cancel(wakeIntent())

    private fun wakeIntent(): PendingIntent = PendingIntent.getService(
        this, 1, Intent(this, SensorService::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun shutDown() {
        lifecycleScope.launch {
            if (hrTracker != null) closeWindowIfDue(force = true)
            unsubscribe()
            cancelWake()
            runCatching { tracking?.disconnectService() }
            tracking = null
            connected = false
            WearState.setStatus("Off")
            ServiceCompat.stopForeground(this@SensorService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    companion object {
        private const val TAG = "OpenWatch"
        private const val CHANNEL = "tracking"
        private const val NOTIFICATION_ID = 1
        private const val TICK_MS = 60_000L
        private const val SEND_WAKE_MS = 30_000L
        /** HEART_RATE_STATUS for a good reading. */
        private const val HR_STATUS_OK = 1
        private const val ACTION_TICK = "dev.watchtracker.wear.TICK"
        private const val SKIN_SPOT_MS = 10 * 60_000L
        private const val SKIN_SPOT_TIMEOUT_MS = 30_000L
        private const val ACCEL_PERIOD_US = 100_000
        private const val ACCEL_LATENCY_US = 60_000_000
        private const val ACTION_STOP = "dev.watchtracker.wear.STOP"

        /** The last connection failure, so the screen can offer Samsung's own fix (install or update). */
        @Volatile
        var lastFailure: HealthTrackerException? = null
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, SensorService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, SensorService::class.java).setAction(ACTION_STOP))
        }
    }
}
