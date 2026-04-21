package com.paion.health.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paion.health.domain.contract.HealthSyncRepository
import com.paion.health.domain.model.DashboardData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface DashboardUiState {
    data object Loading : DashboardUiState
    data class Ready(
        val data: DashboardData,
        val syncing: Boolean = false,
        val errorMessage: String? = null,
    ) : DashboardUiState
    data class Error(val message: String) : DashboardUiState
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val healthSync: HealthSyncRepository,
) : ViewModel() {

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    val state: StateFlow<DashboardUiState> = healthSync.observeDashboard()
        .map<DashboardData, DashboardUiState> { DashboardUiState.Ready(it, _syncing.value) }
        .catch { emit(DashboardUiState.Error(it.message ?: "Unknown error")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState.Loading)

    fun sync() {
        if (_syncing.value) return
        viewModelScope.launch {
            _syncing.value = true
            runCatching { healthSync.syncNow() }
            _syncing.value = false
        }
    }
}
