package com.kozudigital.tilia.ui.insights

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.domain.contract.InsightEngine
import com.kozudigital.tilia.domain.model.Insight
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatTurn(
    val role: String, // "user" | "assistant"
    val text: String,
    val streaming: Boolean = false,
)

data class InsightDetailUiState(
    val insight: Insight? = null,
    val draft: String = "",
    val chat: List<ChatTurn> = emptyList(),
    val streaming: Boolean = false,
)

@HiltViewModel
class InsightDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val engine: InsightEngine,
) : ViewModel() {

    private val insightId: String = requireNotNull(savedStateHandle["id"])

    private val _state = MutableStateFlow(InsightDetailUiState())
    val state: StateFlow<InsightDetailUiState> = _state.asStateFlow()

    private var streamJob: Job? = null

    init {
        viewModelScope.launch {
            engine.observeInsights().collect { list ->
                val found = list.firstOrNull { it.id == insightId }
                _state.update { it.copy(insight = found) }
            }
        }
    }

    fun onDraftChange(text: String) = _state.update { it.copy(draft = text) }

    fun send() {
        val draft = _state.value.draft.trim()
        if (draft.isEmpty() || _state.value.streaming) return
        val userTurn = ChatTurn("user", draft)
        _state.update {
            it.copy(
                chat = it.chat + userTurn + ChatTurn("assistant", "", streaming = true),
                draft = "",
                streaming = true,
            )
        }
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            engine.followUp(insightId, draft)
                .onEach { delta ->
                    _state.update { s ->
                        val chat = s.chat.toMutableList()
                        val idx = chat.indexOfLast { it.role == "assistant" && it.streaming }
                        if (idx >= 0) {
                            chat[idx] = chat[idx].copy(text = chat[idx].text + delta)
                        }
                        s.copy(chat = chat)
                    }
                }
                .collect { }
            _state.update { s ->
                val chat = s.chat.toMutableList()
                val idx = chat.indexOfLast { it.role == "assistant" && it.streaming }
                if (idx >= 0) chat[idx] = chat[idx].copy(streaming = false)
                s.copy(chat = chat, streaming = false)
            }
        }
    }

    fun toggleAction(actionId: String, completed: Boolean) {
        viewModelScope.launch {
            engine.setActionCompleted(insightId, actionId, completed)
        }
    }
}
