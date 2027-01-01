package com.sonus.feature.speak

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonus.core.audio.AudioPlayer
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.engine.TtsEngine
import com.sonus.core.model.SettingsRepository
import com.sonus.core.model.SynthesisRequest
import com.sonus.core.model.Voice
import com.sonus.core.model.VoiceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SpeakUiState(
    val text: String = "",
    val voices: List<Voice> = emptyList(),
    val selectedVoice: Voice? = null,
    val speechRate: Float = 1.0f,
    val isSpeaking: Boolean = false,
    val isEngineReady: Boolean = false,
    val error: String? = null,
)

/**
 * State holder for the Speak screen (ARCHITECTURE.md §7).
 * One job == one utterance: starting a new [speak] cancels the previous job and
 * flushes the player, so Stop/restart is immediate. Audio blocks go straight
 * from the engine Flow to [AudioPlayer]; nothing accumulates in memory.
 */
class SpeakViewModel(
    private val voices: VoiceRepository,
    private val settings: SettingsRepository,
    private val engine: TtsEngine,
    private val player: AudioPlayer,
    @Suppress("unused") private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private var speakJob: Job? = null

    val uiState: StateFlow<SpeakUiState> = combine(
        voices.voices(),
        settings.selectedVoiceId,
        settings.speechRate,
        engine.isReady,
    ) { voiceList, selectedId, rate, ready ->
        val selected = voiceList.firstOrNull { it.id == selectedId } ?: voiceList.firstOrNull()
        SpeakUiState(
            voices = voiceList,
            selectedVoice = selected,
            speechRate = rate,
            isEngineReady = ready,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpeakUiState())

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    init {
        viewModelScope.launch { engine.ensureLoaded() }
    }

    fun onTextChange(value: String) { _text.value = value }

    fun onVoiceSelected(voice: Voice) {
        viewModelScope.launch { settings.setSelectedVoiceId(voice.id) }
    }

    fun onRateChange(rate: Float) {
        viewModelScope.launch { settings.setSpeechRate(rate) }
    }

    fun speak() {
        val state = uiState.value
        val voice = state.selectedVoice ?: return
        val text = _text.value.trim()
        if (text.isEmpty()) return
        stop()
        speakJob = viewModelScope.launch {
            _speaking.value = true
            _error.value = null
            val request = SynthesisRequest(voice = voice, text = text, speechRate = state.speechRate)
            engine.synthesize(request).collect { result ->
                when (result) {
                    is AppResult.Success -> player.write(result.value, engine.sampleRate, state.speechRate)
                    is AppResult.Failure -> _error.value = result.error.message
                }
            }
            _speaking.value = false
        }
    }

    fun stop() {
        speakJob?.cancel()
        speakJob = null
        player.flush()
        _speaking.value = false
    }

    private val _speaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _speaking.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    override fun onCleared() {
        player.flush()
        super.onCleared()
    }
}
