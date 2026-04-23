package com.kozudigital.tilia.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ResponseBody
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class GeneratedInsight(
    val headline: String,
    val body: String,
    val confidence: Double,
    val supportingMetrics: List<String> = emptyList(),
    val suggestedActions: List<String> = emptyList(),
    val disclaimer: String? = null,
    val generatedAt: String = Instant.now().toString(),
    val model: String? = null,
    val totalTokens: Int = 0,
)

sealed interface InsightResult {
    data class Success(val insight: GeneratedInsight) : InsightResult
    data class Error(val message: String, val cause: Throwable? = null) : InsightResult
}

/**
 * Orchestrates the full insight-generation pipeline:
 *  1. Build a stable system prompt (+ volatile user message).
 *  2. Register tools.
 *  3. Loop: call model → execute tool calls → feed results back (≤ 8 rounds).
 *  4. Parse the final assistant message as [GeneratedInsight] JSON.
 *
 * Exposes a streaming variant returning `Flow<StreamChunk>` for UI typewriter
 * effects — note: tool-call loops are *not* streamed, only the final narration.
 */
@Singleton
class InsightEngine @Inject constructor(
    private val api: OpenAiApi,
    private val configRepo: AiConfigRepository,
    private val rateLimiter: RateLimiter,
    private val dataQueryService: DataQueryService,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    suspend fun generate(
        analysisSummary: String,
        rawDataSummary: String,
        windowDays: Int,
        userGoal: String? = null,
        maxRounds: Int = DEFAULT_MAX_ROUNDS,
    ): InsightResult {
        val cfg = configRepo.current()
        if (!cfg.hasCredentials()) {
            return InsightResult.Error("Missing API key. Configure it in Settings.")
        }

        val messages = mutableListOf(
            ChatMessage.system(Prompts.SYSTEM_PROMPT),
            ChatMessage.user(
                Prompts.insightGenerationPrompt(
                    analysisSummary = analysisSummary,
                    rawDataSummary = rawDataSummary,
                    windowDays = windowDays,
                    userGoal = userGoal,
                )
            ),
        )

        var lastUsage: Usage? = null
        var round = 0
        while (round < maxRounds) {
            rateLimiter.acquire()
            val request = ChatRequest(
                model = cfg.model,
                messages = messages.toList(),
                temperature = cfg.temperature,
                maxTokens = cfg.maxTokens,
                tools = InsightTools.toolDefinitions(),
            )
            val response = runCatching { api.chatCompletion(request) }
                .getOrElse { return InsightResult.Error("Network error: ${it.message}", it) }

            if (!response.isSuccessful) {
                return InsightResult.Error(
                    "API ${response.code()}: ${response.errorBody()?.string().orEmpty().take(300)}"
                )
            }
            val body = response.body()
                ?: return InsightResult.Error("Empty response body")
            body.usage?.let {
                lastUsage = it
                rateLimiter.recordTokens(it.totalTokens)
            }

            val choice = body.choices.firstOrNull()
                ?: return InsightResult.Error("No choices in response")
            val assistantMsg = choice.message
                ?: return InsightResult.Error("Empty assistant message")

            // Always record the assistant turn verbatim — tool-call ids must match.
            messages += assistantMsg

            val toolCalls = assistantMsg.toolCalls
            if (!toolCalls.isNullOrEmpty() && choice.finishReason != "stop") {
                for (call in toolCalls) {
                    val toolResult = InsightTools.execute(call, dataQueryService)
                    messages += ChatMessage.tool(
                        toolCallId = call.id,
                        content = toolResult,
                        name = call.function.name,
                    )
                }
                round++
                continue
            }

            // Terminal assistant turn. Parse content as insight JSON.
            val content = assistantMsg.content?.trim().orEmpty()
            return parseInsight(content, model = body.model ?: cfg.model, usage = lastUsage)
        }
        return InsightResult.Error("Tool-call loop exceeded $maxRounds rounds without final answer.")
    }

    /**
     * Streaming version — emits SSE [StreamChunk] frames. Tool-calling is not
     * supported in streaming mode; pass already-resolved context instead.
     */
    fun generateStream(
        analysisSummary: String,
        rawDataSummary: String,
        windowDays: Int,
        userGoal: String? = null,
    ): Flow<StreamChunk> = flow {
        val cfg = configRepo.current()
        rateLimiter.acquire()
        val request = ChatRequest(
            model = cfg.model,
            messages = listOf(
                ChatMessage.system(Prompts.SYSTEM_PROMPT),
                ChatMessage.user(
                    Prompts.insightGenerationPrompt(
                        analysisSummary, rawDataSummary, windowDays, userGoal
                    )
                ),
            ),
            temperature = cfg.temperature,
            maxTokens = cfg.maxTokens,
            stream = true,
        )
        val response = api.chatCompletionStream(request)
        if (!response.isSuccessful) {
            throw IllegalStateException("stream API ${response.code()}")
        }
        val bodyStream: ResponseBody = response.body()
            ?: throw IllegalStateException("empty stream body")
        bodyStream.use { rb ->
            rb.source().let { src ->
                while (!src.exhausted()) {
                    val line = src.readUtf8Line() ?: break
                    if (line.isBlank() || !line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    runCatching { json.decodeFromString(StreamChunk.serializer(), payload) }
                        .onSuccess { emit(it) }
                }
            }
        }
    }

    private fun parseInsight(content: String, model: String?, usage: Usage?): InsightResult {
        if (content.isBlank()) return InsightResult.Error("Assistant returned empty content")
        val jsonText = extractJsonObject(content)
            ?: return InsightResult.Error("No JSON object in assistant reply")
        val parsed = runCatching { json.parseToJsonElement(jsonText).jsonObject }
            .getOrElse { return InsightResult.Error("Invalid JSON: ${it.message}", it) }

        val headline = parsed["headline"]?.jsonPrimitive?.contentOrNull()
            ?: return InsightResult.Error("Missing headline")
        val bodyText = parsed["body"]?.jsonPrimitive?.contentOrNull()
            ?: return InsightResult.Error("Missing body")
        val confidence = parsed["confidence"]?.jsonPrimitive?.doubleOrNullSafe() ?: 0.5
        val supporting = parsed["supportingMetrics"]?.let { el ->
            runCatching { json.decodeFromString<List<String>>(el.toString()) }.getOrNull()
        } ?: emptyList()
        val actions = parsed["suggestedActions"]?.let { el ->
            runCatching { json.decodeFromString<List<String>>(el.toString()) }.getOrNull()
        } ?: emptyList()
        val disclaimer = parsed["disclaimer"]?.jsonPrimitive?.contentOrNull()

        return InsightResult.Success(
            GeneratedInsight(
                headline = headline,
                body = bodyText,
                confidence = confidence.coerceIn(0.0, 1.0),
                supportingMetrics = supporting,
                suggestedActions = actions,
                disclaimer = disclaimer,
                model = model,
                totalTokens = usage?.totalTokens ?: 0,
            )
        )
    }

    private fun extractJsonObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    private fun JsonPrimitive.contentOrNull(): String? =
        runCatching { content }.getOrNull()

    private fun JsonPrimitive.doubleOrNullSafe(): Double? =
        runCatching { content.toDouble() }.getOrNull()

    companion object {
        const val DEFAULT_MAX_ROUNDS = 8
    }
}
