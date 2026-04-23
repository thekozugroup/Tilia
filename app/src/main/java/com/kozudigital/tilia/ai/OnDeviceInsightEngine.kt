package com.kozudigital.tilia.ai

import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snapshot of the on-device Gemini Nano model state, surfaced to the UI so
 * Settings can show "Ready" / "Downloadable" / "Downloading 62%" / "Unavailable".
 */
sealed interface OnDeviceAvailability {
    data object Ready : OnDeviceAvailability
    data object Downloadable : OnDeviceAvailability
    data class Downloading(val bytesDownloaded: Long, val bytesTotal: Long) : OnDeviceAvailability
    data class Unavailable(val reason: String) : OnDeviceAvailability
}

/**
 * Streaming event surfaced by [OnDeviceInsightEngine.downloadModel].
 */
sealed interface DownloadProgress {
    data class Started(val totalBytes: Long) : DownloadProgress
    data class Progress(val bytesDownloaded: Long) : DownloadProgress
    data object Completed : DownloadProgress
    data class Failed(val message: String) : DownloadProgress
}

/**
 * On-device [InsightResult] producer backed by Google ML Kit GenAI's Prompt
 * API (Gemini Nano via AICore). Surface-compatible with the cloud
 * [InsightEngine] so [InsightEngineFacade] can pick one at call time based on
 * [AiConfig.backend].
 *
 * Key differences from the cloud path:
 *  - No chat/messages shape — the full system + user prompt is concatenated
 *    into a single [TextPart].
 *  - No tool calling — tools were used on the cloud path to backfill missing
 *    data; on-device we rely purely on the pre-computed briefing from
 *    [AiAnalysisCondenser]. Keep the briefing rich.
 *  - No JSON mode — we still ask for a JSON object and defensively extract
 *    it, the same way the cloud engine does.
 *  - 4,000-token input / 256-token output cap per Google's published limits.
 */
@Singleton
class OnDeviceInsightEngine @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    // Lazy: some devices (unlocked bootloader, unsupported SKUs) throw when
    // [Generation.getClient] is called. Defer until first use, and catch.
    @Volatile private var cachedModel: GenerativeModel? = null

    private fun model(): GenerativeModel =
        cachedModel ?: synchronized(this) {
            cachedModel ?: Generation.getClient().also { cachedModel = it }
        }

    /**
     * Check whether the on-device model is usable right now.
     *
     * Safe to call from any coroutine; hops to [Dispatchers.Default] internally.
     * Returns [OnDeviceAvailability.Unavailable] with a human-readable reason
     * on any ML Kit exception so the UI can render a helpful message rather
     * than crashing.
     */
    suspend fun availability(): OnDeviceAvailability = withContext(Dispatchers.Default) {
        runCatching {
            when (model().checkStatus()) {
                FeatureStatus.AVAILABLE -> OnDeviceAvailability.Ready
                FeatureStatus.DOWNLOADABLE -> OnDeviceAvailability.Downloadable
                FeatureStatus.DOWNLOADING -> OnDeviceAvailability.Downloading(0, 0)
                FeatureStatus.UNAVAILABLE -> OnDeviceAvailability.Unavailable(
                    "Gemini Nano isn't supported on this device."
                )
                else -> OnDeviceAvailability.Unavailable("Unknown status.")
            }
        }.getOrElse { t ->
            OnDeviceAvailability.Unavailable(t.friendlyMessage())
        }
    }

    /**
     * Kick off a model download. Emits [DownloadProgress] events as the
     * weights stream in. The ML Kit client itself does not expose a cancel
     * hook on the returned Flow — the coroutine must be cancelled to abort.
     */
    fun downloadModel(): Flow<DownloadProgress> = flow {
        val total = java.util.concurrent.atomic.AtomicLong(0L)
        try {
            model().download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        total.set(status.bytesToDownload)
                        emit(DownloadProgress.Started(status.bytesToDownload))
                    }
                    is DownloadStatus.DownloadProgress -> {
                        emit(DownloadProgress.Progress(status.totalBytesDownloaded))
                    }
                    is DownloadStatus.DownloadCompleted -> {
                        emit(DownloadProgress.Completed)
                    }
                    is DownloadStatus.DownloadFailed -> {
                        emit(DownloadProgress.Failed(status.e.friendlyMessage()))
                    }
                }
            }
        } catch (t: Throwable) {
            emit(DownloadProgress.Failed(t.friendlyMessage()))
        }
    }.flowOn(Dispatchers.Default)

    /**
     * One-shot insight generation. Mirrors [InsightEngine.generate] — same
     * return type, same parse logic — so [InsightEngineFacade] can swap
     * backends without touching its own code.
     */
    suspend fun generate(
        analysisSummary: String,
        rawDataSummary: String,
        windowDays: Int,
        userGoal: String? = null,
        temperature: Float = 0.4f,
        maxOutputTokens: Int = 512,
    ): InsightResult = withContext(Dispatchers.Default) {
        Log.d(TAG, "generate() start | briefing=${analysisSummary.length}ch rawData=${rawDataSummary.length}ch temp=$temperature maxOut=$maxOutputTokens")
        val status = availability()
        Log.d(TAG, "generate() availability=$status")
        if (status !is OnDeviceAvailability.Ready) {
            return@withContext InsightResult.Error(
                when (status) {
                    is OnDeviceAvailability.Downloadable ->
                        "Gemini Nano isn't downloaded yet. Open Settings to download it."
                    is OnDeviceAvailability.Downloading ->
                        "Gemini Nano is still downloading. Try again in a minute."
                    is OnDeviceAvailability.Unavailable -> status.reason
                    OnDeviceAvailability.Ready -> "" // impossible — handled above
                }
            )
        }

        val prompt = buildPrompt(
            analysisSummary = analysisSummary,
            rawDataSummary = rawDataSummary,
            windowDays = windowDays,
            userGoal = userGoal,
        )

        val request = GenerateContentRequest.Builder(TextPart(prompt)).also { b ->
            b.temperature = temperature
            b.maxOutputTokens = maxOutputTokens
        }.build()

        // `checkStatus()` is known to optimistically report AVAILABLE while
        // the specific Prompt API feature descriptor (Feature 2004 / nano-v3)
        // is still being fetched from Google's config server. Force a
        // `download()` round-trip so the feature is resolved before we call
        // `generateContent()` — otherwise the call hangs inside
        // LlmModelDownloader retrying 606-FEATURE_NOT_FOUND.
        val ensured = runCatching {
            withTimeout(15_000L) {
                model().download().collect { /* drain; completion => ready */ }
            }
        }
        ensured.exceptionOrNull()?.let { t ->
            if (t is TimeoutCancellationException) {
                Log.w(TAG, "generate() download() precheck timed out — feature likely not provisioned")
                return@withContext InsightResult.Error(
                    "Gemini Nano is still being provisioned by AICore on this device. " +
                        "Open the Android AICore app, confirm Gemini Nano v3 is downloaded, " +
                        "reboot, and try again. Meanwhile you can switch to Cloud in Settings."
                )
            }
            Log.w(TAG, "generate() download() precheck failed: ${t.message}")
        }

        Log.d(TAG, "generate() calling ML Kit with prompt length=${prompt.length}")
        val response = runCatching {
            // Hard cap so a silent AICore stall surfaces to the UI instead of
            // hanging forever. 60 s is generous for Nano (~20-30 s typical).
            withTimeout(60_000L) { model().generateContent(request) }
        }.getOrElse {
            Log.e(TAG, "generate() ML Kit threw", it)
            if (it is TimeoutCancellationException) {
                return@withContext InsightResult.Error(
                    "On-device generation timed out. AICore may still be provisioning " +
                        "Gemini Nano. Try switching to Cloud in Settings."
                )
            }
            return@withContext InsightResult.Error(it.friendlyMessage(), it)
        }

        val text = response.candidates.firstOrNull()?.text.orEmpty().trim()
        Log.d(TAG, "generate() ML Kit returned ${text.length}ch: ${text.take(200)}")
        if (text.isBlank()) {
            return@withContext InsightResult.Error("Gemini Nano returned empty content.")
        }
        val parsed = parseInsight(text, model = "gemini-nano")
        Log.d(TAG, "generate() parseInsight → $parsed")
        parsed
    }

    private companion object {
        const val TAG = "OnDeviceInsight"
    }

    /**
     * Combined system + user prompt as a single text blob. Gemini Nano has
     * no dedicated system role — prepending the system prompt and marking
     * the user section clearly is the recommended pattern.
     */
    private fun buildPrompt(
        analysisSummary: String,
        rawDataSummary: String,
        windowDays: Int,
        userGoal: String?,
    ): String = buildString {
        append(Prompts.SYSTEM_PROMPT.trim())
        append("\n\n---\n\n")
        append(
            Prompts.insightGenerationPrompt(
                analysisSummary = analysisSummary,
                rawDataSummary = rawDataSummary,
                windowDays = windowDays,
                userGoal = userGoal,
            )
        )
        append("\n\nIMPORTANT: Respond with ONLY the JSON object. No preface, no code fences.")
    }

    private fun parseInsight(content: String, model: String): InsightResult {
        val jsonText = extractJsonObject(content)
            ?: return InsightResult.Error("No JSON object in Nano reply")
        val parsed = runCatching { json.parseToJsonElement(jsonText).jsonObject }
            .getOrElse { return InsightResult.Error("Invalid JSON from Nano: ${it.message}", it) }

        val headline = parsed["headline"]?.jsonPrimitive?.contentOrNull()
            ?: return InsightResult.Error("Missing headline from Nano")
        val bodyText = parsed["body"]?.jsonPrimitive?.contentOrNull()
            ?: return InsightResult.Error("Missing body from Nano")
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
                // On-device inference has no server-returned token count —
                // leave at 0. Can swap in countTokens() later if we care.
                totalTokens = 0,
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
}

/**
 * Map common AICore error paths to user-readable strings. Covers the "model
 * not installed", "device unsupported", "out of disk", "quota exceeded" cases
 * so the Settings/Insights screens don't surface raw stack traces.
 */
private fun Throwable.friendlyMessage(): String {
    if (this is GenAiException) {
        return when (errorCode) {
            GenAiException.ErrorCode.NOT_AVAILABLE ->
                "Gemini Nano isn't available on this device yet."
            GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE ->
                "Not enough disk space to download Gemini Nano (~2 GB)."
            GenAiException.ErrorCode.BUSY ->
                "AICore is busy. Try again in a moment."
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
                "Daily on-device AI quota reached. Try tomorrow."
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED ->
                "On-device AI is blocked in the background. Keep the app open."
            GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE ->
                "Your AICore system components are out of date — update via Play Store."
            GenAiException.ErrorCode.REQUEST_TOO_LARGE ->
                "The briefing was too long for on-device inference. Try again after a sync."
            GenAiException.ErrorCode.AICORE_INCOMPATIBLE ->
                "This device's AICore isn't compatible with Gemini Nano."
            else -> message ?: "On-device AI error (code $errorCode)."
        }
    }
    return message ?: this::class.java.simpleName
}
