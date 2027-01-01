package com.sonus.feature.voices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonus.core.audio.AudioPlayer
import com.sonus.core.common.AppResult
import com.sonus.core.engine.TtsEngine
import com.sonus.core.model.SettingsRepository
import com.sonus.core.model.SynthesisRequest
import com.sonus.core.model.Voice
import com.sonus.core.model.VoiceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VoicesUiState(
    val voices: List<Voice> = emptyList(),
    val selectedVoiceId: String? = null,
    val previewingVoiceId: String? = null,
    val error: String? = null,
)

/**
 * Voice Manager state (ARCHITECTURE.md §7): list stock + cloned voices, preview
 * any voice with a fixed sample line, set the active voice, delete clones.
 * Export/share is an intent the *screen* fires (it needs a Context/FileProvider);
 * this ViewModel only supplies the data via [VoiceRepository].
 */
class VoicesViewModel(
    private val voices: VoiceRepository,
    private val settings: SettingsRepository,
    private val engine: TtsEngine,
    private val player: AudioPlayer,
) : ViewModel() {

    private var previewJob: Job? = null
    private val _previewing = MutableStateFlow<String?>(null)
    private val _error = MutableStateFlow<String?>(null)

    val uiState: StateFlow<VoicesUiState> = combine(
        voices.voices(), settings.selectedVoiceId,
    ) { list, selected -> VoicesUiState(voices = list, selectedVoiceId = selected) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VoicesUiState())

    val previewingVoiceId: StateFlow<String?> = _previewing
    val error: StateFlow<String?> = _error

    init { viewModelScope.launch { engine.ensureLoaded() } }

    fun preview(voice: Voice) {
        stopPreview()
        previewJob = viewModelScope.launch {
            _previewing.value = voice.id
            val sample = "This is ${voice.displayName}, speaking in ${voice.language.displayName}."
            engine.synthesize(SynthesisRequest(voice = voice, text = sample)).collect { result ->
                when (result) {
                    is AppResult.Success -> player.write(result.value, engine.sampleRate)
                    is AppResult.Failure -> _error.value = result.error.message
                }
            }
            _previewing.value = null
        }
    }

    fun stopPreview() {
        previewJob?.cancel(); previewJob = null
        player.flush()
        _previewing.value = null
    }

    fun select(voice: Voice) {
        viewModelScope.launch { settings.setSelectedVoiceId(voice.id) }
    }

    fun delete(voice: Voice) {
        viewModelScope.launch {
            val r = voices.deleteCustomVoice(voice.id)
            if (r is AppResult.Failure) _error.value = r.error.message
        }
    }

    override fun onCleared() { stopPreview(); super.onCleared() }
}
