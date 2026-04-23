package com.kozudigital.tilia.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface InsightDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: InsightEntity)

    @Query("SELECT * FROM insights WHERE expiresAt > :now ORDER BY generatedAt DESC LIMIT :limit")
    fun observeActive(now: Long, limit: Int = 20): Flow<List<InsightEntity>>

    @Query("SELECT * FROM insights WHERE id = :id")
    suspend fun getById(id: String): InsightEntity?

    @Query("DELETE FROM insights WHERE expiresAt <= :now")
    suspend fun pruneExpired(now: Long): Int

    @Query("DELETE FROM insights")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InsightEntity)

    @Query("SELECT * FROM insights ORDER BY generatedAt DESC LIMIT :limit")
    fun observeAll(limit: Int = 50): Flow<List<InsightEntity>>

    @Query("DELETE FROM insights WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MetricReadingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<MetricReadingEntity>)

    /** Alias used by [HealthSyncRepository]. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MetricReadingEntity>)

    @Query("""
        SELECT * FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
        ORDER BY ts ASC
    """)
    suspend fun readingsInRange(metric: String, start: Long, end: Long): List<MetricReadingEntity>

    @Query("""
        SELECT * FROM metric_readings
        WHERE metric = :metric
        ORDER BY ts ASC
    """)
    suspend fun rangeByMetric(metric: String): List<MetricReadingEntity>

    @Query("""
        SELECT AVG(value) FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
    """)
    suspend fun avg(metric: String, start: Long, end: Long): Double?

    @Query("""
        SELECT SUM(value) FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
    """)
    suspend fun sum(metric: String, start: Long, end: Long): Double?

    @Query("""
        SELECT MIN(value) FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
    """)
    suspend fun min(metric: String, start: Long, end: Long): Double?

    @Query("""
        SELECT MAX(value) FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
    """)
    suspend fun max(metric: String, start: Long, end: Long): Double?

    @Query("""
        SELECT COUNT(*) FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
    """)
    suspend fun count(metric: String, start: Long, end: Long): Int

    @Query("""
        SELECT unit FROM metric_readings
        WHERE metric = :metric
        ORDER BY ts DESC LIMIT 1
    """)
    suspend fun latestUnit(metric: String): String?

    @Query("""
        SELECT value FROM metric_readings
        WHERE metric = :metric AND ts >= :start AND ts < :end
        ORDER BY ts DESC LIMIT 1
    """)
    suspend fun latest(metric: String, start: Long, end: Long): Double?
}

@Dao
interface AnalysisArtifactDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AnalysisArtifactEntity)

    @Query("""
        SELECT * FROM analysis_artifacts
        WHERE kind = 'correlation'
          AND ((keyA = :a AND keyB = :b) OR (keyA = :b AND keyB = :a))
        ORDER BY computedAt DESC LIMIT 1
    """)
    suspend fun findCorrelation(a: String, b: String): AnalysisArtifactEntity?

    @Query("""
        SELECT * FROM analysis_artifacts
        WHERE kind = 'trend' AND keyA = :metric
        ORDER BY computedAt DESC LIMIT 1
    """)
    suspend fun findTrend(metric: String): AnalysisArtifactEntity?
}

@Dao
interface SyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncStateEntity)

    @Query("SELECT lastSyncMillis FROM sync_state WHERE metric = :metric")
    suspend fun lastSync(metric: String): Long?

    @Query("SELECT * FROM sync_state")
    suspend fun all(): List<SyncStateEntity>

    @Query("SELECT MAX(lastSyncMillis) FROM sync_state")
    fun observeLastSync(): Flow<Long?>
}

@Dao
interface AnalysisSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AnalysisSnapshotEntity)

    @Query("SELECT * FROM analysis_snapshots ORDER BY generatedAtMillis DESC LIMIT 1")
    suspend fun latest(): AnalysisSnapshotEntity?

    @Query("SELECT * FROM analysis_snapshots ORDER BY generatedAtMillis DESC LIMIT 1")
    fun observeLatest(): Flow<AnalysisSnapshotEntity?>
}
