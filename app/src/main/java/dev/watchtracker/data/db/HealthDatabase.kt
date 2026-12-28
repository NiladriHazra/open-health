package dev.watchtracker.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/** On-device mirror of the Health Connect records the app scores, so screens open instantly. */
@Database(
    entities = [
        HrSampleEntity::class,
        SleepEntity::class,
        WorkoutEntity::class,
        RouteEntity::class,
        PointEntity::class,
        IntervalEntity::class,
        SeriesEntity::class,
        DailyActivityEntity::class,
        SyncStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class HealthDatabase : RoomDatabase() {
    abstract fun dao(): HealthDao

    companion object {
        @Volatile private var instance: HealthDatabase? = null

        fun get(context: Context): HealthDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, HealthDatabase::class.java, "health-cache.db")
                // It's a cache of Health Connect: on a schema change, rebuild it rather than migrate.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
                .also { instance = it }
        }
    }
}
