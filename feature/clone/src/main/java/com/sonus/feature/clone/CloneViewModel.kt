package com.sonus.feature.clone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonus.core.audio.AudioCapture
import com.sonus.core.audio.Recording
import com.sonus.core.common.AppError
import com.sonus.core.common.AppResult
import com.sonus.core.common.DispatcherProvider
import com.sonus.core.engine.TtsEngine
import com.sonus.core.model.CloneRequest
import com.sonus.core.model.Language
import com.sonus.core.model.Voice
import com.sonus.core.model.VoiceRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.util.UUID

data class CloneUiState(
    val name: String = "",
    val transcript: String = "",
    val language: Language = Language.ENGLISH,
    val isRecording: Boolean = false,
    val level: Float = 0f,
    val durationSeconds: Float = 0f,
    val hasRecording: Boolean = false,
    val isCreating: Boolean = false,
    val warnings: List<String> = emptyList(),
    val error: String? = null,
    val createdVoice: Voice? = null,
)

/**
 * Clone flow state (ARCHITECTURE.md §7): collect a recording (mic or WAV import),
 * require name + transcript, then engine-create the `.mtv` and persist its row.
 * Duration guidance (3 s min usable, 5–8 s ideal, 20 s engine max) is surfaced
 * here as warnings; the engine additionally returns quality warnings on create.
 */
class CloneViewModel(
    private val capture: AudioCapture,
    private val engine: TtsEngine,
    private val voices: VoiceRepository,
    @Suppress("unused") private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val _state = MutableStateFlow(CloneUiState())
    val state: StateFlow<CloneUiState> = _state.asStateFlow()

    private var recordJob: Job? = null
    private var recording: Recording? = null
    private val buffers = mutableListOf<FloatArray>()

    fun onNameChange(v: String) = _state.update { it.copy(name = v, createdVoice = null) }
    fun onTranscriptChange(v: String) = _state.update { it.copy(transcript = v) }
    fun onLanguageChange(v: Language) = _state.update { it.copy(language = v) }

    fun startRecording() {
        stopRecording(save = false)
        buffers.clear()
        _state.update { it.copy(isRecording = true, hasRecording = false, error = null, warnings = emptyList()) }
        recordJob = viewModelScope.launch {
            capture.record().collect { block ->
                buffers += block
                val peak = block.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
                val secs = buffers.sumOf { it.size.toDouble() }.toFloat() / 24_000f
                _state.update { it.copy(level = peak.coerceIn(0f, 1f), durationSeconds = secs) }
            }
        }
    }

    fun stopRecording(save: Boolean = true) {
        recordJob?.cancel(); recordJob = null
        if (save && buffers.isNotEmpty()) {
            val total = buffers.sumOf { it.size }
            val merged = FloatArray(total)
            var off = 0
            for (b in buffers) { b.copyInto(merged, off); off += b.size }
            recording = Recording(merged, 24_000)
            _state.update { it.copy(isRecording = false, hasRecording = true, level = 0f) }
        } else {
            _state.update { it.copy(isRecording = false, level = 0f) }
        }
    }

    fun importWav(input: InputStream) {
        viewModelScope.launch {
            when (val r = capture.decodeWav(input)) {
                is AppResult.Success -> {
                    recording = r.value
                    _state.update {
                        it.copy(hasRecording = true, durationSeconds = r.value.durationSeconds, error = null)
                    }
                }
                is AppResult.Failure -> _state.update { it.copy(error = r.error.message) }
            }
        }
    }

    fun createVoice() {
        val s = _state.value
        val rec = recording
        when {
            s.name.isBlank() -> { _state.update { it.copy(error = "Give the voice a name first.") }; return }
            s.transcript.isBlank() -> { _state.update { it.copy(error = "Type exactly what the recording says.") }; return }
            rec == null -> { _state.update { it.copy(error = "Record or import audio first.") }; return }
            rec.durationSeconds < 2f -> { _state.update { it.copy(error = "Recording is too short — aim for 5–8 seconds.") }; return }
            rec.durationSeconds > 20f -> { _state.update { it.copy(error = "Recording is over 20 seconds — trim it below 20 s.") }; return }
        }
        viewModelScope.launch {
            _state.update { it.copy(isCreating = true, error = null) }
            val fileName = voices.newCloneFileName()
            val request = CloneRequest(
                displayName = s.name.trim(), language = s.language,
                transcript = s.transcript.trim(), samples = rec.samples, sampleRate = rec.sampleRate,
            )
            when (val created = engine.createVoice(request, fileName)) {
                is AppResult.Failure -> _state.update { it.copy(isCreating = false, error = created.error.message) }
                is AppResult.Success -> {
                    val voice = Voice(
                        id = "custom:${UUID.randomUUID()}",
                        displayName = s.name.trim(),
                        language = s.language,
                        transcript = s.transcript.trim(),
                        origin = Voice.Origin.CUSTOM,
                        fileName = created.value.fileName,
                        createdAtEpochMs = System.currentTimeMillis(),
                    )
                    when (val inserted = voices.insertClone(voice)) {
                        is AppResult.Failure -> _state.update { it.copy(isCreating = false, error = inserted.error.message) }
                        is AppResult.Success -> _state.update {
                            it.copy(isCreating = false, createdVoice = voice, warnings = created.value.warnings)
                        }
                    }
                }
            }
        }
    }

    override fun onCleared() { recordJob?.cancel(); super.onCleared() }
}
