package com.kozudigital.tilia.ai

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import retrofit2.http.Streaming

/**
 * Retrofit interface for OpenAI-compatible endpoints (OpenRouter, OpenAI, etc.).
 *
 * The base URL is configured per-call via [OkHttpClient] + [Retrofit] builder and
 * [AiConfig.baseUrl]; this interface declares relative paths only.
 */
interface OpenAiApi {

    /**
     * Non-streaming chat completion.
     * POST {baseUrl}/v1/chat/completions
     */
    @Headers("Content-Type: application/json")
    @POST("v1/chat/completions")
    suspend fun chatCompletion(
        @Body request: ChatRequest
    ): Response<ChatResponse>

    /**
     * Streaming chat completion. Caller is responsible for consuming the SSE
     * body line-by-line and parsing [StreamChunk] instances. The [InsightEngine]
     * wraps this in a `Flow<StreamChunk>` for consumers.
     */
    @Streaming
    @Headers("Content-Type: application/json", "Accept: text/event-stream")
    @POST("v1/chat/completions")
    suspend fun chatCompletionStream(
        @Body request: ChatRequest
    ): Response<ResponseBody>

    /**
     * OpenRouter-specific: list available models.
     * GET {baseUrl}/v1/models
     */
    @GET("v1/models")
    suspend fun listModels(): Response<OpenRouterModelsResponse>
}
