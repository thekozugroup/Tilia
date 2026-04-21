package com.paion.health.ui.trends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paion.health.data.health.HealthMetric
import com.paion.health.domain.contract.AnalysisOrchestrator
import com.paion.health.domain.contract.MovingAverages
import com.paion.health.domain.model.CorrelationMatrix
import com.paion.health.domain.model.LagCorrelation
import com.paion.health.domain.model.TrendSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private val HeatmapMetrics = listOf(
    HealthMetric.STEPS,
    HealthMetric.SLEEP_DURATION,
    HealthMetric.HRV_RMSSD,
    HealthMetric.RESTING_HEART_RATE,
    HealthMetric.ACTIVE_CALORIES,
    HealthMetric.EXERCISE_DURATION,
    HealthMetric.HYDRATION,
    HealthMetric.VO2_MAX,
)

data class TrendsUiState(
    val selectedMetric: HealthMetric = HealthMetric.STEPS,
    val series: List<Pair<Long, Double>> = emptyList(),
    val movingAverages: MovingAverages = MovingAverages(emptyList(), emptyList()),
    val summary: TrendSummary? = null,
    val correlation: CorrelationMatrix? = null,
    val lag: LagCorrelation? = null,
    val availableMetrics: List<HealthMetric> = HeatmapMetrics,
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
        viewModelScope.launch {
            val matrix = runCatching { orchestrator.correlations(HeatmapMetrics) }.getOrNull()
            _state.update { it.copy(correlation = matrix) }
        }
    }

    fun selectMetric(metric: HealthMetric) = load(metric)

    private fun load(metric: HealthMetric) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, selectedMetric = metric) }
            val series = runCatching { orchestrator.seriesFor(metric) }.getOrDefault(emptyList())
            val ma = runCatching { orchestrator.movingAverages(metric) }
                .getOrDefault(MovingAverages(emptyList(), emptyList()))
            val summary = runCatching { orchestrator.trendSummary(metric) }.getOrNull()
            val lag = runCatching {
                orchestrator.lagCorrelation(metric, HealthMetric.HRV_RMSSD)
            }.getOrNull()
            _state.update {
                it.copy(
                    series = series,
                    movingAverages = ma,
                    summary = summary,
                    lag = lag,
                    loading = false,
                )
            }
        }
    }
}
