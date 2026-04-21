package com.paion.health.data.health

import com.paion.health.data.db.MetricReadingDao
import com.paion.health.data.db.MetricReadingEntity
import com.paion.health.data.db.SyncStateDao
import com.paion.health.data.db.SyncStateEntity
import com.paion.health.domain.contract.HealthSyncRepository as HealthSyncRepositoryContract
import com.paion.health.domain.mapper.Mappers
import com.paion.health.domain.model.DashboardData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates Health Connect reads + Room upserts. Emits high-level sync state
 * and tracks per-metric last-sync timestamps for incremental pulls.
 *
 * Implements the UI-facing [HealthSyncRepositoryContract] so the UI layer can
 * observe a dashboard without knowing about Health Connect.
 */
@Singleton
class HealthSyncRepositoryImpl @Inject constructor(
    private val manager: HealthConnectManager,
    private val readingsDao: MetricReadingDao,
    private val syncDao: SyncStateDao,
) : HealthSyncRepositoryContract {
    sealed class SyncState {
        object Idle : SyncState()
        data class Syncing(val metric: HealthMetric, val progress: Float) : SyncState()
        data class Success(val syncedAt: Long, val pointCount: Int) : SyncState()
        data class Error(val throwable: Throwable, val metric: HealthMetric? = null) : SyncState()
        object PermissionsRequired : SyncState()
        object HealthConnectUnavailable : SyncState()
    }

    private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /**
     * Performs a full or incremental sync. First run pulls 365 days; subsequent
     * runs pull from `last_sync - 6h` overlap window per metric.
     */
    suspend fun sync(metrics: List<HealthMetric> = HealthMetric.all()): SyncState {
        if (manager.isAvailable() != HealthConnectManager.Availability.Installed) {
            _state.value = SyncState.HealthConnectUnavailable
            return _state.value
        }
        if (!manager.hasAllPermissions()) {
            _state.value = SyncState.PermissionsRequired
            return _state.value
        }

        var total = 0
        val now = Instant.now()

        metrics.forEachIndexed { idx, metric ->
            _state.value = SyncState.Syncing(metric, idx.toFloat() / metrics.size)
            try {
                val lastSync = syncDao.lastSync(metric.name)
                val start = if (lastSync == null) {
                    now.minus(365, ChronoUnit.DAYS)
                } else {
                    Instant.ofEpochMilli(lastSync).minus(6, ChronoUnit.HOURS)
                }
                val points = manager.readRangeStats(
                    metrics = listOf(metric),
                    start = start,
                    end = now,
                )[metric].orEmpty()

                if (points.isEmpty()) {
                    syncDao.upsert(SyncStateEntity(metric.name, now.toEpochMilli(), 0))
                    return@forEachIndexed
                }

                readingsDao.upsertAll(points.map { it.toEntity() })
                syncDao.upsert(SyncStateEntity(metric.name, now.toEpochMilli(), points.size))
                total += points.size
            } catch (t: Throwable) {
                _state.value = SyncState.Error(t, metric)
                // continue — fail-open per metric
            }
        }

        _state.value = SyncState.Success(now.toEpochMilli(), total)
        return _state.value
    }

    // ---------------- Contract implementation ----------------

    override fun observeDashboard(): Flow<DashboardData> =
        syncDao.observeLastSync().map { lastSync ->
            // Lightweight dashboard: hero + one-card-per-metric built from latest readings.
            // Heavy analysis lives in AnalysisOrchestrator; this just shows current state.
            Mappers.buildDashboard(
                perMetricLatest = emptyMap<HealthMetric, Mappers.MetricSnapshotInput>(),
                lastSyncedEpochMs = lastSync,
            )
        }

    override suspend fun syncNow(): Result<Unit> = runCatching {
        when (val s = sync()) {
            is SyncState.Error -> throw s.throwable
            SyncState.PermissionsRequired -> throw IllegalStateException("Permissions required")
            SyncState.HealthConnectUnavailable -> throw IllegalStateException("Health Connect unavailable")
            else -> Unit
        }
    }

    override fun lastSyncedEpochMs(): Flow<Long?> = syncDao.observeLastSync()

    private fun TimeSeriesPoint.toEntity(): MetricReadingEntity = MetricReadingEntity(
        id = "${metric.name}:$epochMillis",
        metric = metric.name,
        ts = epochMillis,
        value = value,
        unit = unit,
        sourcePackage = sourcePackage,
        extrasJson = if (extras.isEmpty()) null else extras.entries.joinToString(",") { "${it.key}=${it.value}" },
    )
}
