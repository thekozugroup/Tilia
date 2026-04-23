package com.kozudigital.tilia.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

/**
 * Unit tests covering:
 *  - happy path JSON parsing
 *  - tool-calling loop (multi-round)
 *  - API error surfacing
 *  - max-rounds cutoff
 *  - missing credentials
 */
class InsightEngineTest {

    private lateinit var fakeApi: FakeOpenAiApi
    private lateinit var fakeRepo: FakeAiConfigRepository
    private lateinit var fakeService: FakeDataQueryService
    private lateinit var rateLimiter: RateLimiter
    private lateinit var engine: InsightEngine

    @Before
    fun setup() {
        fakeApi = FakeOpenAiApi()
        fakeRepo = FakeAiConfigRepository(AiConfig(apiKey = "sk-test", model = "anthropic/claude-sonnet-4-6"))
        fakeService = FakeDataQueryService()
        rateLimiter = RateLimiter(capacityPerMin = 6000) // effectively unlimited for tests
        engine = InsightEngine(fakeApi, fakeRepo, rateLimiter, fakeService)
    }

    @Test
    fun `returns parsed insight on happy path`() = runTest {
        fakeApi.enqueue(
            ChatResponse(
                model = "anthropic/claude-sonnet-4-6",
                choices = listOf(
                    ChatChoice(
                        index = 0,
                        message = ChatMessage.assistant(
                            content = """
                                {
                                  "headline":"Sleep dropped 12% this week",
                                  "body":"You averaged **6.3h** vs your 7.2h baseline.",
                                  "confidence":0.78,
                                  "supportingMetrics":["sleep_duration"],
                                  "suggestedActions":["Aim for 7.5h tonight"],
                                  "disclaimer":"Observational."
                                }
                            """.trimIndent()
                        ),
                        finishReason = "stop",
                    )
                ),
                usage = Usage(promptTokens = 120, completionTokens = 80, totalTokens = 200),
            )
        )

        val result = engine.generate(
            analysisSummary = "{\"trend\":\"sleep_duration:-0.1h/day\"}",
            rawDataSummary = "sleep_duration avg=6.3h n=7",
            windowDays = 7,
        )

        assertTrue(result is InsightResult.Success)
        val insight = (result as InsightResult.Success).insight
        assertEquals("Sleep dropped 12% this week", insight.headline)
        assertEquals(0.78, insight.confidence, 0.001)
        assertEquals(listOf("sleep_duration"), insight.supportingMetrics)
        assertEquals(200, insight.totalTokens)

        // Exactly one API call — no tool round-trip needed.
        assertEquals(1, fakeApi.callCount)
        // Prompt caching discipline: system message content is verbatim Prompts.SYSTEM_PROMPT.
        val firstReq = fakeApi.requests.first()
        assertEquals("system", firstReq.messages.first().role)
        assertEquals(Prompts.SYSTEM_PROMPT, firstReq.messages.first().content)
        // Tools are advertised every call.
        assertNotNull(firstReq.tools)
        assertEquals(3, firstReq.tools!!.size)
    }

    @Test
    fun `executes tool-call loop and feeds results back`() = runTest {
        // Round 1: model asks for a tool call.
        fakeApi.enqueue(
            ChatResponse(
                choices = listOf(
                    ChatChoice(
                        index = 0,
                        message = ChatMessage.assistant(
                            content = null,
                            toolCalls = listOf(
                                ToolCall(
                                    id = "call_1",
                                    function = ToolFunction(
                                        name = InsightTools.TOOL_GET_TREND,
                                        arguments = "{\"metric\":\"resting_hr\"}"
                                    )
                                )
                            )
                        ),
                        finishReason = "tool_calls",
                    )
                ),
                usage = Usage(totalTokens = 50),
            )
        )
        // Round 2: final insight.
        fakeApi.enqueue(
            ChatResponse(
                choices = listOf(
                    ChatChoice(
                        index = 0,
                        message = ChatMessage.assistant(
                            content = """
                                {"headline":"Resting HR rising",
                                 "body":"Trend: +0.3 bpm/day over 14d.",
                                 "confidence":0.6,
                                 "supportingMetrics":["resting_hr"],
                                 "suggestedActions":["Note hydration and stress"]}
                            """.trimIndent()
                        ),
                        finishReason = "stop",
                    )
                ),
                usage = Usage(totalTokens = 180),
            )
        )

        val result = engine.generate(
            analysisSummary = "{}",
            rawDataSummary = "resting_hr n=14",
            windowDays = 14,
        )
        assertTrue(result is InsightResult.Success)
        assertEquals(2, fakeApi.callCount)
        assertEquals(1, fakeService.trendCalls)
        // Second request must contain the tool reply with matching call id.
        val secondReq = fakeApi.requests[1]
        val toolMsg = secondReq.messages.last()
        assertEquals("tool", toolMsg.role)
        assertEquals("call_1", toolMsg.toolCallId)
        assertTrue(toolMsg.content!!.contains("slopePerDay"))
    }

    @Test
    fun `surfaces API errors`() = runTest {
        fakeApi.enqueueError(429, "rate_limited")

        val result = engine.generate("{}", "", 7)
        assertTrue(result is InsightResult.Error)
        assertTrue((result as InsightResult.Error).message.contains("429"))
    }

    @Test
    fun `returns error on malformed JSON`() = runTest {
        fakeApi.enqueue(
            ChatResponse(
                choices = listOf(
                    ChatChoice(
                        index = 0,
                        message = ChatMessage.assistant(content = "this is not json"),
                        finishReason = "stop",
                    )
                ),
                usage = Usage(totalTokens = 10),
            )
        )
        val result = engine.generate("{}", "", 7)
        assertTrue(result is InsightResult.Error)
    }

    @Test
    fun `respects max rounds`() = runTest {
        // Always return a tool call -> infinite loop unless capped.
        repeat(12) {
            fakeApi.enqueue(
                ChatResponse(
                    choices = listOf(
                        ChatChoice(
                            index = 0,
                            message = ChatMessage.assistant(
                                content = null,
                                toolCalls = listOf(
                                    ToolCall(
                                        id = "call_$it",
                                        function = ToolFunction(
                                            name = InsightTools.TOOL_GET_TREND,
                                            arguments = "{\"metric\":\"x\"}"
                                        )
                                    )
                                )
                            ),
                            finishReason = "tool_calls",
                        )
                    ),
                    usage = Usage(totalTokens = 10),
                )
            )
        }
        val result = engine.generate("{}", "", 7, maxRounds = 3)
        assertTrue(result is InsightResult.Error)
        assertTrue((result as InsightResult.Error).message.contains("exceeded"))
        assertEquals(3, fakeApi.callCount)
    }

    @Test
    fun `errors when api key missing`() = runTest {
        fakeRepo.config = AiConfig(apiKey = "")
        val result = engine.generate("{}", "", 7)
        assertTrue(result is InsightResult.Error)
        assertTrue((result as InsightResult.Error).message.contains("API key", ignoreCase = true))
    }

    // ─── Fakes ──────────────────────────────────────────────────────────────

    private class FakeOpenAiApi : OpenAiApi {
        val requests = mutableListOf<ChatRequest>()
        private val queue = ArrayDeque<Response<ChatResponse>>()
        val callCount get() = requests.size

        fun enqueue(r: ChatResponse) {
            queue.addLast(Response.success(r))
        }

        fun enqueueError(code: Int, msg: String) {
            val body = ResponseBody.create(null, """{"error":"$msg"}""")
            queue.addLast(Response.error(code, body))
        }

        override suspend fun chatCompletion(request: ChatRequest): Response<ChatResponse> {
            requests += request
            return queue.removeFirstOrNull() ?: error("No response enqueued")
        }

        override suspend fun chatCompletionStream(request: ChatRequest): Response<ResponseBody> =
            error("Not used in these tests")
    }

    /**
     * Test double that shadows [AiConfigRepository] by subclassing its surface.
     * Real construction of [AiConfigRepository] requires a [Context] (for
     * DataStore + EncryptedSharedPreferences); in a unit test we bypass that
     * entirely using [org.mockito.Mockito] or a Robolectric context. Here we
     * cheat with a ContextWrapper(null) — the production paths are never
     * exercised because we override every method the engine calls.
     */
    private class FakeAiConfigRepository(var config: AiConfig) :
        AiConfigRepository(android.content.ContextWrapper(null)) {
        override suspend fun current(): AiConfig = config
    }

    private class FakeDataQueryService : DataQueryService {
        var trendCalls = 0
        var correlationCalls = 0
        var metricCalls = 0

        override suspend fun queryMetric(args: QueryMetricArgs): MetricAggResult {
            metricCalls++
            return MetricAggResult(args.name, args.start, args.end, args.agg, 42.0, 7, "bpm")
        }

        override suspend fun getCorrelation(args: CorrelationArgs): CorrelationResult {
            correlationCalls++
            return CorrelationResult(args.metric_a, args.metric_b, 0.42, 30, "pearson")
        }

        override suspend fun getTrend(args: TrendArgs): TrendResult {
            trendCalls++
            return TrendResult(args.metric, slopePerDay = 0.3, rSquared = 0.55, windowDays = 14)
        }
    }
}
