package dev.watchtracker.data.food

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.NutritionRecord
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.auth.GoogleAccount
import dev.watchtracker.data.cloud.cloudPrefsName
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

internal enum class CopyAccess { CHECKING, UNAVAILABLE, DENIED, GRANTED }
internal enum class CopyResult { SAVED, REMOVED, CHANGED, NO_PERMISSION, UNCONFIRMED }

/** Fail closed if a stale screen reviews an item which was changed, deleted or duplicated. */
internal fun List<FoodEntry>.matchesReviewedFood(reviewed: FoodEntry): Boolean =
    singleOrNull { it.id == reviewed.id } == reviewed

/** This is a local receipt, never evidence that a copy still exists in Health Connect. */
internal data class CopyReceipt(val version: Long = 0, val pending: Boolean = false, val blocked: Boolean = false) {
    val canRemove get() = version > 0 && !blocked

    fun next(now: Long): CopyReceipt {
        require(!blocked && version < Long.MAX_VALUE)
        return CopyReceipt(maxOf(version + 1, now), pending = true)
    }

    fun encode(owner: String) = "$owner:$version:$pending"

    companion object {
        fun read(value: String?, owner: String): CopyReceipt {
            val parts = value?.split(':') ?: return CopyReceipt()
            if (parts.size == 3 && parts.first() == owner) {
                val version = parts[1].toLongOrNull()
                val pending = parts[2].toBooleanStrictOrNull()
                if (version != null && version > 0 && pending != null) return CopyReceipt(version, pending)
            }
            return CopyReceipt(blocked = true)
        }
    }
}

/** One foreground action only. No food listener, background queue, import or automatic retry. */
internal class NutritionCopyStore(
    context: Context,
    private val accounts: AccountStore,
    private val account: GoogleAccount?,
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(cloudPrefsName("nutrition_copies"), Context.MODE_PRIVATE)
    // FoodStore is device-wide. A different profile must not inherit consent or manage another profile's copy.
    private val owner = account?.sub?.let { copyKey("profile:$it") } ?: "device"

    fun current(): Boolean = accounts.account.value === account && accounts.load()?.sub == account?.sub

    fun options() = CopyOptions(
        enabled = prefs.getBoolean("$owner.enabled", false),
        macros = prefs.getBoolean("$owner.macros", true),
        micros = prefs.getBoolean("$owner.micros", false),
    )

    fun set(options: CopyOptions) {
        if (!current()) return
        prefs.edit().putBoolean("$owner.enabled", options.enabled)
            .putBoolean("$owner.macros", options.macros).putBoolean("$owner.micros", options.micros).apply()
    }

    fun receipt(entry: FoodEntry): CopyReceipt {
        val id = foodCopyId(entry.id) ?: return CopyReceipt(blocked = true)
        return CopyReceipt.read(prefs.getString(id, null), owner)
    }

    suspend fun access(): CopyAccess = try {
        if (HealthConnectSource.sdkStatus(app) != HealthConnectClient.SDK_AVAILABLE) CopyAccess.UNAVAILABLE
        else if (permission in HealthConnectSource(app).grantedPermissions()) CopyAccess.GRANTED else CopyAccess.DENIED
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        CopyAccess.UNAVAILABLE
    }

    /** Never queue a second tap behind a write. Recheck the reviewed item after every suspension. */
    suspend fun confirm(
        entry: FoodEntry,
        zone: ZoneId,
        reviewed: CopyOptions,
        prior: CopyReceipt,
        remove: Boolean,
        foreground: () -> Boolean,
    ): CopyResult {
        val id = foodCopyId(entry.id) ?: return CopyResult.CHANGED
        if (!reviewed.enabled || prior.blocked || (remove && !prior.canRemove) || !lock.tryLock()) return CopyResult.CHANGED
        try {
            fun valid() = foreground() && current() && options() == reviewed &&
                FoodStore(app).all().matchesReviewedFood(entry)
            if (!valid() || prior != receipt(entry)) return CopyResult.CHANGED
            if (access() != CopyAccess.GRANTED) return CopyResult.NO_PERMISSION
            currentCoroutineContext().ensureActive()
            if (!valid() || prior != receipt(entry)) return CopyResult.CHANGED
            val client = HealthConnectClient.getOrCreate(app)
            if (remove) {
                client.deleteRecords(NutritionRecord::class, emptyList(), listOf(id))
                withContext(Dispatchers.IO) { check(prefs.edit().remove(id).commit()) }
                return CopyResult.REMOVED
            }

            val copy = entry.nutritionCopy(reviewed) ?: return CopyResult.CHANGED
            if (copy.time >= Instant.now()) return CopyResult.CHANGED
            val next = prior.next(System.currentTimeMillis())
            val record = copy.record(next.version, zone)
            // Persist the ID and revision before IPC. A cancelled call can still have reached the provider.
            withContext(Dispatchers.IO) { check(prefs.edit().putString(id, next.encode(owner)).commit()) }
            currentCoroutineContext().ensureActive()
            if (!valid() || next != receipt(entry)) return CopyResult.CHANGED
            val ids = client.insertRecords(listOf(record)).recordIdsList
            if (ids.singleOrNull().isNullOrBlank()) return CopyResult.UNCONFIRMED
            withContext(Dispatchers.IO) {
                check(prefs.edit().putString(id, next.copy(pending = false).encode(owner)).commit())
            }
            return CopyResult.SAVED
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            return CopyResult.NO_PERMISSION
        } catch (_: Exception) {
            return CopyResult.UNCONFIRMED
        } finally {
            lock.unlock()
        }
    }

    companion object {
        val permission: String get() = HealthPermission.getWritePermission(NutritionRecord::class)
        private val lock = Mutex()
    }
}
