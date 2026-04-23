package com.kozudigital.tilia.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.data.prefs.UserPrefsRepository
import com.kozudigital.tilia.domain.contract.AnalysisOrchestrator
import com.kozudigital.tilia.domain.contract.HealthSyncRepository
import com.kozudigital.tilia.domain.model.DashboardData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DashboardUiState {
    data object Loading : DashboardUiState
    data class Ready(
        val data: DashboardData,
        val focusMetric: HealthMetric = HealthMetric.STEPS,
        val syncing: Boolean = false,
        val errorMessage: String? = null,
    ) : DashboardUiState
    data class Error(val message: String) : DashboardUiState
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val healthSync: HealthSyncRepository,
    private val analysis: AnalysisOrchestrator,
    userPrefs: UserPrefsRepository,
) : ViewModel() {

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    val state: StateFlow<DashboardUiState> =
        combine(healthSync.observeDashboard(), userPrefs.focusMetric) { data, focus ->
            DashboardUiState.Ready(data = data, focusMetric = focus, syncing = _syncing.value)
                    as DashboardUiState
        }
            .catch { emit(DashboardUiState.Error(it.message ?: "Unknown error")) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState.Loading)

    fun sync() {
        if (_syncing.value) return
        viewModelScope.launch {
            _syncing.value = true
            runCatching { healthSync.syncNow() }
                .onFailure { Log.e(TAG, "sync failed", it) }
            // Kick off analysis regardless of sync result — if the DB has any
            // prior readings we can still produce correlations/trends.
            runCatching { analysis.refresh(windowDays = 365) }
                .onSuccess { Log.i(TAG, "analysis refresh complete") }
                .onFailure { Log.e(TAG, "analysis refresh failed", it) }
            _syncing.value = false
        }
    }

    companion object { private const val TAG = "PaionDash" }
}
