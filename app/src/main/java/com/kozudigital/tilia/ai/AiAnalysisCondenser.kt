package com.kozudigital.tilia.ai

import com.kozudigital.tilia.analysis.AnalysisOutput
import com.kozudigital.tilia.analysis.Anomaly
import com.kozudigital.tilia.analysis.Correlation
import com.kozudigital.tilia.analysis.Stats
import com.kozudigital.tilia.analysis.Trend
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ln

/**
 * Packs a full Rust [AnalysisOutput] into a token-dense, LLM-friendly payload.
 *
 * The raw payload JSON for a 365-day / ~12-metric sync is typically 40–120 KB
 * (~10–30k tokens). Blind-truncating it at 4 KB (as the previous code path did)
 * either drops half the metrics or lands mid-object, which means the model gets
 * either partial signal or invalid JSON.
 *
 * This condenser strips everything that doesn't carry signal for one-shot
 * insight generation:
 *   • Per-trend: slope/day + per-week projection, r², Mann-Kendall Z/p, CI width,
 *     plus a qualitative direction tag so the model doesn't have to do sign math.
 *   • Per-correlation: keep only |pearson| ≥ [MIN_CORR] or p ≤ [MIN_CORR_P];
 *     drop self-pairs and duplicated mirrors (a↔b kept once).
 *   • Per-anomaly: keep top [MAX_ANOMALIES] by |score|, date-formatted.
 *   • Per-metric stats: mean/median/stddev/p25/p75/p95 + missing_day_ratio.
 *     Weekly / monthly means are dropped (LLM can call `query_metric` if needed).
 *   • Moving averages: compress to latest-value + 7d-ago delta — full series is
 *     redundant once trend + stats are already present.
 *   • Body composition (WEIGHT / BODY_FAT / LEAN_MASS) is surfaced in its own
 *     section so it can't be lost in a long alphabetical list.
 *
 * Output is a plain-text document with YAML-ish headers. Text beats JSON here
 * because:
 *   (a) less punctuation → fewer tokens per value,
 *   (b) the model doesn't need to treat this as structured input — it's a
 *       briefing, and the model's own reply is the only JSON we enforce.
 */
@Singleton
class AiAnalysisCondenser @Inject constructor() {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /**
     * Parse [payloadJson] (the raw Rust output stored on AnalysisSnapshotEntity)
     * and return a condensed text briefing suitable for the LLM.
     */
    fun condenseJson(payloadJson: String, windowDays: Int): String {
        val out = runCatching { json.decodeFromString(AnalysisOutput.serializer(), payloadJson) }
            .getOrNull()
            ?: return "ERROR: could not parse analysis payload."
        return condense(out, windowDays)
    }

    /** Build a condensed briefing from an already-decoded [AnalysisOutput]. */
    fun condense(out: AnalysisOutput, windowDays: Int): String = buildString {
        appendOverview(out, windowDays)
        appendBodyComposition(out)
        appendTrends(out)
        appendCorrelations(out)
        appendAnomalies(out)
        appendStats(out)
        appendMovingAverageTails(out)
    }

    // ---------- sections ----------

    private fun StringBuilder.appendOverview(out: AnalysisOutput, windowDays: Int) {
        val generatedAt = Instant.ofEpochMilli(out.generatedAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        append("# OVERVIEW\n")
        append("window_days: $windowDays\n")
        append("generated_at: $generatedAt\n")
        append("n_metrics: ${out.summaryStats.size}\n")
        append("n_trends: ${out.trends.size}\n")
        append("n_correlations_total: ${out.correlations.size}\n")
        append("n_anomalies_total: ${out.anomalies.size}\n\n")
    }

    private fun StringBuilder.appendBodyComposition(out: AnalysisOutput) {
        val bodyMetrics = setOf("WEIGHT", "BODY_FAT", "LEAN_MASS")
        val bcTrends = out.trends.filter { it.metric in bodyMetrics }
        val bcStats = out.summaryStats.filter { it.metric in bodyMetrics }
        if (bcTrends.isEmpty() && bcStats.isEmpty()) return
        append("# BODY_COMPOSITION\n")
        // Prefer latest stats + trend per metric.
        for (metric in listOf("WEIGHT", "BODY_FAT", "LEAN_MASS")) {
            val s = bcStats.firstOrNull { it.metric == metric } ?: continue
            val t = bcTrends.firstOrNull { it.metric == metric }
            append("- $metric: latest≈${q2(s.median)} mean=${q2(s.mean)} min=${q2(s.min)} max=${q2(s.max)} n=${s.count}")
            if (t != null) {
                val perWeek = t.slopePerDay * 7.0
                append(" slope/wk=${q3(perWeek)} r2=${q2(t.rSquared)} MKp=${q3(t.mannKendallP)} dir=${direction(t)}")
            }
            append("\n")
        }
        append("\n")
    }

    private fun StringBuilder.appendTrends(out: AnalysisOutput) {
        if (out.trends.isEmpty()) return
        append("# TRENDS (per metric)\n")
        // Sort by MK significance — most decisive first; stable trends fall through.
        val sorted = out.trends.sortedBy { it.mannKendallP }
        for (t in sorted) {
            val perWeek = t.slopePerDay * 7.0
            val ciWidth = t.slopeCiHigh - t.slopeCiLow
            append("- ${t.metric}: ")
            append("slope/day=${q4(t.slopePerDay)} slope/wk=${q3(perWeek)} ")
            append("ci=[${q4(t.slopeCiLow)},${q4(t.slopeCiHigh)}] ciW=${q4(ciWidth)} ")
            append("r2=${q2(t.rSquared)} MKz=${q2(t.mannKendallZ)} MKp=${q3(t.mannKendallP)} ")
            append("dir=${direction(t)}\n")
        }
        append("\n")
    }

    private fun StringBuilder.appendCorrelations(out: AnalysisOutput) {
        if (out.correlations.isEmpty()) return
        // De-duplicate a↔b mirrors, drop self-pairs, keep only signal-bearing.
        val seen = HashSet<String>()
        val filtered = out.correlations.asSequence()
            .filter { it.metricA != it.metricB }
            .filter { abs(it.pearson) >= MIN_CORR || it.pValue <= MIN_CORR_P }
            .filter { it.n >= MIN_CORR_N }
            .filter {
                val key = listOf(it.metricA, it.metricB).sorted().joinToString("|")
                seen.add(key)
            }
            .sortedByDescending { abs(it.pearson) }
            .take(MAX_CORRELATIONS)
            .toList()
        if (filtered.isEmpty()) {
            append("# CORRELATIONS\n(none above |r|=$MIN_CORR or p<=$MIN_CORR_P with n>=$MIN_CORR_N)\n\n")
            return
        }
        append("# CORRELATIONS (filtered, top ${filtered.size})\n")
        for (c in filtered) {
            append("- ${c.metricA}~${c.metricB}: ")
            append("r=${q2(c.pearson)} rho=${q2(c.spearman)} ")
            append("lag=${c.bestLagDays}d lagR=${q2(c.bestLagCorr)} ")
            append("p=${q3(c.pValue)} n=${c.n}\n")
        }
        append("\n")
    }

    private fun StringBuilder.appendAnomalies(out: AnalysisOutput) {
        if (out.anomalies.isEmpty()) return
        val top = out.anomalies
            .sortedByDescending { abs(it.score) }
            .take(MAX_ANOMALIES)
        append("# ANOMALIES (top ${top.size} by |score|)\n")
        for (a in top) {
            val day = Instant.ofEpochMilli(a.ts)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            append("- ${a.metric} ${day}: value=${q2(a.value)} score=${q2(a.score)} kind=${a.kind}\n")
        }
        append("\n")
    }

    private fun StringBuilder.appendStats(out: AnalysisOutput) {
        if (out.summaryStats.isEmpty()) return
        append("# STATS (per metric)\n")
        // Drop metrics with too few points — they add tokens without informing anything.
        val useful = out.summaryStats.filter { it.count >= MIN_STATS_N }
            .sortedBy { it.metric }
        for (s in useful) {
            append("- ${s.metric}: ")
            append("n=${s.count} mean=${q2(s.mean)} med=${q2(s.median)} sd=${q2(s.stddev)} ")
            append("min=${q2(s.min)} p25=${q2(s.p25)} p75=${q2(s.p75)} p95=${q2(s.p95)} max=${q2(s.max)} ")
            append("missRatio=${q2(s.missingDayRatio)}\n")
        }
        append("\n")
    }

    private fun StringBuilder.appendMovingAverageTails(out: AnalysisOutput) {
        if (out.movingAverages.isEmpty()) return
        append("# MA7_TAIL (latest 7-day moving avg, last value + 7d-ago delta)\n")
        for ((metric, series) in out.movingAverages.toSortedMap()) {
            if (series.size < 2) continue
            val last = series.last()
            val lastVal = last.getOrNull(1) ?: continue
            // series entries are [ts_ms, value] pairs (List<Double>).
            // Pick the point closest to 7 days before `last.ts`.
            val lastTs = last.getOrNull(0) ?: continue
            val target = lastTs - 7.0 * 86_400_000.0
            val ago = series.minByOrNull { pair -> abs((pair.getOrNull(0) ?: 0.0) - target) }
            val agoVal = ago?.getOrNull(1)
            val delta = if (agoVal != null) lastVal - agoVal else Double.NaN
            val pct = if (agoVal != null && abs(agoVal) > 1e-9)
                ((lastVal - agoVal) / agoVal) * 100.0 else Double.NaN
            append("- $metric: now=${q2(lastVal)} ")
            if (!delta.isNaN()) append("Δ7d=${q2(delta)} ")
            if (!pct.isNaN()) append("Δ7d%=${q1(pct)}")
            append("\n")
        }
        append("\n")
    }

    // ---------- helpers ----------

    /**
     * Qualitative direction tag from regression slope + Mann-Kendall.
     * Keeps the model from having to interpret small noisy slopes.
     */
    private fun direction(t: Trend): String {
        if (t.mannKendallP > 0.1) return "flat"
        val sign = t.slopePerDay
        // Normalise slope-per-day against CI width to get a noise-robust signal.
        val ciW = (t.slopeCiHigh - t.slopeCiLow).takeIf { it > 0 } ?: 1e-9
        val snr = abs(sign) / ciW
        val tag = when {
            snr >= 1.5 -> if (sign > 0) "up_strong" else "down_strong"
            snr >= 0.5 -> if (sign > 0) "up_mild" else "down_mild"
            else -> "flat"
        }
        return tag
    }

    private fun q1(x: Double): String = if (x.isFinite()) "%.1f".format(x) else "nan"
    private fun q2(x: Double): String = if (x.isFinite()) "%.2f".format(x) else "nan"
    private fun q3(x: Double): String = if (x.isFinite()) "%.3f".format(x) else "nan"
    private fun q4(x: Double): String = if (x.isFinite()) "%.4f".format(x) else "nan"

    companion object {
        /** Keep correlations where |pearson| >= this OR p <= [MIN_CORR_P]. */
        const val MIN_CORR = 0.3
        const val MIN_CORR_P = 0.05
        const val MIN_CORR_N = 14
        const val MAX_CORRELATIONS = 12
        const val MAX_ANOMALIES = 10
        const val MIN_STATS_N = 5

        /**
         * Safety cap — if a pathological payload blows past this many chars,
         * truncate. Far above the realistic upper bound for 20 metrics.
         */
        const val MAX_OUTPUT_CHARS = 12_000

        /**
         * Rough token estimate used by diagnostics. ~4 chars/token is the
         * standard heuristic for English text.
         */
        fun approxTokens(s: String): Int = (s.length / 4.0).toInt()

        /** ln for callers that want log-scale budget math. */
        @Suppress("unused") private fun lnSafe(x: Double) = if (x > 0) ln(x) else 0.0
    }
}
