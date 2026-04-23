package com.kozudigital.tilia.ai

import android.util.Log
import com.kozudigital.tilia.data.db.AnalysisSnapshotDao
import com.kozudigital.tilia.data.db.InsightDao
import com.kozudigital.tilia.data.db.InsightEntity
import com.kozudigital.tilia.domain.contract.InsightEngine as InsightEngineContract
import com.kozudigital.tilia.domain.mapper.Mappers
import com.kozudigital.tilia.domain.model.Insight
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
    private val cloudEngine: InsightEngine,
    private val onDeviceEngine: OnDeviceInsightEngine,
    private val configRepo: AiConfigRepository,
    private val insightDao: InsightDao,
    private val snapshotDao: AnalysisSnapshotDao,
    private val condenser: AiAnalysisCondenser,
) : InsightEngineContract {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun observeInsights(): Flow<List<Insight>> =
        insightDao.observeAll().map { rows -> rows.map { Mappers.toInsight(it) } }

    override suspend fun generate(): Result<Unit> = runCatching {
        Log.d("InsightFacade", "generate() entered")
        val snapshot = snapshotDao.latest()
            ?: throw IllegalStateException("No analysis snapshot available — run sync first.")
        Log.d("InsightFacade", "generate() snapshot=${snapshot.generatedAtMillis} summary=${snapshot.summary.length}ch payload=${snapshot.payloadJson.length}ch")
        // Build a condensed briefing from the full Rust payload instead of the
        // trivial one-line summary + blind 4 KB truncation we used before.
        val windowDays = 90
        val cfg = configRepo.current()
        // On-device Gemini Nano has a 4k-token context vs. cloud routes with
        // 32k+. Clamp the briefing harder for Nano so we don't blow REQUEST_TOO_LARGE.
        val briefingBudget = when (cfg.backend) {
            AiBackend.ON_DEVICE -> 8_000
            AiBackend.CLOUD -> AiAnalysisCondenser.MAX_OUTPUT_CHARS
        }
        val briefing = condenser.condenseJson(snapshot.payloadJson, windowDays = windowDays)
            .take(briefingBudget)
        Log.d("InsightFacade", "generate() backend=${cfg.backend} briefing=${briefing.length}ch")
        val result = when (cfg.backend) {
            AiBackend.CLOUD -> cloudEngine.generate(
                analysisSummary = briefing,
                rawDataSummary = snapshot.summary,
                windowDays = windowDays,
            )
            AiBackend.ON_DEVICE -> onDeviceEngine.generate(
                analysisSummary = briefing,
                rawDataSummary = snapshot.summary,
                windowDays = windowDays,
                temperature = cfg.temperature.toFloat(),
                // ML Kit Prompt guidance: stay at/under 256 tokens of output.
                // 512 gives a small buffer for verbose JSON without routinely
                // hitting the wall; we parse defensively.
                maxOutputTokens = 512,
            )
        }
        Log.d("InsightFacade", "generate() result=$result")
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
        // Streaming follow-up currently only implemented via the cloud engine
        // (OpenAI-compatible SSE). Nano has generateContentStream, but we
        // haven't wired its chunk shape into this Flow yet — TODO once we
        // need on-device chat. For now follow-up always uses the cloud path.
        cloudEngine.generateStream(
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
