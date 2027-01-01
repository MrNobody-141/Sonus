package com.sonus.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonus.core.engine.TtsEngine
import com.sonus.core.model.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val speechRate: Float = 1.0f,
    val engineReady: Boolean = false,
    val sampleRate: Int = 24_000,
)

/** Settings + diagnostics state: speech rate, engine readiness, licences are static content in the screen. */
class SettingsViewModel(
    private val settings: SettingsRepository,
    private val engine: TtsEngine,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = kotlinx.coroutines.flow.combine(
        settings.speechRate, engine.isReady,
    ) { rate, ready -> SettingsUiState(speechRate = rate, engineReady = ready, sampleRate = engine.sampleRate) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onRateChange(rate: Float) {
        viewModelScope.launch { settings.setSpeechRate(rate) }
    }
}
