package com.kozudigital.tilia.domain.mapper

import com.kozudigital.tilia.data.db.AnalysisArtifactEntity
import com.kozudigital.tilia.data.db.InsightEntity
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.model.CorrelationMatrix
import com.kozudigital.tilia.domain.model.DashboardData
import com.kozudigital.tilia.domain.model.HeroAccent
import com.kozudigital.tilia.domain.model.HeroMetric
import com.kozudigital.tilia.domain.model.Insight
import com.kozudigital.tilia.domain.model.InsightAction
import com.kozudigital.tilia.domain.model.InsightCategory
import com.kozudigital.tilia.domain.model.LagCorrelation
import com.kozudigital.tilia.domain.model.MetricSnapshot
import com.kozudigital.tilia.domain.model.TrendDirection
import com.kozudigital.tilia.domain.model.TrendSummary
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Entity/DTO to domain-model conversions.
 *
 * Kept in a single object so the data + ai layers need only one import to
 * hand UI-ready values back to the caller.
 */
object Mappers {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // ---------------- Insight ----------------

    fun toInsight(entity: InsightEntity): Insight {
        val metrics = runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), entity.supportingMetricsJson)
        }.getOrDefault(emptyList())
        val actionsRaw = runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), entity.suggestedActionsJson)
        }.getOrDefault(emptyList())
        val actions = actionsRaw.mapIndexed { idx, text ->
            InsightAction(id = "${entity.id}_a$idx", text = text, completed = false)
        }
        return Insight(
            id = entity.id,
            headline = entity.headline,
            body = entity.body,
            category = categoryFromMetrics(metrics),
            confidence = entity.confidence.toFloat().coerceIn(0f, 1f),
            supportingMetrics = metrics,
            actions = actions,
            createdAt = Instant.ofEpochMilli(entity.generatedAt),
        )
    }

    private fun categoryFromMetrics(metrics: List<String>): InsightCategory {
        val lower = metrics.joinToString(" ").lowercase()
        return when {
            "sleep" in lower -> InsightCategory.Sleep
            "step" in lower || "exercise" in lower || "calor" in lower -> InsightCategory.Activity
            "hrv" in lower || "resting_heart" in lower -> InsightCategory.Recovery
            "hydrat" in lower || "weight" in lower -> InsightCategory.Nutrition
            else -> InsightCategory.Other
        }
    }

    // ---------------- Trend ----------------

    fun toTrendSummary(metric: HealthMetric, art: AnalysisArtifactEntity?): TrendSummary {
        val slope = art?.value ?: 0.0
        val direction = when {
            slope > 1e-6 -> TrendDirection.Up
            slope < -1e-6 -> TrendDirection.Down
            else -> TrendDirection.Flat
        }
        return TrendSummary(
            metricKey = metric.name,
            label = metric.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            slopePerDay = slope,
            // We don't have a direct p-value stored; use rSquared as a rough confidence proxy.
            pValue = art?.rSquared?.let { 1.0 - it.coerceIn(0.0, 1.0) } ?: 1.0,
            direction = direction,
            unit = metric.unit,
        )
    }

    // ---------------- Correlation ----------------

    fun toCorrelationMatrix(
        metrics: List<HealthMetric>,
        pairs: List<Triple<String, String, Double?>>,
    ): CorrelationMatrix {
        val labels = metrics.map { it.name }
        val size = labels.size
        val values = Array(size) { DoubleArray(size) { 0.0 } }
        val index = labels.withIndex().associate { (i, name) -> name to i }
        for ((a, b, v) in pairs) {
            val i = index[a] ?: continue
            val j = index[b] ?: continue
            values[i][j] = v ?: Double.NaN
        }
        return CorrelationMatrix(labels = labels, values = values)
    }

    // ---------------- Lag correlation ----------------

    fun lagCorrelation(
        source: HealthMetric,
        target: HealthMetric,
        sourceSeries: List<Pair<Long, Double>>,
        targetSeries: List<Pair<Long, Double>>,
        maxLagDays: Int,
    ): LagCorrelation {
        // Bucket both series to daily means keyed by ISO-day epoch for alignment.
        val dayMs = 86_400_000L
        val srcByDay = sourceSeries.groupBy { it.first / dayMs }.mapValues { it.value.map { p -> p.second }.average() }
        val tgtByDay = targetSeries.groupBy { it.first / dayMs }.mapValues { it.value.map { p -> p.second }.average() }
        val lags = (-maxLagDays..maxLagDays).toList()
        val values = DoubleArray(lags.size)
        for ((idx, lag) in lags.withIndex()) {
            val common = srcByDay.keys.mapNotNull { d ->
                val s = srcByDay[d] ?: return@mapNotNull null
                val t = tgtByDay[d + lag] ?: return@mapNotNull null
                s to t
            }
            values[idx] = pearson(common) ?: Double.NaN
        }
        return LagCorrelation(
            lags = lags.toIntArray(),
            values = values,
            sourceLabel = source.name,
            targetLabel = target.name,
        )
    }

    private fun pearson(pairs: List<Pair<Double, Double>>): Double? {
        if (pairs.size < 3) return null
        val n = pairs.size
        val mx = pairs.sumOf { it.first } / n
        val my = pairs.sumOf { it.second } / n
        var num = 0.0; var dx = 0.0; var dy = 0.0
        for ((x, y) in pairs) {
            val a = x - mx; val b = y - my
            num += a * b; dx += a * a; dy += b * b
        }
        val denom = sqrt(dx * dy)
        return if (denom <= 0.0) null else num / denom
    }

    // ---------------- Moving averages ----------------

    fun movingAverage(series: List<Pair<Long, Double>>, window: Int): List<Pair<Long, Double>> {
        if (series.isEmpty() || window <= 1) return series
        val out = ArrayList<Pair<Long, Double>>(series.size)
        var acc = 0.0
        val q = ArrayDeque<Double>()
        for ((t, v) in series) {
            q.addLast(v); acc += v
            if (q.size > window) acc -= q.removeFirst()
            out += t to acc / q.size
        }
        return out
    }

    // ---------------- Dashboard ----------------

    /**
     * Builds a dashboard view from a map of [HealthMetric] to its latest value and
     * a trailing sparkline. Callers without full data can pass an empty map — the
     * UI still renders cards in a loading/unknown state.
     */
    fun buildDashboard(
        perMetricLatest: Map<HealthMetric, MetricSnapshotInput>,
        lastSyncedEpochMs: Long?,
    ): DashboardData {
        val cards = perMetricLatest.entries.map { (metric, snap) ->
            MetricSnapshot(
                metric = metric,
                label = metric.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
                currentValue = snap.currentValue,
                unit = metric.unit,
                sparkline = snap.sparkline,
                dailyLow = snap.dailyLow,
                dailyHigh = snap.dailyHigh,
                vsAverage = snap.vsAverage,
                formatted = snap.currentValue?.let { v ->
                    if (v % 1.0 == 0.0) v.toLong().toString()
                    else "%.1f".format(v)
                } ?: "—",
            )
        }
        // Hero: prefer STEPS if present, else first card, else placeholder.
        val hero = perMetricLatest[HealthMetric.STEPS]?.let { stepsSnap ->
            HeroMetric(
                label = "Steps today",
                valueText = stepsSnap.currentValue?.toInt()?.toString() ?: "—",
                subtitle = stepsSnap.vsAverage?.let { pct -> "${if (pct >= 0) "+" else ""}${(pct * 100).toInt()}% vs 28d avg" } ?: "",
                progress = stepsSnap.currentValue?.let { (it / 10_000.0).toFloat().coerceIn(0f, 1f) } ?: 0f,
                accent = HeroAccent.Primary,
            )
        } ?: HeroMetric(
            label = "Welcome",
            valueText = "—",
            subtitle = "Sync to see your metrics",
            progress = 0f,
            accent = HeroAccent.Primary,
        )
        return DashboardData(hero = hero, cards = cards, lastSyncedEpochMs = lastSyncedEpochMs)
    }

    /** Lightweight DTO used by [buildDashboard] — callers assemble this from per-metric queries. */
    data class MetricSnapshotInput(
        val currentValue: Double?,
        val sparkline: List<Double>,
        val vsAverage: Double?,
        /** Per-bucket min values — null unless the metric is AVG-aggregated. */
        val dailyLow: List<Double>? = null,
        /** Per-bucket max values — null unless the metric is AVG-aggregated. */
        val dailyHigh: List<Double>? = null,
    )
}
