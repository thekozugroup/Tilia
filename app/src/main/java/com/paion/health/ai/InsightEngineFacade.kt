package com.paion.health.ai

import com.paion.health.data.db.AnalysisSnapshotDao
import com.paion.health.data.db.InsightDao
import com.paion.health.data.db.InsightEntity
import com.paion.health.domain.contract.InsightEngine as InsightEngineContract
import com.paion.health.domain.mapper.Mappers
import com.paion.health.domain.model.Insight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * UI-facing [InsightEngineContract] implementation.
 *
 * Wraps the lower-level [InsightEngine] (which owns the OpenAI tool-call loop)
 * and the Room DAOs, exposing the simpler observe/generate/follow-up surface
 * the UI needs.
 */
@Singleton
class InsightEngineFacade @Inject constructor(
    private val engine: InsightEngine,
    private val insightDao: InsightDao,
    private val snapshotDao: AnalysisSnapshotDao,
) : InsightEngineContract {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun observeInsights(): Flow<List<Insight>> =
        insightDao.observeAll().map { rows -> rows.map { Mappers.toInsight(it) } }

    override suspend fun generate(): Result<Unit> = runCatching {
        val snapshot = snapshotDao.latest()
            ?: throw IllegalStateException("No analysis snapshot available — run sync first.")
        val result = engine.generate(
            analysisSummary = snapshot.summary,
            rawDataSummary = snapshot.payloadJson.take(4_000),
            windowDays = 90,
        )
        when (result) {
            is InsightResult.Error -> throw result.cause ?: IllegalStateException(result.message)
            is InsightResult.Success -> {
                val gi = result.insight
                val now = Instant.now().toEpochMilli()
                insightDao.upsert(
                    InsightEntity(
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
                        windowDays = 90,
                        generatedAt = now,
                        expiresAt = now + TimeUnit.DAYS.toMillis(7),
                    )
                )
            }
        }
    }

    override fun followUp(insightId: String, userMessage: String): Flow<String> = flow {
        val existing = insightDao.getById(insightId) ?: return@flow
        // Stream follow-up narration only; tool-calls disabled in streaming mode.
        engine.generateStream(
            analysisSummary = existing.headline + "\n" + existing.body,
            rawDataSummary = userMessage,
            windowDays = existing.windowDays,
        ).collect { chunk ->
            val delta = chunk.choices.firstOrNull()?.delta?.content
            if (!delta.isNullOrEmpty()) emit(delta)
        }
    }

    override suspend fun setActionCompleted(insightId: String, actionId: String, completed: Boolean) {
        // Action completion is a UI-only concern today — action state isn't persisted
        // on the InsightEntity row. Hook left intentionally minimal; extend the
        // schema if per-action persistence is needed.
    }

    override suspend fun dismiss(insightId: String) {
        insightDao.deleteById(insightId)
    }
}
