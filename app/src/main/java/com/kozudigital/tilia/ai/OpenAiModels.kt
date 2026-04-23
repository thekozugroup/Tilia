package com.kozudigital.tilia.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * DTOs for the OpenAI-compatible Chat Completions API.
 *
 * Supports OpenRouter extensions (provider routing is handled via headers).
 * Nullable fields default to null so the system prompt / message objects
 * remain prompt-cache-friendly (stable serialization order).
 */

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    @SerialName("top_p") val topP: Double? = null,
    val stream: Boolean? = null,
    val tools: List<ToolDefinition>? = null,
    @SerialName("tool_choice") val toolChoice: JsonElement? = null,
    @SerialName("response_format") val responseFormat: ResponseFormat? = null,
    val stop: List<String>? = null,
    @SerialName("presence_penalty") val presencePenalty: Double? = null,
    @SerialName("frequency_penalty") val frequencyPenalty: Double? = null,
    val user: String? = null,
)

@Serializable
data class ResponseFormat(
    val type: String = "json_object"
)

@Serializable
data class ChatMessage(
    val role: String, // "system" | "user" | "assistant" | "tool"
    val content: String? = null,
    val name: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
) {
    companion object {
        fun system(content: String) = ChatMessage(role = "system", content = content)
        fun user(content: String) = ChatMessage(role = "user", content = content)
        fun assistant(content: String?, toolCalls: List<ToolCall>? = null) =
            ChatMessage(role = "assistant", content = content, toolCalls = toolCalls)
        fun tool(toolCallId: String, content: String, name: String? = null) =
            ChatMessage(role = "tool", content = content, toolCallId = toolCallId, name = name)
    }
}

@Serializable
data class ToolCall(
    val id: String,
    val type: String = "function",
    val function: ToolFunction,
)

@Serializable
data class ToolFunction(
    val name: String,
    /** JSON-encoded string of arguments as returned by the model. */
    val arguments: String,
)

@Serializable
data class ToolDefinition(
    val type: String = "function",
    val function: ToolFunctionSchema,
)

@Serializable
data class ToolFunctionSchema(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class ChatChoice(
    val index: Int,
    val message: ChatMessage? = null,
    val delta: ChatMessage? = null,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class Usage(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
    @SerialName("total_tokens") val totalTokens: Int = 0,
    @SerialName("cached_tokens") val cachedTokens: Int? = null,
)

@Serializable
data class ChatResponse(
    val id: String? = null,
    val model: String? = null,
    val created: Long? = null,
    val choices: List<ChatChoice> = emptyList(),
    val usage: Usage? = null,
    @SerialName("system_fingerprint") val systemFingerprint: String? = null,
)

/** One SSE frame from a streaming chat completion. */
@Serializable
data class StreamChunk(
    val id: String? = null,
    val model: String? = null,
    val created: Long? = null,
    val choices: List<ChatChoice> = emptyList(),
    val usage: Usage? = null,
)
