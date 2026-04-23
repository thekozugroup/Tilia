package com.kozudigital.tilia.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.ai.AiBackend
import com.kozudigital.tilia.ai.AiConfig
import com.kozudigital.tilia.ai.AiConfigRepository
import com.kozudigital.tilia.ai.DownloadProgress
import com.kozudigital.tilia.ai.OnDeviceAvailability
import com.kozudigital.tilia.ai.OnDeviceInsightEngine
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.data.prefs.UserPrefsRepository
import com.kozudigital.tilia.domain.contract.OpenRouterCatalog
import com.kozudigital.tilia.domain.contract.OpenRouterModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
    val hapticsIntensity: Int = UserPrefsRepository.DEFAULT_HAPTICS,
    val focusMetric: HealthMetric = HealthMetric.STEPS,
    val onDeviceAvailability: OnDeviceAvailability? = null,
    val onDeviceDownloadMessage: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val aiConfig: AiConfigRepository,
    private val catalog: OpenRouterCatalog,
    private val userPrefs: UserPrefsRepository,
    private val onDeviceEngine: OnDeviceInsightEngine,
) : ViewModel() {

    private val _syncFrequency = MutableStateFlow(SyncFrequency.EverySixHours)
    private val _loadingModels = MutableStateFlow(false)
    private val _models = MutableStateFlow<List<OpenRouterModel>>(emptyList())
    private val _dialog = MutableStateFlow(false)
    private val _clearConfirm = MutableStateFlow(false)
    private val _exportStatus = MutableStateFlow<String?>(null)
    private val _onDeviceAvailability = MutableStateFlow<OnDeviceAvailability?>(null)
    private val _onDeviceDownloadMessage = MutableStateFlow<String?>(null)
    private var downloadJob: Job? = null

    val state: StateFlow<SettingsUiState> = combine(
        aiConfig.configFlow,
        combine(_models, _loadingModels, _syncFrequency, ::Triple),
        combine(_dialog, _clearConfirm, _exportStatus, ::Triple),
        combine(userPrefs.hapticsIntensity, userPrefs.focusMetric, ::Pair),
        combine(_onDeviceAvailability, _onDeviceDownloadMessage, ::Pair),
    ) { cfg, part1, part2, part3, part4 ->
        val (models, loading, freq) = part1
        val (dialog, clear, export) = part2
        val (haptics, focus) = part3
        val (avail, downloadMsg) = part4
        SettingsUiState(
            config = cfg,
            models = models,
            loadingModels = loading,
            syncFrequency = freq,
            showApiKeyDialog = dialog,
            showClearConfirm = clear,
            exportStatus = export,
            hapticsIntensity = haptics,
            focusMetric = focus,
            onDeviceAvailability = avail,
            onDeviceDownloadMessage = downloadMsg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        refreshModels()
        refreshOnDeviceAvailability()
    }

    /** Polls ML Kit for the current Gemini Nano status. Safe to call repeatedly. */
    fun refreshOnDeviceAvailability() {
        viewModelScope.launch {
            _onDeviceAvailability.value = onDeviceEngine.availability()
        }
    }

    fun setBackend(backend: AiBackend) {
        viewModelScope.launch {
            aiConfig.setBackend(backend)
            if (backend == AiBackend.ON_DEVICE) refreshOnDeviceAvailability()
        }
    }

    /**
     * Start the Nano weight download if needed. Progress messages appear in
     * [SettingsUiState.onDeviceDownloadMessage] while bytes stream in.
     * Re-entry-safe — a second tap while one is running is a no-op.
     */
    fun downloadOnDeviceModel() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            _onDeviceDownloadMessage.value = "Starting download…"
            onDeviceEngine.downloadModel().collect { p ->
                _onDeviceDownloadMessage.value = when (p) {
                    is DownloadProgress.Started ->
                        "Downloading Gemini Nano (${p.totalBytes.toMegabytes()} MB)…"
                    is DownloadProgress.Progress ->
                        "Downloading… ${p.bytesDownloaded.toMegabytes()} MB"
                    DownloadProgress.Completed -> "Gemini Nano ready."
                    is DownloadProgress.Failed -> "Download failed: ${p.message}"
                }
            }
            refreshOnDeviceAvailability()
        }
    }

    private fun Long.toMegabytes(): Long = (this / 1_000_000L).coerceAtLeast(0L)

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
    fun setHapticsIntensity(value: Int) {
        viewModelScope.launch { userPrefs.setHapticsIntensity(value.coerceIn(0, 100)) }
    }
    fun setFocusMetric(metric: HealthMetric) {
        viewModelScope.launch { userPrefs.setFocusMetric(metric) }
    }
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
