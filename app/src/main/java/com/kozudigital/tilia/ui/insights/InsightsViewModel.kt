package com.kozudigital.tilia.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.domain.contract.InsightEngine
import com.kozudigital.tilia.domain.model.Insight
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

data class InsightsUiState(
    val insights: List<Insight> = emptyList(),
    val generating: Boolean = false,
    val errorMessage: String? = null,
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val engine: InsightEngine,
) : ViewModel() {

    private val generating = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)

    val state: StateFlow<InsightsUiState> = combine(
        engine.observeInsights(),
        generating,
        error,
    ) { list, gen, err ->
        InsightsUiState(insights = list, generating = gen, errorMessage = err)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightsUiState())

    fun generate() {
        if (generating.value) return
        viewModelScope.launch {
            generating.value = true
            error.value = null
            engine.generate().onFailure { error.value = it.message }
            generating.value = false
        }
    }

    fun dismiss(id: String) {
        viewModelScope.launch { engine.dismiss(id) }
    }

    fun toggleAction(insightId: String, actionId: String, completed: Boolean) {
        viewModelScope.launch {
            engine.setActionCompleted(insightId, actionId, completed)
        }
    }
}
