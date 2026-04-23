package com.kozudigital.tilia.domain.usecase

import com.kozudigital.tilia.ai.InsightEngine
import com.kozudigital.tilia.ai.InsightResult
import com.kozudigital.tilia.data.db.InsightDao
import com.kozudigital.tilia.data.db.InsightEntity
import com.kozudigital.tilia.data.health.AnalysisOrchestratorImpl
import com.kozudigital.tilia.data.health.HealthSyncRepositoryImpl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * End-to-end pipeline:
 *   1. Health Connect sync -> Room
 *   2. Rust-backed analysis over the cache
 *   3. Insight generation via the AI engine
 *   4. Persist the insight
 *
 * Emits progress events as it advances. Callers can collect to drive a progress UI.
 */
class SyncAndAnalyzeUseCase @Inject constructor(
    private val syncRepo: HealthSyncRepositoryImpl,
    private val orchestrator: AnalysisOrchestratorImpl,
    private val insightEngine: InsightEngine,
    private val insightDao: InsightDao,
) {
    sealed class Progress {
        object Syncing : Progress()
        object Analyzing : Progress()
        object GeneratingInsight : Progress()
        data class Done(val insightId: String) : Progress()
        data class Failed(val throwable: Throwable) : Progress()
        object PermissionsRequired : Progress()
        object HealthConnectUnavailable : Progress()
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    operator fun invoke(windowDays: Int = 90, userGoal: String? = null): Flow<Progress> = flow {
        try {
            emit(Progress.Syncing)
            when (val s = syncRepo.sync()) {
                HealthSyncRepositoryImpl.SyncState.PermissionsRequired -> {
                    emit(Progress.PermissionsRequired); return@flow
                }
                HealthSyncRepositoryImpl.SyncState.HealthConnectUnavailable -> {
                    emit(Progress.HealthConnectUnavailable); return@flow
                }
                is HealthSyncRepositoryImpl.SyncState.Error -> {
                    emit(Progress.Failed(s.throwable)); return@flow
                }
                else -> Unit
            }

            emit(Progress.Analyzing)
            val analysis = orchestrator.analyze(windowDays = windowDays)

            emit(Progress.GeneratingInsight)
            val summary = "Trends=${analysis.trends.size}, correlations=${analysis.correlations.size}, " +
                "anomalies=${analysis.anomalies.size}, metrics=${analysis.summaryStats.size}."
            val rawData = analysis.summaryStats.joinToString("\n") {
                "${it.metric}: mean=${"%.2f".format(it.mean)} n=${it.count}"
            }
            when (val result = insightEngine.generate(
                analysisSummary = summary,
                rawDataSummary = rawData,
                windowDays = windowDays,
                userGoal = userGoal,
            )) {
                is InsightResult.Error -> {
                    emit(Progress.Failed(result.cause ?: IllegalStateException(result.message)))
                    return@flow
                }
                is InsightResult.Success -> {
                    val gi = result.insight
                    val now = Instant.now().toEpochMilli()
                    val entity = InsightEntity(
                        id = "insight_$now",
                        headline = gi.headline,
                        body = gi.body,
                        confidence = gi.confidence,
                        supportingMetricsJson = json.encodeToString(
                            ListSerializer(String.serializer()), gi.supportingMetrics,
                        ),
                        suggestedActionsJson = json.encodeToString(
                            ListSerializer(String.serializer()), gi.suggestedActions,
                        ),
                        disclaimer = gi.disclaimer,
                        model = gi.model,
                        totalTokens = gi.totalTokens,
                        windowDays = windowDays,
                        generatedAt = now,
                        expiresAt = now + TimeUnit.DAYS.toMillis(7),
                    )
                    insightDao.upsert(entity)
                    emit(Progress.Done(entity.id))
                }
            }
        } catch (t: Throwable) {
            emit(Progress.Failed(t))
        }
    }
}
