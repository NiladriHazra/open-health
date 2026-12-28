package dev.watchtracker.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

data class SourceStamp(val stream: String, val origin: String, val lastMs: Long)

@Dao
interface HealthDao {
    /** Package and last recorded time only. Do not materialize a year of individual readings. */
    @Query("""
        SELECT 'HEART' AS stream, origin, MAX(timeMs) AS lastMs FROM hr_sample GROUP BY origin
        UNION ALL SELECT 'SLEEP', origin, MAX(endMs) FROM sleep_session GROUP BY origin
        UNION ALL SELECT 'WORKOUTS', origin, MAX(endMs) FROM workout GROUP BY origin
        UNION ALL SELECT kind, origin, MAX(timeMs) FROM point_metric GROUP BY kind, origin
    """)
    suspend fun sourceStamps(): List<SourceStamp>

    @Query("SELECT * FROM interval_metric WHERE kind = 'TOTAL_KCAL' AND endMs > :fromMs AND startMs < :toMs")
    suspend fun totalIntervals(fromMs: Long, toMs: Long): List<IntervalEntity>


    // ---- Reads: one indexed range query per table. Every app's rows come back; the source
    // policy picks between them in memory, so changing preferences never needs a re-read. ----

    @Query("SELECT * FROM hr_sample WHERE recordEndMs > :fromMs AND recordStartMs < :toMs ORDER BY timeMs, recordId")
    suspend fun heartRate(fromMs: Long, toMs: Long): List<HrSampleEntity>

    @Query("SELECT * FROM sleep_session WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun sleep(fromMs: Long, toMs: Long): List<SleepEntity>

    @Query("SELECT * FROM workout WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun workouts(fromMs: Long, toMs: Long): List<WorkoutEntity>

    @Query("SELECT * FROM point_metric WHERE kind IN (:kinds) AND timeMs >= :fromMs AND timeMs < :toMs ORDER BY timeMs")
    suspend fun points(kinds: List<PointKind>, fromMs: Long, toMs: Long): List<PointEntity>

    @Query("SELECT * FROM interval_metric WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun intervals(fromMs: Long, toMs: Long): List<IntervalEntity>

    @Query("SELECT * FROM series_sample WHERE timeMs >= :fromMs AND timeMs < :toMs ORDER BY timeMs")
    suspend fun series(fromMs: Long, toMs: Long): List<SeriesEntity>

    @Query("SELECT * FROM daily_activity WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay")
    suspend fun activity(fromDay: Long, toDay: Long): List<DailyActivityEntity>

    @Query("SELECT * FROM workout_route WHERE workoutId = :workoutId")
    suspend fun route(workoutId: String): RouteEntity?

    // ---- Writes. ----

    @Upsert suspend fun upsertHeartRate(rows: List<HrSampleEntity>)

    @Upsert suspend fun upsertSleep(rows: List<SleepEntity>)

    @Upsert suspend fun upsertWorkouts(rows: List<WorkoutEntity>)

    @Upsert suspend fun upsertRoutes(rows: List<RouteEntity>)

    @Upsert suspend fun upsertPoints(rows: List<PointEntity>)

    @Upsert suspend fun upsertIntervals(rows: List<IntervalEntity>)

    @Upsert suspend fun upsertSeries(rows: List<SeriesEntity>)

    @Upsert suspend fun upsertActivity(rows: List<DailyActivityEntity>)

    @Query("DELETE FROM hr_sample WHERE recordId IN (:ids)")
    suspend fun deleteHeartRate(ids: List<String>)

    @Query("DELETE FROM sleep_session WHERE id IN (:ids)")
    suspend fun deleteSleep(ids: List<String>)

    @Query("DELETE FROM workout WHERE id IN (:ids)")
    suspend fun deleteWorkouts(ids: List<String>)

    @Query("DELETE FROM workout_route WHERE workoutId IN (:ids)")
    suspend fun deleteRoutes(ids: List<String>)

    @Query("DELETE FROM point_metric WHERE id IN (:ids)")
    suspend fun deletePoints(ids: List<String>)

    @Query("DELETE FROM interval_metric WHERE id IN (:ids)")
    suspend fun deleteIntervals(ids: List<String>)

    @Query("DELETE FROM series_sample WHERE recordId IN (:ids)")
    suspend fun deleteSeries(ids: List<String>)

    /** Replaces the given days' aggregates (all apps) before fresh ones are written. */
    @Query("DELETE FROM daily_activity WHERE epochDay BETWEEN :fromDay AND :toDay")
    suspend fun deleteActivity(fromDay: Long, toDay: Long)

    /**
     * Which of [ids] are cached records that never feed daily totals (heart rate, sleep, workouts,
     * readings, workout series). A deleted id not among them may have been steps, calories,
     * distance, food or water, so the days' totals must be read again.
     */
    @Query(
        "SELECT recordId FROM hr_sample WHERE recordId IN (:ids) UNION SELECT id FROM sleep_session WHERE id IN (:ids) " +
            "UNION SELECT id FROM workout WHERE id IN (:ids) UNION SELECT id FROM point_metric WHERE id IN (:ids) " +
            "UNION SELECT recordId FROM series_sample WHERE recordId IN (:ids)",
    )
    suspend fun idsOutsideTotals(ids: List<String>): List<String>

    /** Like [deleteActivity] but keeps the rows of [keep] (apps whose fresh aggregate failed, so their last figures stay). */
    @Query("DELETE FROM daily_activity WHERE epochDay BETWEEN :fromDay AND :toDay AND origin NOT IN (:keep)")
    suspend fun deleteActivityExcept(fromDay: Long, toDay: Long, keep: List<String>)

    @Query("DELETE FROM hr_sample WHERE recordEndMs < :beforeMs")
    suspend fun pruneHeartRate(beforeMs: Long)

    @Query("DELETE FROM sleep_session WHERE endMs < :beforeMs")
    suspend fun pruneSleep(beforeMs: Long)

    @Query("DELETE FROM workout_route WHERE workoutId IN (SELECT id FROM workout WHERE endMs < :beforeMs)")
    suspend fun pruneRoutes(beforeMs: Long)

    @Query("DELETE FROM workout WHERE endMs < :beforeMs")
    suspend fun pruneWorkouts(beforeMs: Long)

    @Query("DELETE FROM point_metric WHERE timeMs < :beforeMs")
    suspend fun prunePoints(beforeMs: Long)

    @Query("DELETE FROM interval_metric WHERE endMs < :beforeMs")
    suspend fun pruneIntervals(beforeMs: Long)

    @Query("DELETE FROM series_sample WHERE timeMs < :beforeMs")
    suspend fun pruneSeries(beforeMs: Long)

    @Query("DELETE FROM daily_activity WHERE epochDay < :beforeDay")
    suspend fun pruneActivity(beforeDay: Long)

    @Query("DELETE FROM hr_sample")
    suspend fun clearHeartRate()

    @Query("DELETE FROM sleep_session")
    suspend fun clearSleep()

    @Query("DELETE FROM workout")
    suspend fun clearWorkouts()

    @Query("DELETE FROM workout_route")
    suspend fun clearRoutes()

    @Query("DELETE FROM point_metric")
    suspend fun clearPoints()

    @Query("DELETE FROM interval_metric")
    suspend fun clearIntervals()

    @Query("DELETE FROM series_sample")
    suspend fun clearSeries()

    @Query("DELETE FROM daily_activity")
    suspend fun clearActivity()

    // ---- Sync bookkeeping. ----

    @Query("SELECT * FROM sync_state")
    suspend fun state(): List<SyncStateEntity>

    @Upsert suspend fun putState(rows: List<SyncStateEntity>)

    @Query("DELETE FROM sync_state")
    suspend fun clearState()
}
