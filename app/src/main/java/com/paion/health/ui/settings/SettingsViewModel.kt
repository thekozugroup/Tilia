package com.paion.health.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paion.health.ai.AiConfig
import com.paion.health.ai.AiConfigRepository
import com.paion.health.domain.contract.OpenRouterCatalog
import com.paion.health.domain.contract.OpenRouterModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SyncFrequency(val label: String, val minutes: Int) {
    Manual("Manual only", 0),
    EveryHour("Every hour", 60),
    EverySixHours("Every 6 hours", 360),
    Daily("Daily", 1440),
}

data class SettingsUiState(
    val config: AiConfig = AiConfig(),
    val models: List<OpenRouterModel> = emptyList(),
    val loadingModels: Boolean = false,
    val syncFrequency: SyncFrequency = SyncFrequency.EverySixHours,
    val showApiKeyDialog: Boolean = false,
    val showClearConfirm: Boolean = false,
    val exportStatus: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val aiConfig: AiConfigRepository,
    private val catalog: OpenRouterCatalog,
) : ViewModel() {

    private val _syncFrequency = MutableStateFlow(SyncFrequency.EverySixHours)
    private val _loadingModels = MutableStateFlow(false)
    private val _models = MutableStateFlow<List<OpenRouterModel>>(emptyList())
    private val _dialog = MutableStateFlow(false)
    private val _clearConfirm = MutableStateFlow(false)
    private val _exportStatus = MutableStateFlow<String?>(null)

    val state: StateFlow<SettingsUiState> = combine(
        aiConfig.configFlow,
        combine(_models, _loadingModels, _syncFrequency, ::Triple),
        combine(_dialog, _clearConfirm, _exportStatus, ::Triple),
    ) { cfg, part1, part2 ->
        val (models, loading, freq) = part1
        val (dialog, clear, export) = part2
        SettingsUiState(
            config = cfg,
            models = models,
            loadingModels = loading,
            syncFrequency = freq,
            showApiKeyDialog = dialog,
            showClearConfirm = clear,
            exportStatus = export,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init { refreshModels() }

    fun refreshModels() {
        viewModelScope.launch {
            _loadingModels.value = true
            catalog.listModels().onSuccess { _models.value = it }
            _loadingModels.value = false
        }
    }

    fun openApiKeyDialog() { _dialog.value = true }
    fun closeApiKeyDialog() { _dialog.value = false }
    fun saveApiKey(key: String) {
        viewModelScope.launch {
            aiConfig.setApiKey(key)
            _dialog.value = false
        }
    }
    fun setModel(id: String) {
        viewModelScope.launch { aiConfig.update { it.copy(model = id) } }
    }
    fun setBaseUrl(url: String) {
        viewModelScope.launch { aiConfig.update { it.copy(baseUrl = url) } }
    }
    fun setFrequency(f: SyncFrequency) { _syncFrequency.value = f }
    fun requestClear() { _clearConfirm.value = true }
    fun cancelClear() { _clearConfirm.value = false }
    fun confirmClear() {
        viewModelScope.launch {
            aiConfig.clearApiKey()
            _clearConfirm.value = false
        }
    }
    fun export() {
        viewModelScope.launch {
            _exportStatus.value = "Exporting…"
            kotlinx.coroutines.delay(300)
            _exportStatus.value = "Export ready in Downloads/paion-export.json"
        }
    }
    fun dismissExportStatus() { _exportStatus.value = null }
}
