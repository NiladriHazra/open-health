package dev.watchtracker.data.workout

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "routine")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val notes: String = "",
    val createdAt: Long,
)

@Entity(
    tableName = "routine_item",
    primaryKeys = ["routineId", "position"],
    foreignKeys = [ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.CASCADE)],
)
data class RoutineItemEntity(
    val routineId: Long,
    val position: Int,
    val exerciseId: String,
    val sets: Int,
    val reps: Int,
    val restSec: Int,
    /** Starting weight for the routine; 0 lets past sessions decide. */
    @androidx.room.ColumnInfo(defaultValue = "0") val weightKg: Double = 0.0,
    val supersetId: Int? = null,
    val targets: String? = null,
)

@Entity(tableName = "session", indices = [Index("startMs")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startMs: Long,
    val endMs: Long?,
    val routineId: Long?,
    val notes: String = "",
    val activeMs: Long? = null,
    val effort: Int? = null,
)

@Entity(
    tableName = "logged_set",
    indices = [Index("sessionId"), Index("exerciseId")],
    foreignKeys = [ForeignKey(entity = SessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
)
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val position: Int,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double?,
    val warmup: Boolean,
    val done: Boolean,
    val setType: String? = null,
    val timedRestSec: Int? = null,
    val supersetId: Int? = null,
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM routine ORDER BY createdAt DESC")
    fun routines(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routine_item ORDER BY routineId, position")
    fun routineItems(): Flow<List<RoutineItemEntity>>

    @Insert
    suspend fun insertRoutine(routine: RoutineEntity): Long

    @Insert
    suspend fun insertRoutineItems(items: List<RoutineItemEntity>)

    @Query("DELETE FROM routine WHERE id = :id")
    suspend fun deleteRoutine(id: Long)

    @Query("DELETE FROM routine_item WHERE routineId = :id")
    suspend fun clearRoutineItems(id: Long)

    @Query("UPDATE routine SET name = :name WHERE id = :id")
    suspend fun renameRoutine(id: Long, name: String)

    @Transaction
    suspend fun createRoutine(routine: RoutineEntity, items: List<RoutineItemEntity>): Long {
        val id = insertRoutine(routine)
        insertRoutineItems(items.map { it.copy(routineId = id) })
        return id
    }

    @Transaction
    suspend fun replaceRoutine(id: Long, name: String, items: List<RoutineItemEntity>) {
        renameRoutine(id, name)
        clearRoutineItems(id)
        insertRoutineItems(items)
    }

    @Query("SELECT * FROM session WHERE endMs IS NOT NULL ORDER BY startMs DESC")
    fun sessions(): Flow<List<SessionEntity>>

    @Query("SELECT logged_set.* FROM logged_set JOIN session ON session.id = logged_set.sessionId WHERE session.endMs IS NOT NULL ORDER BY sessionId, position, setIndex")
    fun sets(): Flow<List<SetEntity>>

    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Insert
    suspend fun insertSets(sets: List<SetEntity>)

    @Transaction
    suspend fun saveSession(session: SessionEntity, sets: List<SetEntity>): Long {
        val id = insertSession(session)
        insertSets(sets.map { it.copy(sessionId = id) })
        return id
    }

    @Query("DELETE FROM session WHERE id = :id")
    suspend fun deleteSession(id: Long)
}

@Database(entities = [RoutineEntity::class, RoutineItemEntity::class, SessionEntity::class, SetEntity::class], version = 6, exportSchema = true)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun dao(): WorkoutDao

    companion object {
        @Volatile private var instance: WorkoutDatabase? = null

        /** Version 2: routines remember a starting weight per exercise. */
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE routine_item ADD COLUMN weightKg REAL NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE routine_item ADD COLUMN supersetId INTEGER")
                db.execSQL("ALTER TABLE logged_set ADD COLUMN supersetId INTEGER")
            }
        }

        internal val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE routine_item ADD COLUMN targets TEXT")
                db.execSQL("ALTER TABLE logged_set ADD COLUMN setType TEXT")
            }
        }

        internal val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE session ADD COLUMN activeMs INTEGER")
                db.execSQL("ALTER TABLE session ADD COLUMN effort INTEGER")
            }
        }

        internal val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE logged_set ADD COLUMN timedRestSec INTEGER")
            }
        }

        fun get(context: Context): WorkoutDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, WorkoutDatabase::class.java, "workouts.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
                .also { instance = it }
        }
    }
}
