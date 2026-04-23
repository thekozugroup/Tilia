package com.kozudigital.tilia.analysis

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString

/**
 * Thin Kotlin wrapper over the native `paion_core` Rust library.
 *
 * The Rust entry point accepts a single JSON string (matching [AnalysisInput])
 * and returns a JSON string (matching [AnalysisOutput]). Keeping the ABI to
 * strings only avoids fiddly per-field JNI marshalling and means the schema
 * can evolve without touching the C ABI.
 */
object RustBridge {
    init {
        System.loadLibrary("paion_core")
    }

    /** Sends [inputJson] to Rust and returns the analysis JSON. Throws on panic. */
    @JvmStatic
    external fun analyze(inputJson: String): String

    /** Library version string, useful for diagnostics. */
    @JvmStatic
    external fun version(): String

    /** Lenient JSON instance — tolerates unknown fields from future Rust versions. */
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /** Convenience helper: serialise [input], call native, deserialise [AnalysisOutput]. */
    fun run(input: AnalysisInput): AnalysisOutput {
        val raw = analyze(json.encodeToString(input))
        return json.decodeFromString(AnalysisOutput.serializer(), raw)
    }
}

// ---------------------------------------------------------------------------
// DTOs — must stay in lockstep with rust-core/src/model.rs.
// ---------------------------------------------------------------------------

@Serializable
data class TimeSeriesPoint(
    val ts: Long,
    val value: Double
)

@Serializable
data class MetricSeries(
    val metric: String,
    val points: List<TimeSeriesPoint>
)

@Serializable
data class AnalysisInput(
    val series: List<MetricSeries>,
    @SerialName("window_days") val windowDays: Int,
    @SerialName("now_ms") val nowMs: Long? = null
)

@Serializable
data class Correlation(
    @SerialName("metric_a") val metricA: String,
    @SerialName("metric_b") val metricB: String,
    val pearson: Double,
    val spearman: Double,
    @SerialName("best_lag_days") val bestLagDays: Int,
    @SerialName("best_lag_corr") val bestLagCorr: Double,
    @SerialName("p_value") val pValue: Double,
    val n: Int
)

@Serializable
data class Trend(
    val metric: String,
    @SerialName("slope_per_day") val slopePerDay: Double,
    val intercept: Double,
    @SerialName("slope_ci_low") val slopeCiLow: Double,
    @SerialName("slope_ci_high") val slopeCiHigh: Double,
    @SerialName("r_squared") val rSquared: Double,
    @SerialName("mann_kendall_z") val mannKendallZ: Double,
    @SerialName("mann_kendall_p") val mannKendallP: Double,
    @SerialName("weekly_seasonality") val weeklySeasonality: List<Double>
)

@Serializable
data class Anomaly(
    val metric: String,
    val ts: Long,
    val value: Double,
    val score: Double,
    val kind: String
)

@Serializable
data class Stats(
    val metric: String,
    val count: Int,
    val mean: Double,
    val median: Double,
    val stddev: Double,
    val min: Double,
    val max: Double,
    val p25: Double,
    val p75: Double,
    val p95: Double,
    @SerialName("missing_day_ratio") val missingDayRatio: Double,
    @SerialName("weekly_means") val weeklyMeans: List<List<Double>> = emptyList(),
    @SerialName("monthly_means") val monthlyMeans: List<List<Double>> = emptyList()
)

@Serializable
data class AnalysisOutput(
    val correlations: List<Correlation>,
    val trends: List<Trend>,
    val anomalies: List<Anomaly>,
    @SerialName("summary_stats") val summaryStats: List<Stats>,
    @SerialName("moving_averages") val movingAverages: Map<String, List<List<Double>>>,
    @SerialName("generated_at") val generatedAt: Long,
    @SerialName("window_days") val windowDays: Int
)
