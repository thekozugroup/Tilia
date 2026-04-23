package com.kozudigital.tilia.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.contract.AnalysisOrchestrator
import com.kozudigital.tilia.domain.contract.MovingAverages
import com.kozudigital.tilia.domain.model.TrendSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State for a single-metric deep-dive screen. Loads the raw daily series, the
 * 7/28-day moving averages, and the OLS trend summary from the analysis
 * orchestrator so the UI can render a Fitbit-style hero chart with overlays.
 */
data class MetricDetailUiState(
    val metric: HealthMetric? = null,
    val loading: Boolean = true,
    val series: List<Pair<Long, Double>> = emptyList(),
    val ma7: List<Pair<Long, Double>> = emptyList(),
    val ma28: List<Pair<Long, Double>> = emptyList(),
    val trend: TrendSummary? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class MetricDetailViewModel @Inject constructor(
    private val analysis: AnalysisOrchestrator,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(MetricDetailUiState())
    val state: StateFlow<MetricDetailUiState> = _state.asStateFlow()

    init {
        val name: String = savedStateHandle["metric"] ?: ""
        val metric = runCatching { HealthMetric.valueOf(name) }.getOrNull()
        if (metric == null) {
            _state.value = MetricDetailUiState(
                loading = false,
                errorMessage = "Unknown metric: $name",
            )
        } else {
            load(metric)
        }
    }

    fun reload() {
        val m = _state.value.metric ?: return
        load(m)
    }

    private fun load(metric: HealthMetric) {
        _state.update { it.copy(metric = metric, loading = true, errorMessage = null) }
        viewModelScope.launch {
            runCatching {
                val series = analysis.seriesFor(metric)
                val mas: MovingAverages = analysis.movingAverages(metric)
                val trend = analysis.trendSummary(metric)
                Triple(series, mas, trend)
            }.onSuccess { (series, mas, trend) ->
                _state.update {
                    it.copy(
                        loading = false,
                        series = series,
                        ma7 = mas.ma7,
                        ma28 = mas.ma28,
                        trend = trend,
                    )
                }
            }.onFailure { t ->
                _state.update { it.copy(loading = false, errorMessage = t.message) }
            }
        }
    }
}
