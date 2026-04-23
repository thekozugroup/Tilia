package com.kozudigital.tilia.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.ai.AiConfigRepository
import com.kozudigital.tilia.data.health.HealthConnectManager
import com.kozudigital.tilia.domain.contract.OpenRouterCatalog
import com.kozudigital.tilia.domain.contract.OpenRouterModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface OnboardingUiState {
    data class Editing(
        val hasHealthConnectPermission: Boolean,
        val apiKey: String,
        val selectedModel: String,
        val models: List<OpenRouterModel>,
        val loadingModels: Boolean,
        val errorMessage: String?,
    ) : OnboardingUiState
    data object Complete : OnboardingUiState
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val aiConfig: AiConfigRepository,
    private val catalog: OpenRouterCatalog,
    private val healthConnect: HealthConnectManager,
) : ViewModel() {

    private val _state = MutableStateFlow<OnboardingUiState>(
        OnboardingUiState.Editing(
            hasHealthConnectPermission = false,
            apiKey = "",
            selectedModel = "",
            models = emptyList(),
            loadingModels = false,
            errorMessage = null,
        )
    )
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val cfg = aiConfig.current()
            val granted = runCatching { healthConnect.hasAllPermissions() }.getOrDefault(false)
            _state.update {
                (it as OnboardingUiState.Editing).copy(
                    apiKey = cfg.apiKey,
                    selectedModel = cfg.model,
                    hasHealthConnectPermission = granted,
                )
            }
            loadModels()
        }
    }

    /**
     * Re-query Health Connect for the permission grant state. Called after the
     * permission-result callback fires (or when the user returns to the page)
     * so the `Continue` button unblocks without requiring a relaunch.
     */
    fun refreshHealthPermission() {
        viewModelScope.launch {
            val granted = runCatching { healthConnect.hasAllPermissions() }.getOrDefault(false)
            _state.update {
                (it as? OnboardingUiState.Editing)?.copy(hasHealthConnectPermission = granted) ?: it
            }
        }
    }

    fun onApiKeyChange(key: String) = _state.update {
        (it as? OnboardingUiState.Editing)?.copy(apiKey = key) ?: it
    }

    fun onModelSelect(model: String) = _state.update {
        (it as? OnboardingUiState.Editing)?.copy(selectedModel = model) ?: it
    }

    fun onHealthConnectGranted() = _state.update {
        (it as? OnboardingUiState.Editing)?.copy(hasHealthConnectPermission = true) ?: it
    }

    fun loadModels() {
        viewModelScope.launch {
            _state.update {
                (it as? OnboardingUiState.Editing)?.copy(loadingModels = true, errorMessage = null) ?: it
            }
            val result = catalog.listModels()
            _state.update { s ->
                val e = s as? OnboardingUiState.Editing ?: return@update s
                result.fold(
                    onSuccess = { models -> e.copy(models = models, loadingModels = false) },
                    onFailure = { t -> e.copy(loadingModels = false, errorMessage = t.message) },
                )
            }
        }
    }

    fun finish() {
        viewModelScope.launch {
            val e = _state.value as? OnboardingUiState.Editing ?: return@launch
            aiConfig.setApiKey(e.apiKey.trim())
            aiConfig.update { it.copy(model = e.selectedModel) }
            aiConfig.setOnboarded(true)
            _state.value = OnboardingUiState.Complete
        }
    }
}
