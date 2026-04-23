package com.kozudigital.tilia.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kozudigital.tilia.data.prefs.UserPrefsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Lightweight shared ViewModel just for haptics intensity. Each screen that
 * renders [PaionScaffold] requests this VM via `hiltViewModel()` so the
 * current tap strength is always up-to-date after the Settings slider moves.
 *
 * Kept separate from feature ViewModels (Dashboard/Trends/Insights) so bumping
 * the slider doesn't force those to re-emit state or re-render their lists.
 */
@HiltViewModel
class HapticsViewModel @Inject constructor(
    prefs: UserPrefsRepository,
) : ViewModel() {
    val intensity: StateFlow<Int> = prefs.hapticsIntensity
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPrefsRepository.DEFAULT_HAPTICS,
        )
}
