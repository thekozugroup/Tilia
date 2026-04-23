package com.kozudigital.tilia.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Tool definitions wired to the model, plus a dispatcher that executes
 * tool calls against a [DataQueryService] supplied by the caller (Room impl).
 */

@Serializable
data class QueryMetricArgs(
    val name: String,
    val start: String,
    val end: String,
    val agg: String = "avg", // avg|sum|min|max|count
)

@Serializable
data class CorrelationArgs(
    val metric_a: String,
    val metric_b: String,
)

@Serializable
data class TrendArgs(
    val metric: String,
)

@Serializable
data class MetricAggResult(
    val metric: String,
    val start: String,
    val end: String,
    val agg: String,
    val value: Double?,
    val sampleCount: Int,
    val unit: String?,
)

@Serializable
data class CorrelationResult(
    val metricA: String,
    val metricB: String,
    val r: Double?,
    val n: Int,
    val method: String,
)

@Serializable
data class TrendResult(
    val metric: String,
    val slopePerDay: Double?,
    val rSquared: Double?,
    val windowDays: Int,
)

/** Data access contract injected by `:data` module. */
interface DataQueryService {
    suspend fun queryMetric(args: QueryMetricArgs): MetricAggResult
    suspend fun getCorrelation(args: CorrelationArgs): CorrelationResult
    suspend fun getTrend(args: TrendArgs): TrendResult
}

object InsightTools {

    val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    const val TOOL_QUERY_METRIC = "query_metric"
    const val TOOL_GET_CORRELATION = "get_correlation"
    const val TOOL_GET_TREND = "get_trend"

    /** JSON-schema parameter blocks for each tool. */
    private fun queryMetricSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("name") {
                put("type", "string")
                put("description", "Canonical metric id, e.g. 'heart_rate', 'sleep_duration'.")
            }
            putJsonObject("start") {
                put("type", "string")
                put("description", "ISO-8601 start timestamp inclusive.")
            }
            putJsonObject("end") {
                put("type", "string")
                put("description", "ISO-8601 end timestamp exclusive.")
            }
            putJsonObject("agg") {
                put("type", "string")
                putJsonArray("enum") {
                    add(kotlinx.serialization.json.JsonPrimitive("avg"))
                    add(kotlinx.serialization.json.JsonPrimitive("sum"))
                    add(kotlinx.serialization.json.JsonPrimitive("min"))
                    add(kotlinx.serialization.json.JsonPrimitive("max"))
                    add(kotlinx.serialization.json.JsonPrimitive("count"))
                }
            }
        }
        putJsonArray("required") {
            add(kotlinx.serialization.json.JsonPrimitive("name"))
            add(kotlinx.serialization.json.JsonPrimitive("start"))
            add(kotlinx.serialization.json.JsonPrimitive("end"))
        }
    }

    private fun correlationSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("metric_a") { put("type", "string") }
            putJsonObject("metric_b") { put("type", "string") }
        }
        putJsonArray("required") {
            add(kotlinx.serialization.json.JsonPrimitive("metric_a"))
            add(kotlinx.serialization.json.JsonPrimitive("metric_b"))
        }
    }

    private fun trendSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("metric") { put("type", "string") }
        }
        putJsonArray("required") {
            add(kotlinx.serialization.json.JsonPrimitive("metric"))
        }
    }

    fun toolDefinitions(): List<ToolDefinition> = listOf(
        ToolDefinition(
            function = ToolFunctionSchema(
                name = TOOL_QUERY_METRIC,
                description = "Return an aggregated metric value over the time window. Use this " +
                    "when you need a fact that is not already in the provided analysis summary.",
                parameters = queryMetricSchema(),
            )
        ),
        ToolDefinition(
            function = ToolFunctionSchema(
                name = TOOL_GET_CORRELATION,
                description = "Return the precomputed correlation coefficient between two metrics.",
                parameters = correlationSchema(),
            )
        ),
        ToolDefinition(
            function = ToolFunctionSchema(
                name = TOOL_GET_TREND,
                description = "Return the precomputed linear trend (slope per day) for a metric.",
                parameters = trendSchema(),
            )
        ),
    )

    /**
     * Execute a single tool call. Returns the JSON string that becomes the
     * `content` of the "tool" role reply.
     */
    suspend fun execute(
        call: ToolCall,
        service: DataQueryService,
    ): String = runCatching {
        when (call.function.name) {
            TOOL_QUERY_METRIC -> {
                val args = json.decodeFromString<QueryMetricArgs>(call.function.arguments)
                json.encodeToString(MetricAggResult.serializer(), service.queryMetric(args))
            }
            TOOL_GET_CORRELATION -> {
                val args = json.decodeFromString<CorrelationArgs>(call.function.arguments)
                json.encodeToString(CorrelationResult.serializer(), service.getCorrelation(args))
            }
            TOOL_GET_TREND -> {
                val args = json.decodeFromString<TrendArgs>(call.function.arguments)
                json.encodeToString(TrendResult.serializer(), service.getTrend(args))
            }
            else -> """{"error":"unknown_tool","name":"${call.function.name}"}"""
        }
    }.getOrElse { e ->
        """{"error":"tool_execution_failed","message":"${e.message?.replace("\"", "'")}"}"""
    }
}
