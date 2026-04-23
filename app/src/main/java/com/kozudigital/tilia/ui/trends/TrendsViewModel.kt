package com.kozudigital.tilia.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.contract.AnalysisOrchestrator
import com.kozudigital.tilia.domain.contract.MovingAverages
import com.kozudigital.tilia.domain.model.CorrelationMatrix
import com.kozudigital.tilia.domain.model.LagCorrelation
import com.kozudigital.tilia.domain.model.TrendDirection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import javax.inject.Inject

/**
 * Default set of trend-able metrics, grouped for the chip row.
 * Includes body composition (weight / body fat / lean mass) so users can see
 * those trajectories alongside activity and cardio signals.
 */
private val TrendableMetrics = listOf(
    // Activity
    HealthMetric.STEPS,
    HealthMetric.ACTIVE_CALORIES,
    HealthMetric.EXERCISE_DURATION,
    // Sleep & recovery
    HealthMetric.SLEEP_DURATION,
    HealthMetric.HRV_RMSSD,
    HealthMetric.RESTING_HEART_RATE,
    // Cardio fitness
    HealthMetric.VO2_MAX,
    // Body composition
    HealthMetric.WEIGHT,
    HealthMetric.BODY_FAT,
    HealthMetric.LEAN_MASS,
    // Hydration
    HealthMetric.HYDRATION,
)

/**
 * Unified, human-readable trend story derived from a single source (the series
 * itself). Replaces the old split between `TrendSummary.direction` (slope-based)
 * and locally-computed pct change, which could disagree and produce nonsense
 * like "Trending down · +12% over the last year".
 */
data class TrendStory(
    val direction: TrendDirection,
    val pctChange: Int?,        // first-quartile mean vs last-quartile mean
    val current: Double?,       // most recent point
    val baseline: Double?,      // 28-day trailing average
    val best: Double?,          // max in window
    val worst: Double?,         // min in window
    val startMs: Long?,
    val endMs: Long?,
    val confidence: Confidence,
) {
    enum class Confidence { Strong, Mild, Noisy, Insufficient }
}

data class TrendsUiState(
    val selectedMetric: HealthMetric = HealthMetric.STEPS,
    val series: List<Pair<Long, Double>> = emptyList(),
    val movingAverages: MovingAverages = MovingAverages(emptyList(), emptyList()),
    val story: TrendStory? = null,
    val correlation: CorrelationMatrix? = null,
    val lag: LagCorrelation? = null,
    val availableMetrics: List<HealthMetric> = TrendableMetrics,
    val loading: Boolean = true,
)

@HiltViewModel
class TrendsViewModel @Inject constructor(
    private val orchestrator: AnalysisOrchestrator,
) : ViewModel() {

    private val _state = MutableStateFlow(TrendsUiState())
    val state: StateFlow<TrendsUiState> = _state.asStateFlow()

    init {
        load(HealthMetric.STEPS)
    }

    fun selectMetric(metric: HealthMetric) = load(metric)

    private fun load(metric: HealthMetric) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, selectedMetric = metric) }
            val series = runCatching { orchestrator.seriesFor(metric) }.getOrDefault(emptyList())
            val ma = runCatching { orchestrator.movingAverages(metric) }
                .getOrDefault(MovingAverages(emptyList(), emptyList()))
            val story = buildStory(series, ma)
            _state.update {
                it.copy(
                    series = series,
                    movingAverages = ma,
                    story = story,
                    loading = false,
                )
            }
        }
    }

    /**
     * Derive the trend narrative from the series itself so direction and
     * pct-change can never disagree. Uses the 7-day MA (if available) for
     * quartile comparison to de-noise — otherwise falls back to raw.
     */
    private fun buildStory(
        series: List<Pair<Long, Double>>,
        ma: MovingAverages,
    ): TrendStory {
        if (series.size < 8) {
            return TrendStory(
                direction = TrendDirection.Flat,
                pctChange = null,
                current = series.lastOrNull()?.second,
                baseline = null,
                best = null,
                worst = null,
                startMs = series.firstOrNull()?.first,
                endMs = series.lastOrNull()?.first,
                confidence = TrendStory.Confidence.Insufficient,
            )
        }
        val smoothed = ma.ma7.takeIf { it.size >= series.size / 2 }?.map { it.second }
            ?: series.map { it.second }
        val q = smoothed.size / 4
        val firstMean = smoothed.take(q).average()
        val lastMean = smoothed.takeLast(q).average()
        val pct: Int? = if (abs(firstMean) < 1e-9) null
            else (((lastMean - firstMean) / firstMean) * 100).roundToInt()

        val direction = when {
            pct == null -> TrendDirection.Flat
            pct > 3 -> TrendDirection.Up
            pct < -3 -> TrendDirection.Down
            else -> TrendDirection.Flat
        }

        // Confidence: compare signal (|pct|) to noise (coefficient of variation
        // of the raw series). Higher signal-to-noise → Strong.
        val rawMean = series.map { it.second }.average()
        val rawStd = run {
            val mean = rawMean
            val variance = series.map { (it.second - mean) * (it.second - mean) }.average()
            kotlin.math.sqrt(variance)
        }
        val cv = if (rawMean != 0.0) rawStd / abs(rawMean) else Double.POSITIVE_INFINITY
        val snr = if (cv > 0) (abs(pct ?: 0) / 100.0) / cv else 0.0
        val confidence = when {
            pct == null -> TrendStory.Confidence.Insufficient
            snr >= 0.6 -> TrendStory.Confidence.Strong
            snr >= 0.25 -> TrendStory.Confidence.Mild
            else -> TrendStory.Confidence.Noisy
        }

        // 28-day baseline from trailing window.
        val endMs = series.last().first
        val dayMs = 86_400_000L
        val baselineWindow = series.filter { it.first >= endMs - dayMs * 28 }
        val baseline = if (baselineWindow.size >= 3) baselineWindow.map { it.second }.average() else null

        return TrendStory(
            direction = direction,
            pctChange = pct,
            current = series.last().second,
            baseline = baseline,
            best = series.maxOfOrNull { it.second },
            worst = series.minOfOrNull { it.second },
            startMs = series.first().first,
            endMs = endMs,
            confidence = confidence,
        )
    }
}
