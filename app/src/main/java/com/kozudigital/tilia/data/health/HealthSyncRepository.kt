package com.kozudigital.tilia.data.health

import android.util.Log
import com.kozudigital.tilia.data.db.MetricReadingDao
import com.kozudigital.tilia.data.db.MetricReadingEntity
import com.kozudigital.tilia.data.db.SyncStateDao
import com.kozudigital.tilia.data.db.SyncStateEntity
import com.kozudigital.tilia.data.db.agg
import com.kozudigital.tilia.domain.contract.HealthSyncRepository as HealthSyncRepositoryContract
import com.kozudigital.tilia.domain.mapper.Mappers
import com.kozudigital.tilia.domain.model.DashboardData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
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
        val avail = manager.isAvailable()
        Log.i(TAG, "sync() start — availability=$avail, metrics=${metrics.size}")
        if (avail != HealthConnectManager.Availability.Installed) {
            _state.value = SyncState.HealthConnectUnavailable
            return _state.value
        }
        if (!manager.hasAllPermissions()) {
            Log.w(TAG, "sync() missing permissions")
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

                Log.d(TAG, "sync() ${metric.name}: ${points.size} points since $start")

                if (points.isEmpty()) {
                    syncDao.upsert(SyncStateEntity(metric.name, now.toEpochMilli(), 0))
                    return@forEachIndexed
                }

                readingsDao.upsertAll(points.map { it.toEntity() })
                syncDao.upsert(SyncStateEntity(metric.name, now.toEpochMilli(), points.size))
                total += points.size
            } catch (t: Throwable) {
                Log.e(TAG, "sync() ${metric.name} failed", t)
                _state.value = SyncState.Error(t, metric)
                // continue — fail-open per metric
            }
        }

        Log.i(TAG, "sync() done — total=$total")
        _state.value = SyncState.Success(now.toEpochMilli(), total)
        return _state.value
    }

    // ---------------- Contract implementation ----------------

    override fun observeDashboard(): Flow<DashboardData> =
        syncDao.observeLastSync().flatMapLatest { lastSync ->
            flow { emit(buildDashboardFromDb(lastSync)) }
        }

    private suspend fun buildDashboardFromDb(lastSync: Long?): DashboardData {
        val now = Instant.now().toEpochMilli()
        val dayMs = 86_400_000L
        val snapshots = HealthMetric.all().mapNotNull { metric ->
            // LATEST metrics (weight / body fat / lean mass / VO2max) are recorded
            // sporadically — weekly or monthly — so a strict 24-hour window yields
            // null and the card vanishes from the dashboard. Widen the "current"
            // window to 60 days for LATEST metrics so the most-recent reading
            // always surfaces.
            val currentWindowDays = when (metric.aggregation) {
                HealthMetric.Aggregation.LATEST -> 60L
                else -> 1L
            }
            val current = readingsDao.agg(
                metric,
                metric.aggregation,
                now - dayMs * currentWindowDays,
                now,
            )
            val avg28 = readingsDao.agg(metric, metric.aggregation, now - dayMs * 28, now - dayMs)
            if (current == null && avg28 == null) return@mapNotNull null
            // Sparkline bucketing — per-day for SUM/AVG, per-week for LATEST so the
            // curve isn't a zero-filled sawtooth when readings are weekly.
            val sparkBuckets = 14
            val bucketDays = when (metric.aggregation) {
                HealthMetric.Aggregation.LATEST -> 14L
                else -> 1L
            }
            val bucketRanges = (0 until sparkBuckets).map { i ->
                val start = now - dayMs * bucketDays * (sparkBuckets - i)
                start to start + dayMs * bucketDays
            }
            val spark = bucketRanges.map { (s, e) ->
                readingsDao.agg(metric, metric.aggregation, s, e) ?: 0.0
            }
            // Range bars only make sense for AVG metrics (HR, HRV, SpO₂,
            // breathing rate, body temp). For SUM (steps/calories) and LATEST
            // (weight) per-bucket min/max is either the same value or
            // meaningless, so we skip it and let the card fall back to a
            // plain line+dots sparkline.
            val (dailyLow, dailyHigh) = if (metric.aggregation == HealthMetric.Aggregation.AVG) {
                val lows = bucketRanges.map { (s, e) -> readingsDao.min(metric.name, s, e) ?: 0.0 }
                val highs = bucketRanges.map { (s, e) -> readingsDao.max(metric.name, s, e) ?: 0.0 }
                lows to highs
            } else null to null
            val currentVal = current ?: return@mapNotNull null
            val vsAvg = avg28?.takeIf { it != 0.0 }?.let { (currentVal - it) / it }
            metric to Mappers.MetricSnapshotInput(
                currentValue = currentVal,
                sparkline = spark,
                vsAverage = vsAvg,
                dailyLow = dailyLow,
                dailyHigh = dailyHigh,
            )
        }.toMap()
        Log.d(TAG, "buildDashboardFromDb: ${snapshots.size} metrics, lastSync=$lastSync")
        return Mappers.buildDashboard(
            perMetricLatest = snapshots,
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

    companion object { private const val TAG = "PaionSync" }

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
