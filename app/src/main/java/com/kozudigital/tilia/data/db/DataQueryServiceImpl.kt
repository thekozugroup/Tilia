package com.kozudigital.tilia.data.db

import com.kozudigital.tilia.ai.CorrelationArgs
import com.kozudigital.tilia.ai.CorrelationResult
import com.kozudigital.tilia.ai.DataQueryService
import com.kozudigital.tilia.ai.MetricAggResult
import com.kozudigital.tilia.ai.QueryMetricArgs
import com.kozudigital.tilia.ai.TrendArgs
import com.kozudigital.tilia.ai.TrendResult
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default Room-backed [DataQueryService] used by the AI tool executor.
 *
 * - `queryMetric` runs a SQL aggregation on `metric_readings`.
 * - `getCorrelation` / `getTrend` read precomputed artifacts written by the
 *   Rust analysis engine into `analysis_artifacts`.
 */
@Singleton
class DataQueryServiceImpl @Inject constructor(
    private val metricDao: MetricReadingDao,
    private val artifactDao: AnalysisArtifactDao,
) : DataQueryService {

    override suspend fun queryMetric(args: QueryMetricArgs): MetricAggResult {
        val start = parseInstant(args.start)
        val end = parseInstant(args.end)
        val agg = args.agg.lowercase()

        val value: Double? = when (agg) {
            "avg" -> metricDao.avg(args.name, start, end)
            "sum" -> metricDao.sum(args.name, start, end)
            "min" -> metricDao.min(args.name, start, end)
            "max" -> metricDao.max(args.name, start, end)
            "count" -> metricDao.count(args.name, start, end).toDouble()
            else -> null
        }
        val n = metricDao.count(args.name, start, end)
        val unit = metricDao.latestUnit(args.name)
        return MetricAggResult(
            metric = args.name,
            start = args.start,
            end = args.end,
            agg = agg,
            value = value,
            sampleCount = n,
            unit = unit,
        )
    }

    override suspend fun getCorrelation(args: CorrelationArgs): CorrelationResult {
        val art = artifactDao.findCorrelation(args.metric_a, args.metric_b)
        return CorrelationResult(
            metricA = args.metric_a,
            metricB = args.metric_b,
            r = art?.value,
            n = art?.n ?: 0,
            method = art?.method ?: "pearson",
        )
    }

    override suspend fun getTrend(args: TrendArgs): TrendResult {
        val art = artifactDao.findTrend(args.metric)
        return TrendResult(
            metric = args.metric,
            slopePerDay = art?.value,
            rSquared = art?.rSquared,
            windowDays = art?.windowDays ?: 0,
        )
    }

    private fun parseInstant(s: String): Long =
        runCatching { Instant.parse(s).toEpochMilli() }
            .getOrElse { s.toLongOrNull() ?: 0L }
}
