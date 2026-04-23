package com.kozudigital.tilia.domain.contract

import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.model.CorrelationMatrix
import com.kozudigital.tilia.domain.model.DashboardData
import com.kozudigital.tilia.domain.model.Insight
import com.kozudigital.tilia.domain.model.LagCorrelation
import com.kozudigital.tilia.domain.model.TrendSummary
import kotlinx.coroutines.flow.Flow

/**
 * UI-facing contracts. The data layer provides concrete implementations which
 * are bound via Hilt.
 */

interface HealthSyncRepository {
    /** Hot stream of the latest "today" snapshot, kept live as sync completes. */
    fun observeDashboard(): Flow<DashboardData>

    /** Force a sync with Health Connect. Suspends until done (or errors). */
    suspend fun syncNow(): Result<Unit>

    /** Epoch millis of the last successful sync, null if never. */
    fun lastSyncedEpochMs(): Flow<Long?>
}

interface AnalysisOrchestrator {
    /** Long-range series for a given metric (≥ 365 days where available). */
    suspend fun seriesFor(metric: HealthMetric): List<Pair<Long, Double>>

    /** Precomputed 7/28-day moving averages aligned to [seriesFor]. */
    suspend fun movingAverages(metric: HealthMetric): MovingAverages

    /** Trend summary for the given metric. */
    suspend fun trendSummary(metric: HealthMetric): TrendSummary

    /** Pairwise correlation matrix for the given set of metrics. */
    suspend fun correlations(metrics: List<HealthMetric>): CorrelationMatrix

    /** Cross-correlation at lags -14..+14 days between source & target. */
    suspend fun lagCorrelation(source: HealthMetric, target: HealthMetric): LagCorrelation

    /**
     * Refresh the full analysis pipeline: (re)compute trends + correlations +
     * anomalies across all metrics and persist results to the artifact cache.
     * Safe to call after every sync.
     */
    suspend fun refresh(windowDays: Int = 365)
}

data class MovingAverages(
    val ma7: List<Pair<Long, Double>>,
    val ma28: List<Pair<Long, Double>>,
)

interface InsightEngine {
    /** Latest cached insights, ordered newest first. */
    fun observeInsights(): Flow<List<Insight>>

    /** Request a new batch of insights. Emits partial progress then completes. */
    suspend fun generate(): Result<Unit>

    /** Streaming follow-up chat for a given insight. Emits incremental tokens. */
    fun followUp(insightId: String, userMessage: String): Flow<String>

    /** Mark an action within an insight as completed/uncompleted. */
    suspend fun setActionCompleted(insightId: String, actionId: String, completed: Boolean)

    /** Permanently dismiss an insight (swipe). */
    suspend fun dismiss(insightId: String)
}

/** Model catalog entry fetched from OpenRouter. */
data class OpenRouterModel(
    val id: String,
    val name: String,
    val contextLength: Int?,
    val pricingPer1kInput: Double?,
    val pricingPer1kOutput: Double?,
)

interface OpenRouterCatalog {
    suspend fun listModels(): Result<List<OpenRouterModel>>
}
