package com.kozudigital.tilia.data.health

import com.kozudigital.tilia.analysis.AnalysisInput
import com.kozudigital.tilia.analysis.AnalysisOutput
import com.kozudigital.tilia.analysis.MetricSeries
import com.kozudigital.tilia.analysis.RustBridge
import com.kozudigital.tilia.analysis.TimeSeriesPoint as AnalysisTimeSeriesPoint
import com.kozudigital.tilia.data.db.AnalysisArtifactDao
import com.kozudigital.tilia.data.db.AnalysisArtifactEntity
import com.kozudigital.tilia.data.db.AnalysisSnapshotDao
import com.kozudigital.tilia.data.db.AnalysisSnapshotEntity
import com.kozudigital.tilia.data.db.MetricReadingDao
import com.kozudigital.tilia.domain.contract.AnalysisOrchestrator as AnalysisOrchestratorContract
import com.kozudigital.tilia.domain.contract.MovingAverages
import com.kozudigital.tilia.domain.mapper.Mappers
import com.kozudigital.tilia.domain.model.CorrelationMatrix
import com.kozudigital.tilia.domain.model.LagCorrelation
import com.kozudigital.tilia.domain.model.TrendSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Given a set of metrics, loads cached readings, builds an [AnalysisInput] DTO,
 * hands it to the Rust analysis bridge, and persists the resulting snapshot and
 * per-artifact rows (so AI tools can query correlations/trends without re-running
 * the engine).
 */
@Singleton
class AnalysisOrchestratorImpl @Inject constructor(
    private val readingsDao: MetricReadingDao,
    private val snapshotDao: AnalysisSnapshotDao,
    private val artifactDao: AnalysisArtifactDao,
) : AnalysisOrchestratorContract {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun analyze(
        metrics: List<HealthMetric> = HealthMetric.all(),
        windowDays: Int = 365,
    ): AnalysisOutput = withContext(Dispatchers.Default) {
        val series = metrics.map { m ->
            val rows = readingsDao.rangeByMetric(m.name)
            MetricSeries(
                metric = m.name,
                points = rows.map { AnalysisTimeSeriesPoint(ts = it.ts, value = it.value) },
            )
        }.filter { it.points.isNotEmpty() }

        val input = AnalysisInput(
            series = series,
            windowDays = windowDays,
            nowMs = Instant.now().toEpochMilli(),
        )

        val inputJson = json.encodeToString(input)
        val rawOutput = RustBridge.analyze(inputJson)
        val output: AnalysisOutput = json.decodeFromString(rawOutput)

        snapshotDao.upsert(
            AnalysisSnapshotEntity(
                generatedAtMillis = output.generatedAt,
                summary = buildSummary(output),
                payloadJson = rawOutput,
            )
        )
        // Fan-out to artifact cache so AI tools can query precomputed values.
        val now = output.generatedAt
        output.correlations.forEach { c ->
            artifactDao.upsert(
                AnalysisArtifactEntity(
                    kind = "correlation",
                    keyA = c.metricA,
                    keyB = c.metricB,
                    value = c.pearson,
                    rSquared = null,
                    n = c.n,
                    method = "pearson",
                    windowDays = output.windowDays,
                    computedAt = now,
                )
            )
        }
        output.trends.forEach { t ->
            artifactDao.upsert(
                AnalysisArtifactEntity(
                    kind = "trend",
                    keyA = t.metric,
                    keyB = "",
                    value = t.slopePerDay,
                    rSquared = t.rSquared,
                    n = 0,
                    method = "ols",
                    windowDays = output.windowDays,
                    computedAt = now,
                )
            )
        }
        output
    }

    private fun buildSummary(out: AnalysisOutput): String = buildString {
        append("Analysis over ${out.windowDays}d across ${out.summaryStats.size} metrics. ")
        append("Trends=${out.trends.size}, correlations=${out.correlations.size}, anomalies=${out.anomalies.size}.")
    }

    // ---------------- Contract implementation ----------------

    override suspend fun seriesFor(metric: HealthMetric): List<Pair<Long, Double>> =
        withContext(Dispatchers.IO) {
            readingsDao.rangeByMetric(metric.name).map { it.ts to it.value }
        }

    override suspend fun movingAverages(metric: HealthMetric): MovingAverages =
        withContext(Dispatchers.Default) {
            val series = seriesFor(metric)
            MovingAverages(
                ma7 = Mappers.movingAverage(series, window = 7),
                ma28 = Mappers.movingAverage(series, window = 28),
            )
        }

    override suspend fun trendSummary(metric: HealthMetric): TrendSummary =
        withContext(Dispatchers.IO) {
            val art = artifactDao.findTrend(metric.name)
            Mappers.toTrendSummary(metric, art)
        }

    override suspend fun correlations(metrics: List<HealthMetric>): CorrelationMatrix =
        withContext(Dispatchers.IO) {
            val pairs = mutableListOf<Triple<String, String, Double?>>()
            for (a in metrics) for (b in metrics) {
                val v = if (a == b) 1.0 else artifactDao.findCorrelation(a.name, b.name)?.value
                pairs += Triple(a.name, b.name, v)
            }
            Mappers.toCorrelationMatrix(metrics, pairs)
        }

    override suspend fun lagCorrelation(
        source: HealthMetric,
        target: HealthMetric,
    ): LagCorrelation = withContext(Dispatchers.Default) {
        // Cross-correlation is computed live from cached series — cheap enough
        // for the ±14-day window the UI needs.
        val s = seriesFor(source)
        val t = seriesFor(target)
        Mappers.lagCorrelation(source, target, s, t, maxLagDays = 14)
    }

    override suspend fun refresh(windowDays: Int) {
        analyze(windowDays = windowDays)
    }
}
